package com.alldev.sitewrapper

import android.content.Context
import android.net.Uri
import android.view.View
import android.webkit.WebView
import kotlin.math.roundToInt

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

fun String.isWebUrl(): Boolean = startsWith("https://", ignoreCase = true) || startsWith("http://", ignoreCase = true)

/**
 * Whether the app may show this page: a web address on one of internalHosts in site.properties
 * (or a subdomain of one). With internalHosts blank, every web address is.
 */
fun String.isSiteUrl(): Boolean = isWebUrl() && Uri.parse(this).isInternal()

/** Whether this address's host is one of internalHosts or a subdomain of one; true when the list is blank. */
fun Uri.isInternal(): Boolean {
    val hosts = BuildConfig.INTERNAL_HOSTS
    if (hosts.isEmpty()) return true
    val host = host?.lowercase()?.trimEnd('.') ?: return false
    return hosts.any { host == it || host.endsWith(".$it") }
}

/**
 * What every WebView in the app has: scripts and site storage on, pinch-zoom without the
 * on-screen zoom buttons, and pages laid out as a phone browser lays them out.
 */
fun WebView.useSiteSettings() = with(settings) {
    javaScriptEnabled = true
    domStorageEnabled = true
    setSupportZoom(true)
    builtInZoomControls = true
    displayZoomControls = false
    useWideViewPort = true
    loadWithOverviewMode = true
}

/** Whether a point in screen coordinates (MotionEvent.rawX/rawY) falls on this view. */
fun View.containsScreenPoint(x: Float, y: Float): Boolean {
    val at = IntArray(2)
    getLocationOnScreen(at)
    return x >= at[0] && x < at[0] + width && y >= at[1] && y < at[1] + height
}
