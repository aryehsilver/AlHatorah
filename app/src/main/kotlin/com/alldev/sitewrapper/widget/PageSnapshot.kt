package com.alldev.sitewrapper.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.util.Log
import android.webkit.WebView
import androidx.core.content.edit
import androidx.core.util.AtomicFile
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The picture of the page as it was when the app last went into the background, with the page's
 * title and address, how far down it was scrolled and when it was taken. The home-screen widget
 * shows it, and the app shows it while starting up until the live page has drawn. Kept on disk, so
 * both still have it after the app has been closed or the phone restarted.
 */
object PageSnapshot {
    /** [scrollY] is in the WebView's own pixels, as WebView.scrollY gives it. */
    class Page(val image: Bitmap, val title: String?, val url: String?, val takenAt: Long, val scrollY: Int)

    private const val IMAGE_FILE = "page_snapshot.jpg"
    private const val PREFS = "page_snapshot"
    private const val KEY_TITLE = "title"
    private const val KEY_URL = "url"
    private const val KEY_TAKEN_AT = "takenAt"
    private const val KEY_SCROLL_Y = "scrollY"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val latest = MutableStateFlow<Page?>(null)
    private val loading = Mutex()
    private var loaded = false

    /** The latest picture, read from disk the first time it's asked for. */
    suspend fun pages(context: Context): StateFlow<Page?> {
        loading.withLock {
            if (!loaded) {
                latest.value = withContext(Dispatchers.IO) { read(context.applicationContext) }
                loaded = true
            }
        }
        return latest
    }

    /**
     * Draws the page as it is on screen and passes it to the widgets. Called as the app goes into
     * the background, so the drawing never holds up anything on screen; saving and redrawing the
     * widgets happen off the main thread.
     */
    fun capture(web: WebView) {
        if (web.width == 0 || web.height == 0) return
        val context = web.context.applicationContext
        val image = runCatching {
            Bitmap.createBitmap(web.width, web.height, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = Canvas(bitmap)
                // WebView draws the page at its scroll position; line that up with the bitmap.
                canvas.translate(-web.scrollX.toFloat(), -web.scrollY.toFloat())
                web.draw(canvas)
            }
        }.getOrElse {
            Log.w("PageSnapshot", "Couldn't draw the page", it)
            return
        }
        // A page that drew nothing (one colour all over) would only replace a good picture.
        if (image.isOneColour()) {
            image.recycle()
            return
        }
        val page = Page(image, web.title, web.url, System.currentTimeMillis(), web.scrollY)
        scope.launch {
            runCatching { write(context, page) }.onFailure { Log.w("PageSnapshot", "Couldn't save the page", it) }
            loading.withLock {
                latest.value = page
                loaded = true
            }
            runCatching { PageWidget().updateAll(context) }.onFailure { Log.w("PageSnapshot", "Couldn't update widgets", it) }
        }
    }

    /** Checks a 9×9 grid of points across the picture. */
    private fun Bitmap.isOneColour(): Boolean {
        val first = getPixel(0, 0)
        for (i in 0..8) for (j in 0..8) {
            if (getPixel((width - 1) * i / 8, (height - 1) * j / 8) != first) return false
        }
        return true
    }

    private fun write(context: Context, page: Page) {
        val file = AtomicFile(File(context.filesDir, IMAGE_FILE))
        val out = file.startWrite()
        try {
            page.image.compress(Bitmap.CompressFormat.JPEG, 85, out)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit(commit = true) {
            putString(KEY_TITLE, page.title)
            putString(KEY_URL, page.url)
            putLong(KEY_TAKEN_AT, page.takenAt)
            putInt(KEY_SCROLL_Y, page.scrollY)
        }
    }

    /** The saved picture, read from disk. Slow-ish (it decodes a JPEG): call it off the main thread. */
    fun read(context: Context): Page? {
        val file = File(context.filesDir, IMAGE_FILE)
        if (!file.exists()) return null
        val image = runCatching { AtomicFile(file).openRead().use(BitmapFactory::decodeStream) }.getOrNull() ?: return null
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Page(
            image,
            prefs.getString(KEY_TITLE, null),
            prefs.getString(KEY_URL, null),
            prefs.getLong(KEY_TAKEN_AT, file.lastModified()),
            prefs.getInt(KEY_SCROLL_Y, 0),
        )
    }
}
