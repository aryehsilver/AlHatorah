package com.alldev.sitewrapper

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.compose
import androidx.lifecycle.lifecycleScope
import com.alldev.sitewrapper.widget.PageWidget
import com.alldev.sitewrapper.widget.PageWidgetReceiver
import kotlinx.coroutines.launch

/**
 * Debug builds only: draws the page widget at several sizes from the real saved picture, to check
 * every layout without placing widgets on the home screen. (Open the app and leave it first, so
 * there's a picture.)
 *
 *     adb shell am start -n com.sitewrappertemplate.android.debug/com.alldev.sitewrapper.WidgetGalleryActivity --ei from 2
 *
 * --ez pin true also asks the launcher to put a real one on the home screen.
 */
class WidgetGalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (intent.getBooleanExtra("pin", false)) {
            AppWidgetManager.getInstance(this).requestPinAppWidget(ComponentName(this, PageWidgetReceiver::class.java), null, null)
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(px(18f), px(8f), px(18f), px(24f))
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(0xFF5A6470.toInt()); addView(column) })

        // --ei from N skips the first N sizes, to reach the big ones without scrolling.
        val from = intent.getIntExtra("from", 0)
        lifecycleScope.launch {
            for ((w, h) in Sizes.drop(from)) {
                val views = PageWidget().compose(this@WidgetGalleryActivity, size = DpSize(w.dp, h.dp))
                column.addView(
                    TextView(this@WidgetGalleryActivity).apply {
                        text = "${w.toInt()} × ${h.toInt()} dp"
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        setPadding(0, px(10f), 0, px(3f))
                    },
                )
                val frame = FrameLayout(this@WidgetGalleryActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(px(w), px(h))
                }
                frame.addView(views.apply(this@WidgetGalleryActivity, frame))
                column.addView(frame)
            }
        }
    }

    private fun px(dp: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp, resources.displayMetrics).toInt()

    private companion object {
        /** Widths and heights in dp, on AppLauncher's 4×4 grid: two and four cells wide, one to four tall. */
        val Sizes = listOf(
            170f to 60f, 170f to 200f,
            350f to 60f, 350f to 110f, 350f to 200f, 350f to 300f, 350f to 400f,
        )
    }
}
