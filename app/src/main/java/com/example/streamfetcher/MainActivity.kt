package com.example.streamfetcher

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.webkit.WebView
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.exoplayer2.ExoPlayer
import com.google.android.exoplayer2.MediaItem
import com.google.android.exoplayer2.ui.PlayerView
import com.example.streamfetcher.databinding.ActivityMainBinding
import okhttp3.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var updater: AppUpdater
    private lateinit var player: ExoPlayer
    private val client = OkHttpClient()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        player = ExoPlayer.Builder(this).build()
        binding.playerView.player = player
        updater = AppUpdater(this, binding.btnUpdates)
        updater.check()

        binding.btnFetch.setOnClickListener {
            val url = binding.etUrl.text.toString().trim()
            val password = binding.etPassword.text.toString().trim()
            if (url.isEmpty()) {
                Toast.makeText(this, "أدخل رابط الصفحة", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            fetchPage(url, password)
        }
    }

    private fun fetchPage(url: String, password: String) {
        binding.progress.visibility = View.VISIBLE
        binding.webView.visibility = View.GONE
        binding.btnFetch.isEnabled = false

        val credentials = Credentials.basic("user", password)
        val request = Request.Builder()
            .url(url)
            .header("Authorization", credentials)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36 Chrome/91.0 Mobile Safari/537.36")
            .build()

        client.newCall(request).enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    binding.progress.visibility = View.GONE
                    binding.btnFetch.isEnabled = true
                    Toast.makeText(this@MainActivity, "${getString(R.string.error)}: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }

            override fun onResponse(call: Call, response: Response) {
                runOnUiThread {
                    binding.progress.visibility = View.GONE
                    binding.btnFetch.isEnabled = true
                }

                if (!response.isSuccessful) {
                    runOnUiThread {
                        Toast.makeText(this@MainActivity, "فشل الاستجابة: ${response.code}", Toast.LENGTH_LONG).show()
                    }
                    return@enqueue
                }

                val body = response.body?.string() ?: ""
                val finalUrl = response.request.url.toString()

                runOnUiThread {
                    Toast.makeText(this@MainActivity, getString(R.string.success), Toast.LENGTH_SHORT).show()
                    binding.webView.visibility = View.VISIBLE
                    binding.webView.loadDataWithBaseURL(finalUrl, body, "text/html", "UTF-8", null)
                    extractAndPlayMedia(body, finalUrl)
                }
            }
        })
    }

    private fun extractAndPlayMedia(html: String, baseUrl: String) {
        val doc: Document = Jsoup.parse(html, baseUrl)

        val mediaElements = doc.select("video[src], source[src], a[href~=(?i)\\.(mp4|m3u8|mp3|mkv|avi|webm)]")
        if (mediaElements.isNotEmpty()) {
            var mediaUrl = mediaElements.first().absUrl("src")
            if (mediaUrl.isNotEmpty()) {
                Handler(Looper.getMainLooper()).post {
                    playMedia(mediaUrl)
                }
                return
            }
            mediaUrl = mediaElements.first().absUrl("href")
            if (mediaUrl.isNotEmpty()) {
                Handler(Looper.getMainLooper()).post {
                    playMedia(mediaUrl)
                }
                return
            }
        }

        val iframes = doc.select("iframe[src]")
        if (iframes.isNotEmpty()) {
            val src = iframes.first().absUrl("src")
            if (src.isNotEmpty()) {
                Handler(Looper.getMainLooper()).post {
                    binding.webView.loadUrl(src)
                }
                return
            }
        }

        Handler(Looper.getMainLooper()).post {
            Toast.makeText(this@MainActivity, getString(R.string.no_media), Toast.LENGTH_LONG).show()
        }
    }

    private fun playMedia(mediaUrl: String) {
        val mediaItem = MediaItem.fromUri(mediaUrl)
        player.setMediaItem(mediaItem)
        player.prepare()
        player.play()
        Toast.makeText(this, "جاري التشغيل: $mediaUrl", Toast.LENGTH_LONG).show()
    }

    override fun onResume() {
        super.onResume()
        if (::updater.isInitialized) updater.resume()
    }

    override fun onDestroy() {
        if (::updater.isInitialized) updater.close()
        player.release()
        super.onDestroy()
    }
}
