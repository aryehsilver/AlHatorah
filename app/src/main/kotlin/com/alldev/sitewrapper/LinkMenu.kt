package com.alldev.sitewrapper

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.webkit.WebView
import android.webkit.WebView.HitTestResult
import android.widget.TextView
import android.widget.Toast

/**
 * Long-pressing a link (or an image) offers to open it in the app, open it in the other half of a
 * split screen, preview it in a sheet over the page, open it in the browser (if the phone has
 * one), copy it or share it.
 */
class LinkMenu(
    private val activity: Activity,
    private val open: (String) -> Unit,
    private val openInSplit: (String) -> Unit,
    private val preview: (String) -> Unit,
) : View.OnLongClickListener {

    override fun onLongClick(view: View): Boolean {
        val web = view as WebView
        val hit = web.hitTestResult
        // Nothing linked under the finger: leave the long press to WebView (text selection).
        val extra = hit.extra?.takeIf { it.isNotBlank() } ?: return false

        if (hit.type == HitTestResult.SRC_IMAGE_ANCHOR_TYPE) {
            // For a linked image, extra is the image. Ask WebView for the link around it.
            val reply = Handler(Looper.getMainLooper()) { message ->
                show(message.data.getString("url")?.takeIf { it.isNotBlank() } ?: extra)
                true
            }
            web.requestFocusNodeHref(reply.obtainMessage())
        } else {
            show(linkFor(hit.type, extra))
        }
        return true
    }

    /** WebView strips the scheme from phone, email and map links; put it back so they open. */
    private fun linkFor(type: Int, extra: String) = when (type) {
        HitTestResult.PHONE_TYPE -> "tel:$extra"
        HitTestResult.EMAIL_TYPE -> "mailto:$extra"
        HitTestResult.GEO_TYPE -> "geo:0,0?q=" + Uri.encode(extra)
        else -> extra
    }

    private fun show(link: String) {
        if (activity.isFinishing) return
        val builder = AlertDialog.Builder(activity)
        // The link along the top, with copy and share as icons beside it to keep the list short.
        val header = LayoutInflater.from(builder.context).inflate(R.layout.link_menu_header, null)
        header.findViewById<TextView>(R.id.link_menu_url).text = link
        val actions = buildList {
            if (link.isSiteUrl()) {
                add(R.string.open_link to { open(link) })
                add(R.string.open_in_split to { openInSplit(link) })
                add(R.string.preview_page to { preview(link) })
                if (BrowserCheck.installed) add(R.string.open_in_browser to { ExternalLinks.open(activity, Uri.parse(link)) })
            } else if (link.isWebUrl()) {
                // Another site: the app doesn't show it (internalHosts), so it's for the browser.
                if (BrowserCheck.installed) add(R.string.open_in_browser to { ExternalLinks.open(activity, Uri.parse(link)) })
            } else {
                // tel:, mailto: and map links open in their own apps (the dialler, mail, maps).
                add(R.string.open_link to { ExternalLinks.open(activity, Uri.parse(link)) })
            }
        }
        val dialog = builder.setCustomTitle(header)
            .setItems(actions.map { activity.getString(it.first) }.toTypedArray()) { _, which -> actions[which].second() }
            .create()
        header.findViewById<View>(R.id.link_menu_copy).setOnClickListener {
            dialog.dismiss()
            copy(link)
        }
        header.findViewById<View>(R.id.link_menu_share).setOnClickListener {
            dialog.dismiss()
            share(link)
        }
        dialog.show()
    }

    private fun copy(link: String) {
        activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(link, link))
        // Android 13 and later confirm copies themselves.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(activity, R.string.link_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun share(link: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
        activity.startActivity(Intent.createChooser(send, activity.getString(R.string.share_link)))
    }
}
