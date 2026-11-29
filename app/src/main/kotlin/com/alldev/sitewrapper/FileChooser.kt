package com.alldev.sitewrapper

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebChromeClient.FileChooserParams
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts

/** Lets the page's file inputs (<input type="file">) pick files, as MAUI's WebView did. */
class FileChooser(activity: ComponentActivity) {
    private var pending: ValueCallback<Array<Uri>>? = null

    // Registered when the activity is constructed, as registerForActivityResult requires.
    private val picker = activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val picked = if (result.resultCode == Activity.RESULT_OK) result.data?.let(::urisIn) else null
        pending?.onReceiveValue(picked)
        pending = null
    }

    /** Returns false (WebView then cancels the input) if there's no app to pick with. */
    fun show(callback: ValueCallback<Array<Uri>>, params: FileChooserParams): Boolean {
        pending?.onReceiveValue(null)
        pending = callback

        val types = mimeTypes(params.acceptTypes)
        val intent = Intent(Intent.ACTION_GET_CONTENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType(types.singleOrNull() ?: "*/*")
        if (types.size > 1) intent.putExtra(Intent.EXTRA_MIME_TYPES, types.toTypedArray())
        if (params.mode == FileChooserParams.MODE_OPEN_MULTIPLE) intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)

        return try {
            picker.launch(intent)
            true
        } catch (_: ActivityNotFoundException) {
            pending = null
            false
        }
    }

    // An input's accept list mixes MIME types ("image/png") and extensions (".pdf"); the picker
    // only takes MIME types. (Not a block comment: a "/" followed by "*" in one would open another.)
    private fun mimeTypes(accept: Array<String>?): List<String> = accept.orEmpty()
        .flatMap { it.split(',') }
        .map { it.trim().lowercase() }
        .filter { it.isNotEmpty() }
        .mapNotNull { if (it.startsWith('.')) MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.drop(1)) else it }
        .distinct()

    private fun urisIn(data: Intent): Array<Uri>? {
        val clip = data.clipData
        val uris = if (clip != null) List(clip.itemCount) { clip.getItemAt(it).uri } else listOfNotNull(data.data)
        return uris.filterNotNull().takeIf { it.isNotEmpty() }?.toTypedArray()
    }
}
