package com.alldev.sitewrapper

import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.JavascriptInterface

/**
 * Decides whether pulling down on the page should refresh it.
 *
 * WebView knows whether the page itself is scrolled. Only the page's script knows whether the
 * finger came down inside something that scrolls on its own (a modal, a side panel), where pulling
 * down should scroll that instead, or on something that handles the drag itself (a map, a slider).
 * PageScripts reports that on every touch through window.__siteWrapper.
 *
 * The MAUI build did this by navigating to app://refresh on every touch and scroll event, which is
 * a large part of why scrolling there felt heavy.
 */
class RefreshGuard {
    @Volatile private var blocked = false
    @Volatile private var answered = true
    private var downAt = 0L
    private var atDown = false

    /** Called with every touch on the window, before the views see it. */
    fun onTouch(event: MotionEvent) {
        atDown = event.actionMasked == MotionEvent.ACTION_DOWN
        if (atDown) {
            downAt = event.eventTime
            answered = false
            blocked = false
        }
    }

    /** Forgets the last page's answer when a new page starts. */
    fun reset() {
        blocked = false
        answered = true
    }

    fun blocksRefresh(): Boolean {
        // SwipeRefreshLayout only notes where the finger landed if it isn't blocked on the way down,
        // and the page can't have answered yet, so never block then.
        if (atDown) return false
        // Give the page a moment to answer. One without the script (an error page, say) never
        // does, and after that moment it refreshes as normal.
        return blocked || (!answered && SystemClock.uptimeMillis() - downAt < ANSWER_WAIT_MS)
    }

    @JavascriptInterface
    fun setRefreshBlocked(value: Boolean) {
        blocked = value
        answered = true
    }

    private companion object {
        const val ANSWER_WAIT_MS = 300
    }
}
