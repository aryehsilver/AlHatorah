package com.alldev.sitewrapper

import android.annotation.SuppressLint
import android.app.Activity
import android.content.res.Configuration
import android.graphics.Bitmap
import android.net.Uri
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import androidx.core.view.isVisible

/**
 * Long-press a link > Open in split screen: the link opens in a second half of the screen, below
 * the page in portrait or beside it in landscape. It's done inside the app because Android 12
 * phones can't start the system's own split screen from an app.
 *
 * Drag the bar between the halves to resize them. The second half's own bar closes it or moves its
 * page into the main view, and Back goes back in whichever half was touched last. The floating
 * menu still works the main page. The second half's WebView is made when it opens and destroyed
 * when it closes, so it costs nothing until used.
 */
class SplitScreen(
    private val activity: Activity,
    private val panes: LinearLayout,
    private val main: View,
    private val fullscreen: FullscreenVideo,
    private val fileChooser: FileChooser,
    private val openInMain: (url: String) -> Unit,
    private val onChange: () -> Unit,
) {
    private var divider: View? = null
    private var pane: View? = null
    private var web: WebView? = null

    /** How much of the screen the main page has; the second half gets the rest. */
    private var mainShare = 0.5f

    val isOpen get() = pane != null

    /** Whether the second half was the one touched last, so Back acts on it. */
    var isActive = false
        private set

    fun open(url: String) {
        isActive = true
        web?.let {
            it.loadUrl(url)
            return
        }

        val inflater = LayoutInflater.from(activity)
        val divider = inflater.inflate(R.layout.split_divider, panes, false)
        val pane = inflater.inflate(R.layout.split_pane, panes, false)
        val title: TextView = pane.findViewById(R.id.split_title)
        val address: TextView = pane.findViewById(R.id.split_address)
        val progress: ProgressBar = pane.findViewById(R.id.split_progress)
        title.text = url
        address.text = url

        val web = WebView(activity).apply {
            useSiteSettings()
            webViewClient = object : WebViewClient() {
                // Links on the site stay in this half; other sites go to the browser, and tel:,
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

                override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) = onChange()

                // The renderer is shared with the main page; if it dies, close rather than crash.
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    close()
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

                override fun onShowCustomView(view: View, callback: CustomViewCallback) = fullscreen.enter(view, callback)

                override fun onHideCustomView() = fullscreen.exit()

                override fun onShowFileChooser(
                    webView: WebView,
                    filePathCallback: ValueCallback<Array<Uri>>,
                    fileChooserParams: FileChooserParams,
                ): Boolean = fileChooser.show(filePathCallback, fileChooserParams)
            }
        }
        pane.findViewById<FrameLayout>(R.id.split_page).addView(web, MATCH_PARENT, MATCH_PARENT)
        pane.findViewById<View>(R.id.split_close).setOnClickListener { close() }
        pane.findViewById<View>(R.id.split_open_main).setOnClickListener {
            val current = web.url ?: url
            close()
            openInMain(current)
        }
        dragToResize(divider)

        panes.addView(divider)
        panes.addView(pane)
        this.divider = divider
        this.pane = pane
        this.web = web
        arrange()
        web.loadUrl(url)
        onChange()
    }

    fun close() {
        val pane = pane ?: return
        panes.removeView(divider)
        panes.removeView(pane)
        web?.destroy()
        this.divider = null
        this.pane = null
        this.web = null
        isActive = false
        arrange()
        onChange()
    }

    /** Goes back a page in the second half; false if it has nowhere to go back to. */
    fun goBack(): Boolean {
        val web = web?.takeIf { it.canGoBack() } ?: return false
        web.goBack()
        return true
    }

    /** Called with every touch, to note which half Back should act on. */
    fun onTouchDown(screenX: Float, screenY: Float) {
        val pane = pane ?: return
        isActive = pane.containsScreenPoint(screenX, screenY)
    }

    /** Below the page in portrait, beside it in landscape. */
    fun onConfigurationChanged() = arrange()

    private fun arrange() {
        val landscape = activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        panes.orientation = if (landscape) LinearLayout.HORIZONTAL else LinearLayout.VERTICAL
        val open = isOpen
        main.layoutParams = paneParams(landscape, if (open) mainShare else 1f)
        pane?.layoutParams = paneParams(landscape, 1f - mainShare)
        divider?.let { divider ->
            val thickness = activity.dp(16)
            divider.layoutParams = if (landscape) {
                LinearLayout.LayoutParams(thickness, MATCH_PARENT)
            } else {
                LinearLayout.LayoutParams(MATCH_PARENT, thickness)
            }
            val long = activity.dp(32)
            val short = activity.dp(4)
            divider.findViewById<View>(R.id.split_handle).layoutParams =
                FrameLayout.LayoutParams(if (landscape) short else long, if (landscape) long else short, Gravity.CENTER)
        }
    }

    private fun paneParams(landscape: Boolean, weight: Float) =
        if (landscape) LinearLayout.LayoutParams(0, MATCH_PARENT, weight) else LinearLayout.LayoutParams(MATCH_PARENT, 0, weight)

    @SuppressLint("ClickableViewAccessibility") // Resizing is a drag only; the halves work at any size.
    private fun dragToResize(divider: View) {
        divider.setOnTouchListener { _, event ->
            if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                val landscape = panes.orientation == LinearLayout.HORIZONTAL
                val at = IntArray(2).also(panes::getLocationOnScreen)
                val position = if (landscape) event.rawX - at[0] else event.rawY - at[1]
                val size = if (landscape) panes.width else panes.height
                if (size > 0) {
                    // Neither half smaller than a fifth of the screen.
                    mainShare = (position / size).coerceIn(0.2f, 0.8f)
                    arrange()
                }
            }
            true
        }
    }
}
