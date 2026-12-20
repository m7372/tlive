package com.example.streamfetcher

import android.app.DownloadManager
import android.content.*
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Button
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import okhttp3.*
import org.json.JSONObject
import java.io.File
import java.io.IOException

/** Checks public releases only; never forwards page credentials to GitHub. */
class AppUpdater(private val activity: AppCompatActivity, private val button: Button) {
    private val client = OkHttpClient()
    private val downloads = activity.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private val prefs = activity.getSharedPreferences("app_updates", Context.MODE_PRIVATE)
    private var checking = false
    private var permissionRequested = false
    private var call: Call? = null
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == DownloadManager.ACTION_DOWNLOAD_COMPLETE &&
                intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) == prefs.getLong("id", -2)) {
                refreshDownload(false)
            }
        }
    }

    init {
        // An installed update keeps app preferences. Discard its old download marker
        // so future releases are checked on the next launch too.
        val existingFolder = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        val existingFile = existingFolder?.let { File(it, "streamfetcher-update.apk") }
        if (prefs.contains("id") && existingFile?.exists() == true) {
            val info = activity.packageManager.getPackageArchiveInfo(existingFile.absolutePath, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) info?.longVersionCode else info?.versionCode?.toLong()
            if (info?.packageName == activity.packageName && code != null && code <= BuildConfig.VERSION_CODE) {
                clearDownload()
                existingFile.delete()
            }
        }
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33) activity.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else activity.registerReceiver(receiver, filter)
        button.setOnClickListener { if (!refreshDownload(true)) check(true) }
    }

    fun resume() {
        if (permissionRequested) {
            permissionRequested = false
            if (Build.VERSION.SDK_INT < 26 || activity.packageManager.canRequestPackageInstalls()) install()
        }
        refreshDownload(false)
    }

    fun check(manual: Boolean = false) {
        if (checking || prefs.contains("id")) return
        checking = true
        button.isEnabled = false
        button.text = "جاري فحص التحديثات…"
        val request = Request.Builder().url("https://api.github.com/repos/m7372/tlive/releases/latest")
            .header("Accept", "application/vnd.github+json").header("User-Agent", "StreamFetcher").build()
        call = client.newCall(request)
        call!!.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = ui {
                resetCheck()
                if (manual && !call.isCanceled()) message("تعذر فحص التحديثات، تحقق من الإنترنت وحاول مرة أخرى")
            }
            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (it.code == 404) { ui { resetCheck(); if (manual) message("لا يوجد إصدار منشور بعد") }; return }
                        if (!it.isSuccessful) throw IOException("GitHub: ${it.code}")
                        val release = JSONObject(it.body?.string() ?: throw IOException("Empty release"))
                        val tag = release.getString("tag_name")
                        val newer = !release.optBoolean("draft") && !release.optBoolean("prerelease") &&
                            ReleaseVersion.isNewer(tag, BuildConfig.VERSION_NAME)
                        val assets = release.getJSONArray("assets")
                        var url: String? = null
                        for (i in 0 until assets.length()) {
                            val asset = assets.getJSONObject(i)
                            if (asset.optString("name").endsWith(".apk", true)) {
                                val candidate = Uri.parse(asset.getString("browser_download_url"))
                                if (candidate.scheme == "https" && candidate.host == "github.com" &&
                                    candidate.path.orEmpty().startsWith("/m7372/tlive/releases/download/")) {
                                    url = candidate.toString(); break
                                }
                            }
                        }
                        val apkUrl = url
                        ui {
                            resetCheck()
                            if (!newer) { if (manual) message("أنت تستخدم أحدث إصدار متاح") }
                            else if (apkUrl == null) { if (manual) message("الإصدار الجديد لا يحتوي ملف APK") }
                            else AlertDialog.Builder(activity).setTitle("تحديث جديد $tag")
                                .setMessage("هل تريد تنزيل الإصدار الجديد؟ ستحتاج الموافقة على تثبيته.")
                                .setPositiveButton("تنزيل") { _, _ -> download(apkUrl) }
                                .setNegativeButton("لاحقًا", null).show()
                        }
                    }
                } catch (e: Exception) { ui { resetCheck(); if (manual) message("تعذر قراءة التحديث، حاول لاحقًا") } }
            }
        })
    }

    private fun download(url: String) {
        try {
            val folder = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: throw IOException("Storage unavailable")
            val file = File(folder, "streamfetcher-update.apk")
            if (file.exists() && !file.delete()) throw IOException("Cannot remove old APK")
            val request = DownloadManager.Request(Uri.parse(url)).setTitle("تحديث StreamFetcher")
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, file.name)
            val id = downloads.enqueue(request)
            prefs.edit().putLong("id", id).apply()
            button.text = "حالة تنزيل التحديث"
            message("بدأ التنزيل؛ اضغط زر التحديثات بعد اكتماله للتثبيت")
        } catch (e: Exception) { message("تعذر بدء تنزيل التحديث") }
    }

    private fun refreshDownload(userAction: Boolean): Boolean {
        val id = prefs.getLong("id", -1)
        if (id == -1L) return false
        try {
            downloads.query(DownloadManager.Query().setFilterById(id)).use { cursor ->
                if (!cursor.moveToFirst()) { clearDownload(); return false }
                when (cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        button.text = "تثبيت التحديث"
                        if (userAction) install()
                    }
                    DownloadManager.STATUS_FAILED -> { clearDownload(); message("فشل تنزيل التحديث، حاول مرة أخرى"); return false }
                    else -> { button.text = "حالة تنزيل التحديث"; if (userAction) message("التنزيل لم يكتمل بعد") }
                }
            }
        } catch (e: Exception) { if (userAction) message("تعذر قراءة حالة التنزيل") }
        return true
    }

    private fun install() {
        try {
            val folder = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
                ?: throw IOException("Storage unavailable")
            val file = File(folder, "streamfetcher-update.apk")
            val info = activity.packageManager.getPackageArchiveInfo(file.absolutePath, 0)
            val code = if (Build.VERSION.SDK_INT >= 28) info?.longVersionCode else info?.versionCode?.toLong()
            if (info?.packageName != activity.packageName || code == null || code <= BuildConfig.VERSION_CODE) {
                clearDownload(); file.delete(); message("ملف التحديث غير صالح أو ليس إصدارًا أحدث"); return
            }
            if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
                AlertDialog.Builder(activity).setTitle("السماح بتثبيت التحديث")
                    .setMessage("فعّل السماح لهذا التطبيق بتثبيت التطبيقات، ثم ارجع لإكمال التحديث.")
                    .setPositiveButton("فتح الإعدادات") { _, _ ->
                        permissionRequested = true
                        activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${activity.packageName}")))
                    }.setNegativeButton("إلغاء", null).show()
                return
            }
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", file)
            activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) { message("تعذر فتح مثبت التحديث. حاول مجددًا") }
    }

    private fun clearDownload() {
        val id = prefs.getLong("id", -1)
        if (id != -1L) downloads.remove(id)
        prefs.edit().remove("id").apply()
        button.text = "فحص تحديثات التطبيق"
    }
    private fun resetCheck() { checking = false; button.isEnabled = true; button.text = "فحص تحديثات التطبيق" }
    private fun message(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
    private fun ui(action: () -> Unit) { activity.runOnUiThread { if (!activity.isFinishing && !activity.isDestroyed) action() } }
    fun close() { call?.cancel(); activity.unregisterReceiver(receiver) }
}
