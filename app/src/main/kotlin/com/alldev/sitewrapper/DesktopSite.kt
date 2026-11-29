package com.alldev.sitewrapper

import android.content.Context
import android.webkit.WebSettings

/** What "desktop site" changes: the user agent, and the width pages are laid out at (PageScripts). */
object DesktopSite {
    /** Wide enough for most sites' desktop layout; the page is then zoomed out to fit the screen. */
    const val VIEWPORT_WIDTH = 1024

    /**
     * Desktop Chrome on Windows, at the same Chrome version as this phone's WebView so sites don't
     * call it out of date. (The MAUI build sent a fixed Chrome 117.)
     */
    fun userAgent(context: Context): String {
        val chrome = Regex("""Chrome/(\d+)""").find(WebSettings.getDefaultUserAgent(context))?.groupValues?.get(1) ?: "140"
        return "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$chrome.0.0.0 Safari/537.36"
    }
}
