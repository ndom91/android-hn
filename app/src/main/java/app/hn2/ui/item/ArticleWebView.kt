package app.hn2.ui.item

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import app.hn2.adHosts
import app.hn2.util.httpsVersion
import app.hn2.util.isAdHost

/**
 * The article view. It is sized to fill its container and scrolls itself. Materialistic wrapped a
 * `wrap_content` WebView in a NestedScrollView, which makes Chromium lay out the whole page at once;
 * long pages then get cut off or stop scrolling. Don't put this inside another scroll container.
 *
 * An http:// [url] is tried over https:// first; see [HttpsFirst].
 */
@SuppressLint("SetJavaScriptEnabled")
fun createArticleWebView(
    context: Context,
    url: String,
    onProgress: (Int) -> Unit,
    onNavigation: (WebView) -> Unit,
    onCrash: () -> Unit,
): WebView = WebView(context).apply {
    layoutParams = ViewGroup.LayoutParams(
        ViewGroup.LayoutParams.MATCH_PARENT,
        ViewGroup.LayoutParams.MATCH_PARENT,
    )
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        loadWithOverviewMode = true
        useWideViewPort = true
        builtInZoomControls = true
        displayZoomControls = false
        setSupportZoom(true)
    }
    webChromeClient = object : WebChromeClient() {
        override fun onProgressChanged(view: WebView, newProgress: Int) = onProgress(newProgress)
    }
    val httpsFirst = HttpsFirst(this, url)
    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val uri = request.url
            if (uri.scheme == "http" || uri.scheme == "https") return false
            // mailto:, intent:, market: and app links go to whatever handles them.
            openExternally(view.context, uri)
            return true
        }

        // Answer ad and tracker requests with an empty response so the page never loads them.
        // The page itself is never blocked, so a story linking to e.g. a Criteo blog post still opens.
        override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
            if (!request.isForMainFrame && isAdHost(request.url.host.orEmpty(), view.context.adHosts)) {
                WebResourceResponse("text/plain", "utf-8", null)
            } else {
                null
            }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) = onProgress(0)

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            httpsFirst.onNavigated()
            onNavigation(view)
        }

        override fun onPageCommitVisible(view: WebView, url: String?) = httpsFirst.onVisible()

        override fun onPageFinished(view: WebView, url: String?) = httpsFirst.onFinished()

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            if (request.isForMainFrame) httpsFirst.onFailed()
        }

        // A bad certificate doesn't reach onReceivedError.
        override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
            handler.cancel()
            httpsFirst.onBadCertificate()
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            if (request.isForMainFrame) httpsFirst.onFailed()
        }

        // Pages run in a separate process, which can crash or be killed to free memory. Unless this
        // returns true, Android then kills the app too. The WebView is unusable afterwards.
        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            onCrash()
            return true
        }
    }
    // WebView can't render PDFs and other downloads; hand them to the system.
    setDownloadListener { url, _, _, _, _ -> openExternally(context, Uri.parse(url)) }
    httpsFirst.load()
}

/**
 * Opens [url] in [webView]. Old stories often link to http://, where anyone on the network can read or
 * change the page, though most of those sites have https:// by now. So that's tried first, and the
 * http:// address only loads if https:// fails or takes too long.
 */
private class HttpsFirst(private val webView: WebView, private val url: String) {

    private val https = httpsVersion(url)
    private var trying = https != null
    private var arrived = false
    private var fellBack = false
    private val giveUp = Runnable { onFailed() }

    fun load() {
        webView.loadUrl(https ?: url)
        if (https != null) webView.postDelayed(giveUp, HTTPS_TIMEOUT_MS)
    }

    /** The page has started to show, so it's no longer too slow; it can still turn out to be an error page. */
    fun onVisible() {
        webView.removeCallbacks(giveUp)
    }

    fun onFinished() {
        trying = false
        webView.removeCallbacks(giveUp)
    }

    fun onFailed() {
        if (!trying) return
        trying = false
        fellBack = true
        webView.removeCallbacks(giveUp)
        webView.loadUrl(url)
    }

    /** Before the page arrives the certificate is its own; later ones belong to its ads and images. */
    fun onBadCertificate() {
        if (!arrived) onFailed()
    }

    fun onNavigated() {
        arrived = true
        if (!fellBack) return
        // Forget the failed attempt, or Back would return to its error page.
        fellBack = false
        webView.clearHistory()
    }

    private companion object {
        const val HTTPS_TIMEOUT_MS = 5_000L
    }
}

fun openExternally(context: Context, uri: Uri) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
