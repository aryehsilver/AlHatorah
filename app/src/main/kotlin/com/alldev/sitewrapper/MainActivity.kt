package com.alldev.sitewrapper

import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.util.Patterns
import android.view.ActionMode
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebStorage
import android.webkit.WebView
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.alldev.sitewrapper.widget.PageSnapshot
import kotlin.concurrent.thread

/**
 * The whole app: one WebView showing the site, pull-to-refresh, the floating menu, long-press
 * link options, full-screen video and file uploads.
 */
class MainActivity : ComponentActivity(), PageHost, FloatingMenu.Actions {
    private lateinit var web: WebView
    private lateinit var refresh: SwipeRefreshLayout
    private lateinit var menu: FloatingMenu
    private lateinit var scripts: PageScripts
    private lateinit var prefs: SitePrefs
    private lateinit var preview: LinkPreview
    private lateinit var split: SplitScreen
    private var splash: View? = null

    private val refreshGuard = RefreshGuard()
    private val fileChooser = FileChooser(this)
    private val fullscreen = FullscreenVideo(this) { updateBackHandling() }
    private val desktopUserAgent by lazy { DesktopSite.userAgent(this) }
    private var savedUrl: String? = null
    private var webDestroyed = false

    /** Whether the current page has drawn yet; until it has, there's nothing to show the widget. */
    private var pageDrawn = false

    /** The picture of the page as it was left, while it shows over the reopened page. */
    private var lastPage: ImageView? = null

    /** How far down to scroll the reopened page, to put it back where it was left; 0 once done. */
    private var restoreScrollY = 0
    private var pageFinished = false
    private var touched = false

    /** The Copy / Select all / Share bar while text on the page is selected. */
    private var textSelection: ActionMode? = null

    /**
     * Back leaves full-screen video, then closes a link preview, then clears a text selection,
     * then closes the menu. Then it goes back a page in whichever half of a split screen was
     * touched last (closing the split screen when that half has nowhere to go back to), and
     * finally leaves the app.
     */
    private val backHandler = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            when {
                fullscreen.isShowing -> fullscreen.exit()
                preview.isShowing -> preview.close()
                textSelection != null -> textSelection?.finish()
                menu.isOpen -> menu.close()
                split.isActive -> if (!split.goBack()) split.close()
                web.canGoBack() -> web.goBack()
                split.isOpen -> split.close()
            }
            updateBackHandling()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Light status and navigation bar icons on black, as the MAUI build had.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        BrowserCheck.start(this)
        setContentView(R.layout.activity_main)
        prefs = SitePrefs(this)
        web = findViewById(R.id.web)
        refresh = findViewById(R.id.refresh)
        splash = findViewById(R.id.splash)
        fitInsideSystemBars(findViewById(R.id.content))
        preview = LinkPreview(this, findViewById(R.id.content), onOpen = { url -> web.loadUrl(url) }, onChange = ::updateBackHandling)
        split = SplitScreen(
            this, findViewById(R.id.panes), refresh, fullscreen, fileChooser,
            openInMain = { url -> web.loadUrl(url) },
            onChange = ::updateBackHandling,
        )

        setUpWebView()
        setUpRefresh()
        menu = FloatingMenu(findViewById(R.id.content), web, prefs, this)
        menu.showDesktopMode(prefs.desktopMode)
        onBackPressedDispatcher.addCallback(this, backHandler)

        // A link that opened the app wins over the last page. Not when the activity is being
        // rebuilt, though, or when reopened from Recents: that intent is an old one.
        val linked = if (savedInstanceState == null) intent.siteUrl()?.takeIf { !intent.isFromRecents() } else null
        val url = linked ?: prefs.lastUrl ?: BuildConfig.START_URL
        if (linked == null) reopenWhereLeft(url)
        web.loadUrl(url)

