package com.kmusic.app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

/**
 * YouTube's own embedded player. Its terms forbid playing in the background or taking the
 * sound out, so the video stops as soon as the app leaves the screen.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun YouTubeScreen(id: String, onBack: () -> Unit) {
    if (!Regex("[A-Za-z0-9_-]{11}").matches(id)) return
    val context = LocalContext.current
    val browser = LocalUriHandler.current
    val link = LocalActions.current.link
    LaunchedEffect(Unit) { link.pause() }
    val web = remember {
        WebView(context).apply {
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = true
            settings.allowFileAccess = false
            setBackgroundColor(android.graphics.Color.BLACK)
            webChromeClient = WebChromeClient()
            webViewClient = object : WebViewClient() {
                // Without this, Android closes all of Kmusic, music included, when it reclaims the web page's memory.
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    onBack()
                    return true
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    // Links out of the player open in the browser or the YouTube app.
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                    return true
                }
            }
            loadDataWithBaseURL("https://${context.packageName}", page(id), "text/html", "utf-8", null)
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { web.evaluateJavascript("stop()", null); web.onPause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { web.onResume() }
    Column(Modifier.fillMaxSize().padding(screenPadding()).padding(sideInsets())) {
        ScreenTitle("YouTube", onBack)
        AndroidView({ web }, Modifier.fillMaxWidth().aspectRatio(16f / 9), onRelease = { it.destroy() })
        Text(
            "YouTube tidak mengizinkan pemutaran di latar belakang. Video berhenti saat kamu keluar dari Kmusic.",
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton({ browser.openUri("https://www.youtube.com/watch?v=$id".toUri().toString()) }, Modifier.padding(horizontal = 8.dp)) { Text("Buka di YouTube") }
    }
}

private fun page(id: String) = """
<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#p{margin:0;width:100%;height:100%;background:#000}</style><div id="p"></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>var y;function onYouTubeIframeAPIReady(){y=new YT.Player('p',{videoId:'$id',playerVars:{playsinline:1,rel:0}})}
function stop(){if(y&&y.pauseVideo)y.pauseVideo()}</script>
""".trimIndent()
