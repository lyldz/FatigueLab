package com.fatiguelab.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fatiguelab.app.ui.theme.DeepSlateSurface
import com.fatiguelab.app.ui.theme.IceWhite
import com.fatiguelab.app.ui.theme.LabGridBorder
import com.fatiguelab.app.ui.theme.ObsidianBg
import com.fatiguelab.app.ui.theme.PeakCrimson
import com.fatiguelab.app.ui.theme.RecoveryCyan
import com.fatiguelab.app.ui.theme.SlateContainer
import com.fatiguelab.app.ui.theme.TitaniumGray
import com.fatiguelab.app.ui.theme.WarmGold

/** OLED koyu temaya uygun, ince çerçeveli standart kart. */
@Composable
fun LabCard(
    modifier: Modifier = Modifier,
    accentColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = DeepSlateSurface,
        border = BorderStroke(
            width = 1.dp,
            color = accentColor?.copy(alpha = 0.45f) ?: LabGridBorder,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp), content = content)
    }
}

/** Ekran başlığı + açıklama. */
@Composable
fun ScreenHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = IceWhite,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TitaniumGray,
            )
        }
    }
}

/** Bölüm başlığı. */
@Composable
fun SectionTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = IceWhite,
        modifier = modifier,
    )
}

/** Etiketli seçim çipleri (radio grubu). */
@Composable
fun <T> SelectorChips(
    label: String?,
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = TitaniumGray,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((value, text) in options) {
                ChoiceChip(
                    text = text,
                    selected = value == selected,
                    onClick = { onSelect(value) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * Yatay kaydırılabilir seçim çipleri; 5+ seçenekli tür/protokol listeleri
 * dar ekranlarda taşmadan seçilebilir kalır.
 */
@Composable
fun <T> ScrollableSelectorChips(
    label: String?,
    options: List<Pair<T, String>>,
    selected: T?,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (!label.isNullOrBlank()) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = TitaniumGray,
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            for ((value, text) in options) {
                ChoiceChip(
                    text = text,
                    selected = value == selected,
                    onClick = { onSelect(value) },
                )
            }
        }
    }
}

/** Tek seçim çipi. */
@Composable
fun ChoiceChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val background = if (selected) RecoveryCyan.copy(alpha = 0.16f) else DeepSlateSurface
    val border = if (selected) RecoveryCyan else LabGridBorder
    val textColor = if (selected) RecoveryCyan else IceWhite
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .border(1.dp, border, RoundedCornerShape(12.dp))
            .selectable(
                selected = selected,
                onClick = onClick,
                role = Role.RadioButton,
            )
            .padding(horizontal = 10.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** Küçük metrik kartı. */
@Composable
fun MetricCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    caption: String? = null,
    accentColor: Color = RecoveryCyan,
) {
    LabCard(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = TitaniumGray,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = accentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!caption.isNullOrBlank()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = TitaniumGray,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Bilgi/başarı şeridi. */
@Composable
fun InfoBanner(
    message: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val accent = if (isError) PeakCrimson else RecoveryCyan
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = accent.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.4f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = IceWhite,
                modifier = Modifier.weight(1f),
            )
            if (actionLabel != null && onAction != null) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = accent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onAction)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
        }
    }
}

/** Yükleniyor durumu. */
@Composable
fun LoadingState(
    modifier: Modifier = Modifier,
    message: String = "Yükleniyor…",
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CircularProgressIndicator(color = RecoveryCyan)
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = TitaniumGray,
        )
    }
}

/** Hata kutusu + tekrar dene. */
@Composable
fun ErrorStateCard(
    message: String,
    onRetry: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    LabCard(modifier = modifier, accentColor = PeakCrimson) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = IceWhite,
        )
        if (onRetry != null) {
            Spacer(modifier = Modifier.height(10.dp))
            Button(
                onClick = onRetry,
                colors = ButtonDefaults.buttonColors(
                    containerColor = RecoveryCyan,
                    contentColor = ObsidianBg,
                ),
            ) {
                Text(text = "Tekrar dene")
            }
        }
    }
}

/** Boş veri kutusu. */
@Composable
fun EmptyStateCard(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    LabCard(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = IceWhite,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = TitaniumGray,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(12.dp))
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = RecoveryCyan,
                    contentColor = ObsidianBg,
                ),
            ) {
                Text(text = actionLabel)
            }
        }
    }
}

/**
 * Saf Compose [Canvas] çubuk grafiği. Değerler negatif olamaz; tüm değerler
 * sıfırsa ince bir taban çizgisi çizilir. Eksen etiketleri Canvas dışında
 * erişilebilir metin olarak gösterilir.
 */
@Composable
fun BarChart(
    values: List<Float>,
    labels: List<String>,
    modifier: Modifier = Modifier,
    barColor: Color = RecoveryCyan,
    highlightColor: Color = WarmGold,
    highlightIndex: Int? = null,
    height: Dp = 150.dp,
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height),
        ) {
            if (values.isEmpty()) return@Canvas
            val baseline = size.height - 1.dp.toPx()
            drawLine(
                color = LabGridBorder,
                start = Offset(0f, baseline),
                end = Offset(size.width, baseline),
                strokeWidth = 1.dp.toPx(),
            )
            val count = values.size
            val slot = size.width / count
            val gap = (slot * 0.28f).coerceAtMost(8.dp.toPx())
            val barWidth = (slot - gap).coerceAtLeast(2.dp.toPx())
            val maxValue = values.maxOrNull()?.takeIf { it.isFinite() && it > 0f } ?: 0f
            val usableHeight = (size.height - 8.dp.toPx()).coerceAtLeast(1f)
            values.forEachIndexed { index, value ->
                val safeValue = if (value.isFinite() && value > 0f) value else 0f
                val ratio = if (maxValue > 0f) (safeValue / maxValue).coerceIn(0f, 1f) else 0f
                val barHeight = if (ratio > 0f) {
                    (ratio * usableHeight).coerceAtLeast(3.dp.toPx())
                } else {
                    2.dp.toPx()
                }
                val left = index * slot + (slot - barWidth) / 2f
                val color = if (highlightIndex == index) highlightColor else barColor
                drawRoundRect(
                    color = if (ratio > 0f) color else SlateContainer,
                    topLeft = Offset(left, baseline - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(
                        x = (barWidth / 2f).coerceAtMost(5.dp.toPx()),
                        y = (barWidth / 2f).coerceAtMost(5.dp.toPx()),
                    ),
                )
            }
        }
        if (labels.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                labels.forEach { label ->
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = TitaniumGray,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

/** İnce ayırıcı. */
@Composable
fun LabDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(LabGridBorder),
    )
}

/** Tam ekran koyu arka planlı kapsayıcı. */
@Composable
fun LabScreenContainer(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianBg),
    ) {
        content()
    }
}
