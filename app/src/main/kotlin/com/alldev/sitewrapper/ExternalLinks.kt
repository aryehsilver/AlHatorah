package com.alldev.sitewrapper

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast

object ExternalLinks {
    /**
     * Hands [uri] to whichever app handles it: the browser (or the site's own app) for web pages,
     * the dialler for tel:, mail for mailto:, or the app an intent: link names. [loadFallback] is
     * given the web page an intent: link offers for when its app isn't installed.
     */
    fun open(activity: Activity, uri: Uri, loadFallback: ((String) -> Unit)? = null) {
        val intent = if (uri.scheme.equals("intent", ignoreCase = true)) {
            runCatching { Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME) }.getOrNull()?.apply {
                // A web page mustn't be able to aim at one particular component of some app.
                component = null
                selector = null
            }
        } else {
            Intent(Intent.ACTION_VIEW, uri)
        } ?: return failed(activity)
        intent.addCategory(Intent.CATEGORY_BROWSABLE)

        try {
            activity.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // The fallback loads in the app only if it's on the site; otherwise it's for the browser.
            val fallback = intent.getStringExtra("browser_fallback_url")?.takeIf { it.isWebUrl() }
            when {
                fallback == null -> failed(activity)
                loadFallback != null && fallback.isSiteUrl() -> loadFallback(fallback)
                else -> open(activity, Uri.parse(fallback))
            }
        } catch (_: SecurityException) {
            failed(activity)
        }
    }

    private fun failed(activity: Activity) {
        Toast.makeText(activity, R.string.launch_failed, Toast.LENGTH_LONG).show()
    }
}
