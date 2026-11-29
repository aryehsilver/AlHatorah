package com.alldev.sitewrapper

import android.app.Activity
import android.graphics.Color
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.WebChromeClient
import android.widget.FrameLayout
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * A video's full-screen button: WebView hands over a view to show over everything, and the
 * status and navigation bars are hidden until it's done (or Back is pressed).
 */
class FullscreenVideo(private val activity: Activity, private val onChange: () -> Unit) {
    private var container: FrameLayout? = null
    private var callback: WebChromeClient.CustomViewCallback? = null

    val isShowing get() = container != null

    fun enter(view: View, callback: WebChromeClient.CustomViewCallback) {
        if (container != null) {
            callback.onCustomViewHidden()
            return
        }
        val decor = activity.window.decorView as ViewGroup
        container = FrameLayout(activity).apply {
            setBackgroundColor(Color.BLACK)
            addView(view, MATCH_PARENT, MATCH_PARENT)
        }.also { decor.addView(it, MATCH_PARENT, MATCH_PARENT) }
        this.callback = callback

        WindowCompat.getInsetsController(activity.window, decor).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        onChange()
    }

    fun exit() {
        val shown = container ?: return
        val decor = activity.window.decorView as ViewGroup
        WindowCompat.getInsetsController(activity.window, decor).show(WindowInsetsCompat.Type.systemBars())
        decor.removeView(shown)
        container = null
        // WebView calls back into exit() from here when it's us leaving, which is now a no-op.
        callback?.onCustomViewHidden()
        callback = null
        onChange()
    }
}
