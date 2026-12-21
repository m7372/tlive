package com.alameeere.live

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import com.alameeere.live.databinding.ActivityMainBinding
import com.google.android.exoplayer2.DefaultLoadControl
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.PlaybackException
import com.google.android.exoplayer2.Player
import com.google.android.exoplayer2.source.DefaultMediaSourceFactory
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector
import com.google.android.exoplayer2.upstream.DefaultHttpDataSource
import com.google.android.exoplayer2.util.MimeTypes
import org.json.JSONObject

/**
 * Opens the site inside the app (never in an outside browser), signs in with the
 * built-in password, and plays channel links in the app's own player at the lowest quality.
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var updater: AppUpdater
    private var player: ExoPlayer? = null
    private var loginTries = 0
    private lateinit var home: String
    private lateinit var host: String

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        home = getString(R.string.default_url)
        host = Uri.parse(home).host ?: ""

        updater = AppUpdater(this, binding.btnUpdates)
        updater.check()

        val web = binding.webView
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(web, true)
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            setSupportMultipleWindows(false) // target=_blank stays in this screen
            javaScriptCanOpenWindowsAutomatically = false
        }
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                handleUrl(request.url.toString())

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView, url: String): Boolean = handleUrl(url)

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                binding.progress.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String?) {
                binding.progress.visibility = View.GONE
                CookieManager.getInstance().flush()
                autoLogin(view)
            }
        }
        web.setDownloadListener { url, _, _, mime, _ ->
            if (isStream(url, mime)) play(url) else openOutside(url)
        }

        binding.btnClosePlayer.setOnClickListener { closePlayer() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    binding.playerBox.visibility == View.VISIBLE -> closePlayer()
                    web.canGoBack() -> web.goBack()
                    else -> finish()
                }
            }
        })

        if (savedInstanceState != null) web.restoreState(savedInstanceState) else web.loadUrl(home)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        binding.webView.saveState(outState)
    }

    /** Returns true when the app handled the link itself instead of the WebView. */
    private fun handleUrl(url: String): Boolean {
        val uri = Uri.parse(url)
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "http" && scheme != "https") { openOutside(url); return true }
        if (isStream(url, null)) { play(url); return true }
        return false // every web page stays inside the app
    }

    private fun isStream(url: String, mime: String?): Boolean {
        val m = mime?.lowercase() ?: ""
        if (m.contains("mpegurl") || m.startsWith("video/") || m.startsWith("audio/")) return true
        val path = Uri.parse(url).path?.lowercase() ?: return false
        return path.endsWith("stream.php") || path.endsWith(".m3u8") || path.endsWith(".mp4") ||
            path.endsWith(".ts") || path.endsWith(".mkv") || path.endsWith(".webm") || path.endsWith(".mp3")
    }

    /** Fills the page's password box with the built-in password and signs in once. */
    private fun autoLogin(view: WebView) {
        val pass = Secret.password()
        if (pass.isEmpty() || loginTries >= 2) return
        val js = "(function(){var i=document.querySelector('input[name=pass],input[type=password]');" +
            "if(!i||!i.form)return 'none';i.value=" + JSONObject.quote(pass) + ";i.form.submit();return 'sent';})()"
        view.evaluateJavascript(js) { result ->
            if (result != null && result.contains("sent")) {
                loginTries++
                if (loginTries >= 2) Toast.makeText(this, "كلمة المرور المحفوظة لم تُقبل، أدخلها يدويًا", Toast.LENGTH_LONG).show()
            } else if (result != null && result.contains("none")) {
                loginTries = 0
            }
        }
    }

    private fun openOutside(url: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) {}
    }

    private fun play(url: String) {
        closePlayer()
        val ua = binding.webView.settings.userAgentString
        val headers = HashMap<String, String>()
        CookieManager.getInstance().getCookie(url)?.let { headers["Cookie"] = it }
        headers["Referer"] = binding.webView.url ?: home

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(ua)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(20000)
            .setReadTimeoutMs(20000)
            .setDefaultRequestProperties(headers)

        // Always start with, and stay on, the lowest quality to save data on slow internet.
        val selector = DefaultTrackSelector(this)
        selector.setParameters(selector.buildUponParameters().setForceLowestBitrate(true))

        // Small buffers so playback starts quickly on a weak connection.
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(8000, 30000, 1500, 3000)
            .build()

        val p = ExoPlayer.Builder(this)
            .setTrackSelector(selector)
            .setLoadControl(load)
            .setMediaSourceFactory(DefaultMediaSourceFactory(this).setDataSourceFactory(http))
            .build()
        p.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                Toast.makeText(this@MainActivity, "تعذّر تشغيل القناة، جرّب سيرفر ثاني", Toast.LENGTH_LONG).show()
            }
        })
        val path = Uri.parse(url).path?.lowercase() ?: ""
        val item = MediaItem.Builder().setUri(url)
        if (path.endsWith("stream.php") || path.endsWith(".m3u8")) item.setMimeType(MimeTypes.APPLICATION_M3U8)
        p.setMediaItem(item.build())
        p.prepare()
        p.playWhenReady = true
        player = p
        binding.playerView.player = p
        binding.playerBox.visibility = View.VISIBLE
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun closePlayer() {
        player?.release()
        player = null
        binding.playerView.player = null
        binding.playerBox.visibility = View.GONE
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onResume() {
        super.onResume()
        binding.webView.onResume()
        if (::updater.isInitialized) updater.resume()
    }

    override fun onPause() {
        binding.webView.onPause()
        player?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        if (::updater.isInitialized) updater.close()
        player?.release()
        binding.webView.destroy()
        super.onDestroy()
    }
}
