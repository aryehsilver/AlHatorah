package com.alldev.sitewrapper

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible

/**
 * Long-press a link > Preview page: the link opens in a sheet over the page, as in Chrome, so it
 * can be looked at without leaving the page. The open button loads it in the app proper; the X,
 * Back, a tap above the sheet or dragging it down closes it.
 *
 * The sheet has its own WebView, made when it opens and destroyed when it closes, so it costs
 * nothing until used. It shares the app's cookies, so logins carry over.
 */
class LinkPreview(
    private val activity: Activity,
    private val host: ViewGroup,
    private val onOpen: (url: String) -> Unit,
    private val onChange: () -> Unit,
) {
    private var scrim: View? = null
    private var web: WebView? = null

    val isShowing get() = scrim != null

    fun show(url: String) {
        dismissNow()
        val scrim = LayoutInflater.from(activity).inflate(R.layout.link_preview, host, false)
        val sheet: View = scrim.findViewById(R.id.preview_sheet)
        val title: TextView = scrim.findViewById(R.id.preview_title)
        val address: TextView = scrim.findViewById(R.id.preview_address)
        val progress: ProgressBar = scrim.findViewById(R.id.preview_progress)
        title.text = url
        address.text = url

        val web = WebView(activity).apply {
            useSiteSettings()
            webViewClient = object : WebViewClient() {
                // Links on the site stay in the preview; other sites go to the browser, and tel:,
                // mailto: and the like to their apps.
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    val scheme = request.url.scheme?.lowercase()
                    if (!request.isForMainFrame) return false
                    if ((scheme == "http" || scheme == "https") && request.url.isInternal()) return false
                    ExternalLinks.open(activity, request.url)
                    return true
                }

                override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                    address.text = url
                }

                // The renderer is shared with the main page; if it dies, close rather than crash.
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    dismissNow()
                    return true
                }
            }
            webChromeClient = object : WebChromeClient() {
                override fun onReceivedTitle(view: WebView, pageTitle: String?) {
                    if (!pageTitle.isNullOrBlank()) title.text = pageTitle
                }

                override fun onProgressChanged(view: WebView, newProgress: Int) {
                    progress.progress = newProgress
                    progress.isVisible = newProgress < 100
                }
            }
        }
        scrim.findViewById<ViewGroup>(R.id.preview_page).addView(web, MATCH_PARENT, MATCH_PARENT)
        web.loadUrl(url)

        scrim.setOnClickListener { close() }
        scrim.findViewById<View>(R.id.preview_close).setOnClickListener { close() }
        scrim.findViewById<View>(R.id.preview_open).setOnClickListener {
            val current = web.url ?: url
            close()
            onOpen(current)
        }
        dragDownToClose(scrim.findViewById(R.id.preview_top), sheet)

        host.addView(scrim, MATCH_PARENT, MATCH_PARENT)
        this.scrim = scrim
        this.web = web
        onChange()

        // Slide up from the bottom while the page behind dims.
        scrim.alpha = 0f
        sheet.doOnPreDraw {
            sheet.translationY = sheet.height.toFloat()
            sheet.animate().translationY(0f).setDuration(250).setInterpolator(DecelerateInterpolator(1.5f)).start()
            scrim.animate().alpha(1f).setDuration(250).start()
        }
    }

    fun close() {
        val scrim = scrim ?: return
        val web = web
        this.scrim = null
        this.web = null
        onChange()
        val sheet: View = scrim.findViewById(R.id.preview_sheet)
        sheet.animate().translationY(sheet.height.toFloat()).setDuration(200).setInterpolator(AccelerateInterpolator(1.5f)).start()
        scrim.animate().alpha(0f).setDuration(200).withEndAction {
            host.removeView(scrim)
            web?.destroy()
        }.start()
    }

    /** Closes at once, without the animation (a new preview replacing it, or the app closing). */
    fun dismissNow() {
        val scrim = scrim ?: return
        host.removeView(scrim)
        web?.destroy()
        this.scrim = null
        this.web = null
        onChange()
    }

    @SuppressLint("ClickableViewAccessibility") // The close button does the same for accessibility.
    private fun dragDownToClose(handle: View, sheet: View) {
        var startY = 0f
        handle.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> startY = event.rawY
                MotionEvent.ACTION_MOVE -> sheet.translationY = (event.rawY - startY).coerceAtLeast(0f)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                    if (sheet.translationY > sheet.height / 4f) close()
                    else sheet.animate().translationY(0f).setDuration(150).start()
            }
            true
        }
    }
}
