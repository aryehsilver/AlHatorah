package com.alldev.sitewrapper

import android.content.Context
import androidx.core.content.edit

/**
 * The last page visited and the desktop-site choice. They live in the same preferences file, under
 * the same keys, that the MAUI build's Preferences used, so updating over it keeps both.
 */
class SitePrefs(context: Context) {
    private val prefs = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)

    var lastUrl: String?
        // The MAUI build sometimes stored the URL as a quoted JavaScript string.
        get() = runCatching { prefs.getString(KEY_LAST_URL, null) }.getOrNull()
            ?.trim()?.removeSurrounding("\"")?.takeIf { it.isSiteUrl() }
        set(value) = prefs.edit { putString(KEY_LAST_URL, value) }

    var desktopMode: Boolean
        get() = runCatching { prefs.getBoolean(KEY_DESKTOP_MODE, false) }.getOrDefault(false)
        set(value) = prefs.edit { putBoolean(KEY_DESKTOP_MODE, value) }

    /** Which side the ⋯ button has been dragged to. */
    var menuButtonOnLeft: Boolean
        get() = prefs.getBoolean(KEY_BUTTON_ON_LEFT, false)
        set(value) = prefs.edit { putBoolean(KEY_BUTTON_ON_LEFT, value) }

    /** How far down the ⋯ button has been dragged: 0 at the top to 1 at the bottom (where it starts). */
    var menuButtonHeight: Float
        get() = prefs.getFloat(KEY_BUTTON_HEIGHT, 1f)
        set(value) = prefs.edit { putFloat(KEY_BUTTON_HEIGHT, value) }

    private companion object {
        // prefsKeyPrefix in site.properties: each MAUI wrapper prefixed its keys differently.
        const val KEY_LAST_URL = "${BuildConfig.PREFS_KEY_PREFIX}StartUrl"
        const val KEY_DESKTOP_MODE = "${BuildConfig.PREFS_KEY_PREFIX}DesktopMode"
        const val KEY_BUTTON_ON_LEFT = "menuButtonOnLeft"
        const val KEY_BUTTON_HEIGHT = "menuButtonHeight"
    }
}
