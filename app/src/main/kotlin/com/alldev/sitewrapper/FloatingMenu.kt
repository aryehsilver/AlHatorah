package com.alldev.sitewrapper

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.webkit.WebView
import android.widget.ImageButton
import androidx.core.view.isVisible

/**
 * The round "⋯" button and the column of page controls that pops out of it: back, forward,
 * refresh, desktop/mobile site, clear cookies and cache and (if site.properties allows it) edit
 * URL.
 *
 * Holding the button picks it up to drag somewhere else. Let go and it settles against the
 * nearer side, at the height it was dropped, and stays there next time; the menu then pops out
 * above it, or below if it's too near the top.
 */
class FloatingMenu(
    private val root: ViewGroup,
    private val web: WebView,
    private val prefs: SitePrefs,
    private val actions: Actions,
) {

    interface Actions {
        fun goBack()
        fun goForward()
        fun refreshPage()
        fun toggleDesktopSite()
        fun clearSiteData()
        fun editUrl()
        fun onMenuToggled()
    }

    private val button: View = root.findViewById(R.id.fab)
    private val panel: View = root.findViewById(R.id.menu)
    private val back: ImageButton = root.findViewById(R.id.menu_back)
    private val forward: ImageButton = root.findViewById(R.id.menu_forward)
    private val refresh: ImageButton = root.findViewById(R.id.menu_refresh)
    private val desktop: ImageButton = root.findViewById(R.id.menu_desktop)
    private val clearData: ImageButton = root.findViewById(R.id.menu_clear_data)
    private val editUrl: ImageButton = root.findViewById(R.id.menu_edit_url)

    // The gaps the button keeps from the sides and from the top and bottom, as it had in the MAUI build.
    private val sideGap = root.context.dp(10).toFloat()
    private val endGap = root.context.dp(5).toFloat()
    private val panelGap = root.context.dp(5).toFloat()

    private var onLeft = prefs.menuButtonOnLeft
    private var heightFraction = prefs.menuButtonHeight
    private var dragging = false
    private var grabX = 0f
    private var grabY = 0f

    var isOpen = false
        private set

    init {
        button.setOnClickListener { if (isOpen) close() else open() }
        button.setOnLongClickListener { pickUp(); true }
        button.setOnTouchListener(::onButtonTouch)
        back.setOnClickListener { close(); actions.goBack() }
        forward.setOnClickListener { close(); actions.goForward() }
        refresh.setOnClickListener { close(); actions.refreshPage() }
        desktop.setOnClickListener { close(); actions.toggleDesktopSite() }
        clearData.setOnClickListener { close(); actions.clearSiteData() }
        editUrl.setOnClickListener { close(); actions.editUrl() }
        editUrl.isVisible = BuildConfig.ALLOW_URL_EDIT

        // Rotation, the keyboard and the like change the space; keep the button's place in it.
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            placeButton()
            if (isOpen) placePanel()
        }
    }

    /** The button shows what tapping it switches to: a phone in desktop mode, a monitor otherwise. */
    fun showDesktopMode(on: Boolean) {
        desktop.setImageResource(if (on) R.drawable.ic_mobile else R.drawable.ic_desktop)
        desktop.contentDescription = root.context.getString(if (on) R.string.mobile_site else R.string.desktop_site)
    }

    fun open() {
        isOpen = true
        setUsable(back, web.canGoBack())
        setUsable(forward, web.canGoForward())
        placePanel()

        // Grow out of the button, as in the MAUI build (200ms, cubic ease-out).
        panel.animate().cancel()
        panel.scaleX = 0.1f
        panel.scaleY = 0.1f
        panel.alpha = 0f
        panel.visibility = View.VISIBLE
        panel.animate().scaleX(1f).scaleY(1f).alpha(1f)
            .setDuration(200).setInterpolator(DecelerateInterpolator(1.5f))
            .start()
        actions.onMenuToggled()
    }

    fun close() {
        if (!isOpen) return
        isOpen = false
        // 150ms, cubic ease-in. A cancelled animation skips its end action, so reopening mid-way is safe.
        panel.animate().cancel()
        panel.animate().scaleX(0.1f).scaleY(0.1f).alpha(0f)
            .setDuration(150).setInterpolator(AccelerateInterpolator(1.5f))
            .withEndAction { panel.visibility = View.INVISIBLE }
            .start()
        actions.onMenuToggled()
    }

    /** Touching anywhere else closes the menu, without taking the touch from the page. */
    fun onTouchDown(screenX: Float, screenY: Float) {
        if (isOpen && !panel.containsScreenPoint(screenX, screenY) && !button.containsScreenPoint(screenX, screenY)) close()
    }

    // Where the button can go: inside the bars (root's padding), keeping its gaps.
    private fun leftmost() = root.paddingLeft + sideGap
    private fun rightmost() = root.width - root.paddingRight - sideGap - button.width
    private fun topmost() = root.paddingTop + endGap
    private fun bottommost() = root.height - root.paddingBottom - endGap - button.height
    private fun restingX() = if (onLeft) leftmost() else rightmost()
    private fun restingY() = topmost() + heightFraction * (bottommost() - topmost()).coerceAtLeast(0f)

    private fun placeButton() {
        if (dragging || button.width == 0 || root.width == 0) return
        button.animate().cancel()
        button.x = restingX()
        button.y = restingY()
    }

    /**
     * Lines the menu up with the button's outer edge, above it, or below if it only fits there.
     * Where it fits neither way (a phone in landscape, with the button part way down), it pops
     * out beside the button instead, towards the middle, so it never covers the button.
     */
    private fun placePanel() {
        val buttonX = restingX()
        val buttonY = restingY()
        val top = root.paddingTop.toFloat()
        val bottom = (root.height - root.paddingBottom).toFloat()
        val above = buttonY - panelGap - panel.height
        val below = buttonY + button.height + panelGap

        if (above >= top || below + panel.height <= bottom) {
            val opensUp = above >= top
            panel.x = if (onLeft) buttonX else buttonX + button.width - panel.width
            panel.y = if (opensUp) above else below
            panel.pivotX = panel.width / 2f
            panel.pivotY = if (opensUp) panel.height.toFloat() else 0f
        } else {
            panel.x = if (onLeft) buttonX + button.width + panelGap else buttonX - panelGap - panel.width
            panel.y = (buttonY + button.height / 2f - panel.height / 2f).coerceIn(top, maxOf(top, bottom - panel.height))
            panel.pivotX = if (onLeft) 0f else panel.width.toFloat()
            panel.pivotY = buttonY + button.height / 2f - panel.y
        }
    }

    private fun pickUp() {
        close()
        dragging = true
        button.animate().cancel()
        button.animate().scaleX(1.15f).scaleY(1.15f).translationZ(root.context.dp(6).toFloat()).setDuration(120).start()
    }

    // Before the hold registers, touches go on to the button as usual, so a tap still opens the
    // menu and a quick swipe over it doesn't move it. Once picked up, moves drag it. The release
    // still goes to the button so it lets go of its pressed look; after a long press it isn't a click.
    @SuppressLint("ClickableViewAccessibility") // Tapping still works through the click listener.
    private fun onButtonTouch(view: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                grabX = event.rawX - button.x
                grabY = event.rawY - button.y
            }
            MotionEvent.ACTION_MOVE -> if (dragging) {
                button.x = (event.rawX - grabX).coerceIn(leftmost(), maxOf(leftmost(), rightmost()))
                button.y = (event.rawY - grabY).coerceIn(topmost(), maxOf(topmost(), bottommost()))
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) drop()
        }
        return false
    }

    private fun drop() {
        dragging = false
        onLeft = button.x + button.width / 2f < root.width / 2f
        val range = bottommost() - topmost()
        heightFraction = if (range > 0) ((button.y - topmost()) / range).coerceIn(0f, 1f) else 1f
        prefs.menuButtonOnLeft = onLeft
        prefs.menuButtonHeight = heightFraction
        button.animate().x(restingX()).scaleX(1f).scaleY(1f).translationZ(0f)
            .setDuration(200).setInterpolator(DecelerateInterpolator(1.5f))
            .start()
    }

    private fun setUsable(button: View, usable: Boolean) {
        button.isEnabled = usable
        button.alpha = if (usable) 1f else 0.35f
    }
}
