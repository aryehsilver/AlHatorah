package com.alldev.sitewrapper

import android.graphics.Bitmap
import android.net.Uri
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient

/** What MainActivity hears about from the page. */
interface PageHost {
    fun onPageStarted()
    /** The new page is about to draw for the first time. */
    fun onPageVisible()
    fun onPageFinished()
    /** The address changed: a new page, a redirect, or a single-page app's pushState. */
    fun onUrlChanged(url: String?)
    fun onPageFailed()
    fun onRendererGone()
    fun openExternally(uri: Uri)
    /** A page from outside internalHosts was stopped; get back onto the site. */
    fun onLeftSite()
}

class SiteWebViewClient(private val host: PageHost) : WebViewClient() {

    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
        val uri = request.url
        return when (uri.scheme?.lowercase()) {
            // Web pages stay in the app unless they're on another site. Frames are left alone:
            // an embedded player or payment form navigating mustn't throw the user out.
            "http", "https" -> {
                if (!request.isForMainFrame || uri.isInternal()) {
                    false
                } else {
                    host.openExternally(uri)
                    true
                }
            }
            // Leave anything that's part of the page itself to WebView.
            null, "about", "data", "blob", "javascript", "file" -> false
            // tel:, mailto:, intent:, whatsapp: and so on belong to other apps; WebView can't show them.
            else -> {
                if (request.isForMainFrame || request.hasGesture()) host.openExternally(uri)
                true
            }
        }
    }

    override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
        // The last line of defence for internalHosts: a page from another site that got past
        // shouldOverrideUrlLoading (a form posted to it, say) is stopped and opened in the browser.
        if (url != null && url.isWebUrl() && !url.isSiteUrl()) {
            view.stopLoading()
            host.openExternally(Uri.parse(url))
            host.onLeftSite()
            return
        }
        host.onPageStarted()
    }

    override fun onPageCommitVisible(view: WebView, url: String?) = host.onPageVisible()

    override fun onPageFinished(view: WebView, url: String?) {
        host.onUrlChanged(url)
        host.onPageFinished()
    }

    override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) = host.onUrlChanged(url)

    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
        if (request.isForMainFrame) host.onPageFailed()
    }

    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        host.onRendererGone()
        return true
    }
}