        // Don't hold the splash over a slow page: after a moment, let it be seen loading.
        web.postDelayed(::hideSplash, SPLASH_MAX_MS)
    }

    /**
     * Reopening the last page: shows the picture of it as it was left (PageSnapshot) at once, while
     * the page itself loads underneath, and scrolls the page back to where it was. The picture fades
     * once the page has finished loading, after a few seconds if that's slow, or at the first touch.
     */
    private fun reopenWhereLeft(url: String) {
        val panes: View = findViewById(R.id.panes)
        val picture: ImageView = findViewById(R.id.last_page)
        val app = applicationContext
        thread(name = "LastPage") {
            val page = PageSnapshot.read(app)?.takeIf { it.url == url } ?: return@thread
            runOnUiThread {
                if (isDestroyed || webDestroyed || touched) return@runOnUiThread
                restoreScrollY = page.scrollY
                if (pageFinished) {
                    // The page beat the picture: just put it back where it was.
                    restoreScroll()
                    restoreScrollY = 0
                    return@runOnUiThread
                }
                // Only a picture taken at this width lines up with the page (not after rotating, say).
                panes.doOnLayout {
                    if (page.image.width != panes.width || pageFinished || touched) return@doOnLayout
                    picture.setImageBitmap(page.image)
                    picture.isVisible = true
                    lastPage = picture
                    hideSplash()
                    picture.postDelayed(::hideLastPage, LAST_PAGE_MAX_MS)
                }
            }
        }
    }

    private fun hideLastPage() {
        val view = lastPage ?: return
        lastPage = null
        view.animate().alpha(0f).setDuration(200).withEndAction {
            view.isVisible = false
            view.setImageDrawable(null)
            view.alpha = 1f
        }.start()
    }

    private fun restoreScroll() {
        if (restoreScrollY > 0) web.scrollTo(0, restoreScrollY)
    }

    private fun setUpWebView() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        web.useSiteSettings()
        if (prefs.desktopMode) web.settings.userAgentString = desktopUserAgent
        web.addJavascriptInterface(refreshGuard, PageScripts.BRIDGE)
        scripts = PageScripts(web, readSiteScript()).also { it.install(prefs.desktopMode) }
        web.webViewClient = SiteWebViewClient(this)
        web.webChromeClient = SiteChromeClient()
        web.setOnLongClickListener(
            LinkMenu(
                this,
                open = { url -> web.loadUrl(url) },
                openInSplit = { url -> split.open(url) },
                preview = { url -> preview.show(url) },
            ),
        )
    }

    private fun readSiteScript(): String =
        runCatching { assets.open("site.js").bufferedReader().use { it.readText() } }.getOrDefault("")

    private fun setUpRefresh() {
        refresh.setColorSchemeColors(getColor(R.color.accent))
        refresh.setOnChildScrollUpCallback { _, _ -> web.canScrollVertically(-1) || refreshGuard.blocksRefresh() }
        refresh.setOnRefreshListener { web.reload() }
    }

    /**
     * The app draws behind the status and navigation bars, so keep the page out from under them
     * (and the keyboard). The bars' space ignores whether they're showing, so full-screen video
     * hiding them doesn't make the page underneath reflow.
     */
    private fun fitInsideSystemBars(content: View) {
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val bars = insets.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.systemBars())
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsetsCompat.Type.ime())
            view.setPadding(
                maxOf(bars.left, cutout.left),
                maxOf(bars.top, cutout.top),
                maxOf(bars.right, cutout.right),
                maxOf(bars.bottom, cutout.bottom, keyboard.bottom),
            )
            WindowInsetsCompat.CONSUMED
        }
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        refreshGuard.onTouch(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN && ::menu.isInitialized) {
            menu.onTouchDown(event.rawX, event.rawY)
            split.onTouchDown(event.rawX, event.rawY)
            // Once the page is touched it's being used: no picture over it, and no scrolling it away.
            touched = true
            hideLastPage()
            restoreScrollY = 0
        }
        return super.dispatchTouchEvent(event)
    }

    // Rotation is handled in place (see the manifest), so the split screen re-arranges itself here.
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (::split.isInitialized) split.onConfigurationChanged()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val url = intent.siteUrl() ?: return
        fullscreen.exit()
        preview.dismissNow()
        menu.close()
        web.loadUrl(url)
    }

    // The page's text selection bar is an action mode on this window. WebView doesn't take part in
    // Back handling, so without this, Back with text selected would go back a page or close the app.
    override fun onActionModeStarted(mode: ActionMode) {
        super.onActionModeStarted(mode)
        textSelection = mode
        updateBackHandling()
    }

    override fun onActionModeFinished(mode: ActionMode) {
        super.onActionModeFinished(mode)
        if (textSelection === mode) textSelection = null
        updateBackHandling()
    }

    override fun onPause() {
        super.onPause()
        // Make sure logins are on disk in case Android closes the app while it's in the background.
        CookieManager.getInstance().flush()
    }

    override fun onStop() {
        super.onStop()
        // The home-screen widget shows the page as it was left. Taken now, once the app is off
        // screen, so drawing it never holds anything up; not before the page has drawn, or the
        // widget would get a blank picture in place of the last good one.
        if (!webDestroyed && pageDrawn) PageSnapshot.capture(web)
    }

    override fun onDestroy() {
        if (::preview.isInitialized) preview.dismissNow()
        if (::split.isInitialized) split.close()
        destroyWebView()
        super.onDestroy()
    }

    // The activity is exported, so any app can send it any address, not only the deep-link host.
    private fun Intent.siteUrl(): String? = dataString?.takeIf { action == Intent.ACTION_VIEW && it.isSiteUrl() }

    private fun Intent.isFromRecents() = flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0

    private fun hideSplash() {
        val view = splash ?: return
        splash = null
        view.animate().alpha(0f).setDuration(200).withEndAction { (view.parent as? ViewGroup)?.removeView(view) }.start()
    }

    private fun updateBackHandling() {
        backHandler.isEnabled = fullscreen.isShowing ||
            (::preview.isInitialized && preview.isShowing) ||
            textSelection != null ||
            (::menu.isInitialized && menu.isOpen) ||
            (::split.isInitialized && split.isOpen) ||
            (!webDestroyed && web.canGoBack())
    }

    /** Saves the address to reopen at next launch: the MAUI build polled for it every 5 seconds. */
    private fun remember(url: String?) {
        if (url == null || !url.isSiteUrl() || url == savedUrl) return
        savedUrl = url
        prefs.lastUrl = url
    }

    private fun destroyWebView() {
        if (webDestroyed) return
        webDestroyed = true
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
    }

    // PageHost

    override fun onPageStarted() {
        refreshGuard.reset()
        pageDrawn = false
    }

    override fun onPageVisible() {
        pageDrawn = true
        hideSplash()
        refresh.isRefreshing = false
        restoreScroll()
    }

    override fun onPageFinished() {
        refresh.isRefreshing = false
        scripts.onPageFinished()
        updateBackHandling()
        // The page is laid out in full now, so the scroll back lands where it was left.
        pageFinished = true
        restoreScroll()
        // site.js runs as the page finishes loading, and what it hides or adds above the fold
        // only takes effect a frame or two later, shifting the page off where it was put back.
        // So put it back once more after that, and only then take the picture away.
        val target = restoreScrollY
        if (target == 0) {
            hideLastPage()
            return
        }
        web.postDelayed({
            if (!webDestroyed && restoreScrollY == target) {
                restoreScroll()
                restoreScrollY = 0
            }
            hideLastPage()
        }, SETTLE_MS)
    }

    override fun onUrlChanged(url: String?) {
        remember(url)
        updateBackHandling()
    }

    override fun onPageFailed() {
        hideSplash()
        hideLastPage()
        refresh.isRefreshing = false
    }

    override fun onRendererGone() {
        // The page's renderer crashed or was killed to free memory. Rebuild the screen around a
        // new WebView, reopening the last page, rather than let it take the app down.
        destroyWebView()
        recreate()
    }

    override fun openExternally(uri: Uri) = ExternalLinks.open(this, uri) { fallback -> web.loadUrl(fallback) }

    override fun onLeftSite() {
        refresh.isRefreshing = false
        // Once the stop has settled, if the WebView is showing nothing from the site, go back to it.
        web.post {
            if (webDestroyed || web.url?.isSiteUrl() == true) return@post
            if (web.canGoBack()) web.goBack() else web.loadUrl(savedUrl ?: prefs.lastUrl ?: BuildConfig.START_URL)
        }
    }

    // FloatingMenu.Actions

    override fun goBack() {
        if (web.canGoBack()) web.goBack()
    }

    override fun goForward() {
        if (web.canGoForward()) web.goForward()
    }

    override fun refreshPage() {
        // The same spinner as pulling down; it goes once the page draws again.
        refresh.isRefreshing = true
        web.reload()
    }

    override fun clearSiteData() {
        AlertDialog.Builder(this)
            .setTitle(R.string.clear_data_title)
            .setMessage(R.string.clear_data_message)
            .setPositiveButton(R.string.clear_data_confirm) { _, _ ->
                // Cookies (logins), the HTTP cache, and what pages keep for themselves
                // (localStorage, IndexedDB, service workers), for every site the app has opened.
                // Like the MAUI app's, it also forgets the back history and saved form entries.
                web.clearCache(true)
                web.clearHistory()
                web.clearFormData()
                WebStorage.getInstance().deleteAllData()
                CookieManager.getInstance().removeAllCookies {
                    CookieManager.getInstance().flush()
                    if (webDestroyed) return@removeAllCookies
                    refreshPage()
                    Toast.makeText(this, R.string.data_cleared, Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun toggleDesktopSite() {
        val desktop = !prefs.desktopMode
        prefs.desktopMode = desktop
        menu.showDesktopMode(desktop)
        web.settings.userAgentString = if (desktop) desktopUserAgent else null
        scripts.setDesktop(desktop)
        // Load the page afresh rather than reload(): a reload keeps the old zoom, so the desktop
        // layout would open zoomed in instead of fitted to the screen. Loading the same address
        // replaces the history entry rather than adding one.
        web.url?.let { web.loadUrl(it) } ?: web.reload()
    }

    override fun editUrl() {
        val builder = AlertDialog.Builder(this)
        val current = web.url ?: savedUrl ?: BuildConfig.START_URL
        val field = EditText(builder.context).apply {
            setText(current)
            // All selected, as in Chrome's address bar, so typing a search replaces the address.
            setSelectAllOnFocus(true)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            filters = arrayOf(InputFilter.LengthFilter(2048))
        }
        val frame = FrameLayout(builder.context).apply {
            setPadding(dp(20), dp(4), dp(20), 0)
            addView(field)
        }
        val dialog = builder
            .setTitle(R.string.edit_url)
            .setMessage(R.string.edit_url_message)
            .setView(frame)
            .setPositiveButton(android.R.string.ok) { _, _ -> navigateTo(field.text.toString()) }
            .setNegativeButton(android.R.string.cancel, null)
            .create()
        // Go on the on-screen keyboard, or Enter on a hardware one (which arrives as IME_NULL, on
        // both key down and key up; act on the down).
        field.setOnEditorActionListener { _, action, event ->
            val go = action == EditorInfo.IME_ACTION_GO
            val enter = action == EditorInfo.IME_NULL && event?.keyCode == KeyEvent.KEYCODE_ENTER
            if (!go && !enter) return@setOnEditorActionListener false
            if (go || event?.action == KeyEvent.ACTION_DOWN) {
                dialog.dismiss()
                navigateTo(field.text.toString())
            }
            true
        }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        dialog.show()
        field.requestFocus()
    }

    private fun navigateTo(input: String) {
        val text = input.trim()
        if (text.isEmpty()) return
        val url = addressFor(text)
        if (!url.isSiteUrl()) return openExternally(Uri.parse(url))
        web.loadUrl(url)
        remember(url)
    }

    /** Like a browser's address bar: a web address is gone to, anything else searched for on Google. */
    private fun addressFor(text: String): String = when {
        "://" in text -> text
        ' ' !in text && (Patterns.WEB_URL.matcher(text).matches() || text.startsWith("localhost", ignoreCase = true)) -> "https://$text"
        else -> SEARCH_URL + Uri.encode(text)
    }

    override fun onMenuToggled() = updateBackHandling()

    private inner class SiteChromeClient : WebChromeClient() {
        override fun onShowCustomView(view: View, callback: CustomViewCallback) = fullscreen.enter(view, callback)

        override fun onHideCustomView() = fullscreen.exit()

        override fun onShowFileChooser(
            webView: WebView,
            filePathCallback: ValueCallback<Array<Uri>>,
            fileChooserParams: FileChooserParams,
        ): Boolean = fileChooser.show(filePathCallback, fileChooserParams)
    }

    private companion object {
        const val SPLASH_MAX_MS = 2500L
        const val LAST_PAGE_MAX_MS = 4000L
        const val SETTLE_MS = 300L
        const val SEARCH_URL = "https://www.google.com/search?q="
    }
}
