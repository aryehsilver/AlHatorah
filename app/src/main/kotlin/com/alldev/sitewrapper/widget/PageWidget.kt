package com.alldev.sitewrapper.widget

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.alldev.sitewrapper.MainActivity
import com.alldev.sitewrapper.R
import java.util.Date
import kotlin.math.roundToInt

class PageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PageWidget()
}

/**
 * The page last open in the app, on the home screen. A widget can't run a web page, so it shows a
 * picture of the page as it was when the app last went into the background (PageSnapshot), from
 * the top down, under the page's title and when it was taken. Being a picture, the only thing a
 * tap can do is go back to the page in the app, so the whole widget does that. Laid out for the
 * widget's exact size, since launchers can make widgets any size.
 */
class PageWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val pages = PageSnapshot.pages(context)
        val appName = context.applicationInfo.loadLabel(context.packageManager).toString()
        val density = context.resources.displayMetrics.density
        provideContent {
            val page by pages.collectAsState()
            PageContent(page, appName, density)
        }
    }
}

// The One UI look the other apps share: a dark card and white text.
private val Card = Color(0xE61C1C1F)
private val Chip = Color(0xFF2C2C31)
private val TextColor = Color(0xFFF2F2F5)

private const val PAD = 8f
private const val HEADER = 36f
private const val GAP = 6f

@Composable
private fun PageContent(page: PageSnapshot.Page?, appName: String, density: Float) {
    val size = LocalSize.current
    val open = actionStartActivity<MainActivity>()
    val pictureW = size.width.value - 2 * PAD
    val pictureH = size.height.value - 2 * PAD - HEADER - GAP
    Column(
        GlanceModifier
            .fillMaxSize()
            .cornerRadius(22.dp)
            .background(Card)
            .clickable(open)
            .padding(PAD.dp),
    ) {
        Header(page, appName)
        // Too short for the picture as well (the launcher allows that): just the header.
        if (pictureH >= 24f) {
            Spacer(GlanceModifier.height(GAP.dp))
            if (page != null) {
                Picture(page, pictureW, pictureH, density, open)
            } else {
                Empty(appName, open)
            }
        }
    }
}

/** The page's title, its site and when the picture was taken. */
@Composable
private fun Header(page: PageSnapshot.Page?, appName: String) {
    val context = LocalContext.current
    Column(
        GlanceModifier.fillMaxWidth().height(HEADER.dp).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WText(page?.title?.takeIf { it.isNotBlank() } ?: appName, 13.sp, weight = FontWeight.Bold)
        if (page != null) {
            val site = page.url?.let { Uri.parse(it).host?.removePrefix("www.") }
            WText(listOfNotNull(site, takenAt(context, page.takenAt)).joinToString(" · "), 10.sp, alpha = 0.6f)
        }
    }
}

@Composable
private fun ColumnScope.Picture(page: PageSnapshot.Page, widthDp: Float, heightDp: Float, density: Float, open: Action) {
    Image(
        ImageProvider(topOfPage(page.image, widthDp, heightDp, density)),
        contentDescription = page.title,
        modifier = GlanceModifier.fillMaxWidth().defaultWeight().cornerRadius(14.dp).background(Chip).clickable(open),
        contentScale = ContentScale.FillBounds,
    )
}

/** Before the app has been opened with the widget in place. */
@Composable
private fun ColumnScope.Empty(appName: String, open: Action) {
    val context = LocalContext.current
    Box(
        GlanceModifier.fillMaxWidth().defaultWeight().cornerRadius(14.dp).background(Chip).clickable(open).padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            context.getString(R.string.widget_empty, appName),
            style = TextStyle(color = ColorProvider(TextColor.copy(alpha = 0.7f)), fontSize = 12.sp, textAlign = TextAlign.Center),
            maxLines = 3,
        )
    }
}

@Composable
private fun WText(
    text: String,
    size: TextUnit,
    weight: FontWeight = FontWeight.Normal,
    alpha: Float = 1f,
    color: Color = TextColor,
) {
    Text(
        text,
        style = TextStyle(color = ColorProvider(color.copy(alpha = alpha)), fontSize = size, fontWeight = weight),
        maxLines = 1,
    )
}

/** The time today, otherwise the date. */
private fun takenAt(context: Context, time: Long): String =
    if (DateUtils.isToday(time)) {
        DateFormat.getTimeFormat(context).format(Date(time))
    } else {
        DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }

/**
 * The part of the picture with the widget's shape, from the top of the page (where its heading
 * and navigation are), no bigger than the widget so the launcher isn't sent more than it shows.
 */
private fun topOfPage(src: Bitmap, widthDp: Float, heightDp: Float, density: Float): Bitmap {
    val w = (widthDp * density).roundToInt().coerceAtLeast(1)
    val h = (heightDp * density).roundToInt().coerceAtLeast(1)
    var cropW = src.width
    var cropH = (src.width.toLong() * h / w).toInt().coerceAtLeast(1)
    if (cropH > src.height) {
        // A widget taller than the screen's shape: the whole height, from the middle.
        cropH = src.height
        cropW = (src.height.toLong() * w / h).toInt().coerceIn(1, src.width)
    }
    val crop = Bitmap.createBitmap(src, (src.width - cropW) / 2, 0, cropW, cropH)
    return if (cropW > w) Bitmap.createScaledBitmap(crop, w, h, true) else crop
}
