package com.fatiguelab.app.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.fatiguelab.app.MainActivity
import com.fatiguelab.app.data.cache.FatigueSnapshotStore
import com.fatiguelab.app.ui.theme.fatigueHeatColor

/**
 * FatigueLab ana ekran widget'ı (2×2 kompakt ve 4×2 geniş).
 *
 * Veriyi yalnızca [FatigueSnapshotStore] içindeki küçük JSON özetinden okur;
 * Room veya ağ çağrısı yapmaz. Tıklanınca [MainActivity] açılır.
 */
class FatigueWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(COMPACT_SIZE, WIDE_SIZE))

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Dosya I/O'sı küçüktür (birkaç yüz bayt); ağ/Room erişimi yoktur.
        val snapshot = FatigueSnapshotStore(context).load()
        provideContent {
            val widthDp = LocalSize.current.width.value
            val compact = widthDp < FatigueWidgetPresenter.WIDE_LAYOUT_THRESHOLD_DP
            val presentation = FatigueWidgetPresenter.present(snapshot = snapshot, compact = compact)
            FatigueWidgetContent(presentation)
        }
    }

    companion object {
        /** 2×2 hücre için tipik minimum widget boyutu. */
        val COMPACT_SIZE = DpSize(110.dp, 110.dp)

        /** 4×2 hücre için tipik minimum widget boyutu. */
        val WIDE_SIZE = DpSize(250.dp, 110.dp)
    }
}

/** `APPWIDGET_UPDATE` alıcısı; Glance widget'ına standart kanaldan bağlanır. */
class FatigueWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FatigueWidget()
}

/** Widget paleti: koyu OLED zemin + termal skala uyumlu renkler. */
internal object FatigueWidgetPalette {
    val BACKGROUND = Color(0xFF0B0F12)
    val TEXT_PRIMARY = Color(0xFFF1F5F9)
    val TEXT_MUTED = Color(0xFF94A3B8)
    val ACCENT = Color(0xFF00D4FF)
    val BAR_TRACK = Color(0xFF263042)

    fun heatColor(fatiguePercent: Int): Color =
        fatigueHeatColor(fatiguePercent.toFloat().coerceIn(0f, 100f))
}

@Composable
internal fun FatigueWidgetContent(presentation: FatigueWidgetPresentation) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(ColorProvider(FatigueWidgetPalette.BACKGROUND))
            .padding(horizontal = 12.dp, vertical = 9.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.Top,
        horizontalAlignment = Alignment.Start,
    ) {
        when {
            presentation.isEmpty -> EmptyWidgetContent(presentation)
            presentation.compact -> CompactWidgetContent(presentation)
            else -> WideWidgetContent(presentation)
        }
    }
}

@Composable
private fun ColumnScope.EmptyWidgetContent(presentation: FatigueWidgetPresentation) {
    Box(
        modifier = GlanceModifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = presentation.emptyMessage,
            style = TextStyle(
                color = ColorProvider(FatigueWidgetPalette.TEXT_MUTED),
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            ),
        )
    }
}

/** 2×2 kompakt: genel hazırlık skoru + en yorgun 2 kas + son güncelleme. */
@Composable
private fun ColumnScope.CompactWidgetContent(presentation: FatigueWidgetPresentation) {
    Text(
        text = presentation.title,
        style = TextStyle(
            color = ColorProvider(FatigueWidgetPalette.ACCENT),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        ),
        maxLines = 1,
    )
    Text(
        text = presentation.scoreText,
        style = TextStyle(
            color = ColorProvider(FatigueWidgetPalette.TEXT_PRIMARY),
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
        ),
        maxLines = 1,
    )
    Spacer(modifier = GlanceModifier.height(2.dp))
    for (row in presentation.muscles) {
        CompactMuscleRow(row)
    }
    Spacer(modifier = GlanceModifier.defaultWeight())
    Text(
        text = presentation.updatedText,
        style = TextStyle(
            color = ColorProvider(FatigueWidgetPalette.TEXT_MUTED),
            fontSize = 8.sp,
        ),
        maxLines = 1,
    )
}

@Composable
private fun CompactMuscleRow(row: FatigueWidgetMuscleRow) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.labelTr,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                color = ColorProvider(FatigueWidgetPalette.TEXT_PRIMARY),
                fontSize = 10.sp,
            ),
            maxLines = 1,
        )
        Text(
            text = row.percentText,
            style = TextStyle(
                color = ColorProvider(FatigueWidgetPalette.heatColor(row.fatiguePercent)),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

/** 4×2 geniş: başlık + en yorgun 5 kas (% ve renk çubuğu) + son güncelleme. */
@Composable
private fun ColumnScope.WideWidgetContent(presentation: FatigueWidgetPresentation) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "FatigueLab",
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                color = ColorProvider(FatigueWidgetPalette.ACCENT),
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
        Text(
            text = presentation.summaryText,
            style = TextStyle(
                color = ColorProvider(FatigueWidgetPalette.TEXT_PRIMARY),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
    Spacer(modifier = GlanceModifier.height(2.dp))
    for (row in presentation.muscles) {
        WideMuscleRow(row)
    }
    Spacer(modifier = GlanceModifier.defaultWeight())
    Text(
        text = presentation.updatedText,
        style = TextStyle(
            color = ColorProvider(FatigueWidgetPalette.TEXT_MUTED),
            fontSize = 8.sp,
        ),
        maxLines = 1,
    )
}

@Composable
private fun WideMuscleRow(row: FatigueWidgetMuscleRow) {
    Row(
        modifier = GlanceModifier.fillMaxWidth().padding(vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = row.labelTr,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(
                color = ColorProvider(FatigueWidgetPalette.TEXT_PRIMARY),
                fontSize = 10.sp,
            ),
            maxLines = 1,
        )
        Text(
            text = row.percentText,
            modifier = GlanceModifier.padding(end = 8.dp),
            style = TextStyle(
                color = ColorProvider(FatigueWidgetPalette.heatColor(row.fatiguePercent)),
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
        WidgetBar(row = row)
    }
}

@Composable
private fun WidgetBar(row: FatigueWidgetMuscleRow) {
    Box(
        modifier = GlanceModifier
            .width(FatigueWidgetPresenter.MAX_BAR_WIDTH_DP.dp)
            .height(6.dp)
            .background(ColorProvider(FatigueWidgetPalette.BAR_TRACK))
            .cornerRadius(3.dp),
    ) {
        if (row.barWidthDp > 0f) {
            Box(
                modifier = GlanceModifier
                    .width(row.barWidthDp.dp)
                    .fillMaxHeight()
                    .background(ColorProvider(FatigueWidgetPalette.heatColor(row.fatiguePercent)))
                    .cornerRadius(3.dp),
            ) {}
        }
    }
}
