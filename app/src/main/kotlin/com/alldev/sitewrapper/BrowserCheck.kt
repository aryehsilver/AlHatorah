package com.alldev.sitewrapper

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Whether the phone has a web browser, for the long-press menu's "Open link in browser". Some
 * phones, like the Qin, have none, and the option would only fail there. Checked once, in the
 * background as the app starts, so it costs the launch nothing; until it has answered (a few
 * milliseconds), the option stays hidden.
 *
 * A browser is any other app that opens an ordinary web link. Android 11 and later only show the
 * app such apps if the manifest says it looks for them (its <queries>).
 */
object BrowserCheck {
    @Volatile
    var installed = false
        private set

    private val started = AtomicBoolean(false)

    fun start(context: Context) {
        if (!started.compareAndSet(false, true)) return
        val app = context.applicationContext
        thread(name = "BrowserCheck") {
            val link = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE)
            val handlers = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.packageManager.queryIntentActivities(link, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
            } else {
                @Suppress("DEPRECATION")
                app.packageManager.queryIntentActivities(link, PackageManager.MATCH_DEFAULT_ONLY)
            }
            installed = handlers.any { it.activityInfo.packageName != app.packageName }
        }
    }
}
