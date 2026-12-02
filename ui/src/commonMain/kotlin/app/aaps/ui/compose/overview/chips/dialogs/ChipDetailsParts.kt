package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.Canvas
import app.aaps.core.ui.compose.AapsTheme
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.stringResource
import kotlin.math.abs

// Sizes of the drawn parts. The theme has no values for bars and charts.
private val BAR_HEIGHT = 12.dp
private val CHART_HEIGHT = 112.dp
private val BADGE_SIZE = 18.dp
private val SWATCH_SIZE = 10.dp
internal val CHART_STROKE = 2.dp
internal val CHART_DOT_RADIUS = 5.dp

// Width shares of a bar row: label | bar | value | share.
private const val LABEL_WEIGHT = 1.1f
private const val BAR_WEIGHT = 2.6f
private const val VALUE_WEIGHT = 1f
private const val SHARE_WEIGHT = 0.6f

/** Alpha and width of the line under an equation value. */
private const val UNDERLINE_ALPHA = 0.4f
private val UNDERLINE_WIDTH = 1.dp

/** Numbers of the same width, so the values of a sum line up. */
private const val TABULAR_FIGURES = "tnum"

/** How far the ISF text colour is mixed toward the text colour. */
private const val ISF_TEXT_MIX = 0.4f

/** Maths operators of the equation rows. Symbols and maths function names, so nothing to translate. */
internal object Op {

    const val DIVIDE = "÷"
    const val TIMES = "×"
    const val PLUS = "+"
    const val MINUS = "−"
    const val EQUALS = "="
    const val OPEN = "("
    const val CLOSE = ")"
    const val COMMA = ","
    const val ARROW = "→"
    const val LESS = "<"
    const val MIN_OPEN = "min("
    const val AVG_OPEN = "avg("
    const val MAX_OPEN = "max("
    const val ONE_PLUS = "1 +"
    const val TIMES_2 = "× 2"
    const val TIMES_12 = "×12"
    const val APPROX = "≈"
}

/** How a top line is drawn. */
enum class LineEmphasis {

    /** Plain text. */
    NONE,

    /** The value the algorithm uses: a bit stronger. */
    VALUE,

    /** Variable ISF: stronger and italic. In the ISF dialog italic always means variable ISF. */
    VARIABLE,

    /** Average ISF: bold. In the ISF dialog bold always means average ISF. */
    AVERAGE
}

/** One line of the text at the top of a detail dialog. */
@Immutable
data class DialogLine(
    /** The whole line, already formatted with its unit, e.g. "Profile ISF: 6.0 mmol/L". */
    val text: String,
    /** How strong the line is drawn. */
    val emphasis: LineEmphasis = LineEmphasis.NONE
)

/** The value of one horizontal bar. */
@Immutable
data class BarValue(
    /** The value at the right of the bar, formatted, with its unit where one is shown, e.g. "38.2 U". */
    val text: String,
    /** How much of the bar is filled, 0..1. */
    val fraction: Float,
    /** Optional second value at the far right, e.g. the weight "33%". Empty for none. */
    val share: String = ""
)

/** A label on a scale or on a chart axis. */
@Immutable
data class ScaleTick(
    /** Where the label sits, 0..1 along the scale or axis (0 = left or bottom). */
    val fraction: Float,
    /** The label, formatted, e.g. "1.00", "+2h". */
    val label: String
)

/** One point of a chart. Both values are fractions of the plot area, 0..1. */
@Immutable
data class ChartPoint(
    /** 0 = left edge, 1 = right edge. */
    val x: Float,
    /** 0 = bottom, 1 = top. */
    val y: Float
)

/** A coloured part of a bar track, from [start] to [end], both 0..1. Only used by the composables. */
internal data class TrackSegment(val start: Float, val end: Float, val color: Color)

/**
 * The frame every chip detail dialog shares: the look of `SmbInfoDialog`, the top text lines, a divider
 * and then [content]. With no [content] only the lines are shown.
 */
@Composable
internal fun ChipDetailsDialog(
    title: String,
    lines: List<DialogLine>,
    onDismiss: () -> Unit,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge)
            ) {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    lines.forEach { line ->
                        Text(
                            text = line.text,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = when (line.emphasis) {
                                LineEmphasis.NONE                         -> null
                                LineEmphasis.VALUE, LineEmphasis.VARIABLE -> FontWeight.Medium
                                LineEmphasis.AVERAGE                      -> FontWeight.Bold
                            },
                            fontStyle = if (line.emphasis == LineEmphasis.VARIABLE) FontStyle.Italic else null,
                            color = if (line.emphasis == LineEmphasis.NONE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                            textAlign = TextAlign.Center
                        )
                    }
                }
                if (content != null) {
                    HorizontalDivider()
                    content()
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(CoreUiStrings.ok))
            }
        }
    )
}

/** The heading of a bar group or chart: [title] at the start, then [value] (bold) or [unit] (small) at the end. */
@Composable
internal fun SectionHeader(title: String, color: Color, value: String = "", unit: String = "") {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.weight(1f)
        )
        if (value.isNotEmpty()) {
            Text(text = value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = color)
        }
        if (unit.isNotEmpty()) {
            Text(text = unit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * One bar with its label at the start and its value at the end. [segments] are the coloured parts;
 * [markerFraction] draws a dashed line across the bar (e.g. max basal). With [numbered] the label
 * is drawn as a small round number (the meals of the COB dialog).
 */
@Composable
internal fun BarRow(
    label: String,
    value: String,
    segments: List<TrackSegment>,
    share: String = "",
    numbered: Boolean = false,
    markerFraction: Float? = null,
    markerColor: Color = Color.Unspecified
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
    ) {
        Box(modifier = Modifier.weight(LABEL_WEIGHT)) {
            if (numbered) NumberBadge(label)
            else Text(text = label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        BarTrack(
            segments = segments,
            markerFraction = markerFraction,
            markerColor = markerColor,
            modifier = Modifier.weight(BAR_WEIGHT)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.weight(VALUE_WEIGHT)
        )
        if (share.isNotEmpty()) {
            Text(
                text = share,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.weight(SHARE_WEIGHT)
            )
        }
    }
}

/** A bar filled from the start to [BarValue.fraction] in [color]. */
@Composable
internal fun BarRow(label: String, bar: BarValue, color: Color, markerFraction: Float? = null, markerColor: Color = Color.Unspecified) =
    BarRow(
        label = label,
        value = bar.text,
        segments = listOf(TrackSegment(0f, bar.fraction, color)),
        share = bar.share,
        markerFraction = markerFraction,
        markerColor = markerColor
    )

/** A rounded bar track with coloured [segments] and an optional dashed [markerFraction] line. Decorative: the values are text next to it. */
@Composable
internal fun BarTrack(
    segments: List<TrackSegment>,
    modifier: Modifier = Modifier,
    markerFraction: Float? = null,
    markerColor: Color = Color.Unspecified
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerLow
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .clip(CircleShape)
            .background(trackColor)
    ) {
        segments.forEach { segment ->
            val start = segment.start.coerceIn(0f, 1f)
            val end = segment.end.coerceIn(0f, 1f)
            drawRect(
                color = segment.color,
                topLeft = Offset(size.width * minOf(start, end), 0f),
                size = Size(size.width * abs(end - start), size.height)
            )
        }
        markerFraction?.let { fraction ->
            val x = size.width * fraction.coerceIn(0f, 1f)
            drawLine(
                color = markerColor,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = CHART_STROKE.toPx(),
                pathEffect = dashEffect()
            )
        }
    }
}

/** How a legend swatch is drawn. */
internal enum class SwatchStyle { BOX, DOT, LINE, DASHED_LINE, DOTTED_LINE }

/**
 * One legend entry: a small swatch in [color] and [text]. With [onClick] it is a button that explains
 * the line ([onClickLabel] is what a screen reader says it does).
 */
@Composable
internal fun LegendItem(
    text: String,
    color: Color,
    style: SwatchStyle = SwatchStyle.BOX,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small),
        modifier = if (onClick != null) {
            Modifier
                .clip(RoundedCornerShape(AapsSpacing.small))
                .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
                .padding(AapsSpacing.small)
        } else Modifier
    ) {
        Canvas(modifier = Modifier.size(SWATCH_SIZE)) {
            when (style) {
                SwatchStyle.BOX         -> drawRoundRect(color = color, cornerRadius = CornerRadius(size.width / 4))
                SwatchStyle.DOT         -> drawCircle(color = color, radius = size.width / 4)
                SwatchStyle.LINE        -> drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), CHART_STROKE.toPx())
                SwatchStyle.DASHED_LINE -> drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), CHART_STROKE.toPx(), pathEffect = dashEffect())
                SwatchStyle.DOTTED_LINE -> drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), CHART_STROKE.toPx() / 2, StrokeCap.Round, dotEffect())
            }
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textDecoration = if (onClick != null) TextDecoration.Underline else null
        )
    }
}

/** A row of legend items with an optional [note] at the end. */
@Composable
internal fun LegendRow(note: String = "", items: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)
    ) {
        items()
        if (note.isNotEmpty()) {
            Text(
                text = note,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** A small round number, as used for the meals and the steps. */
@Composable
internal fun NumberBadge(number: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(BADGE_SIZE)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.outlineVariant)
    ) {
        Text(text = number, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** The equation rows: under a thin line, no card. */
@Composable
internal fun EquationBox(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.large),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        content()
    }
}

/**
 * One equation: values and operators. Always left to right, also in RTL languages, because
 * maths reads left to right there too. [badge] puts a step number in front.
 */
@Composable
internal fun EquationRow(badge: String = "", content: @Composable RowScope.() -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(AapsSpacing.extraSmall, Alignment.CenterHorizontally)
        ) {
            if (badge.isNotEmpty()) {
                Box(modifier = Modifier.padding(top = AapsSpacing.small)) { NumberBadge(badge) }
            }
            content()
        }
    }
}

/**
 * One value of an equation with its [label] below: plain text in [color] (null = neutral) with a thin
 * underline in the same colour. [result] = the value after "=", drawn bold. [limit] = a limit value
 * (max basal), its underline is dashed in the error colour. [italic] and [labelBold] are for the ISF
 * dialog, where italic means variable ISF and bold means average ISF.
 */
@Composable
internal fun RowScope.EquationTerm(
    value: String,
    label: String,
    color: Color? = null,
    result: Boolean = false,
    limit: Boolean = false,
    italic: Boolean = false,
    labelBold: Boolean = false
) {
    val foreground = color ?: MaterialTheme.colorScheme.onSurface
    val underline = if (limit) MaterialTheme.colorScheme.error else foreground.copy(alpha = UNDERLINE_ALPHA)
    Column(
        modifier = Modifier.weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
            fontWeight = if (result) FontWeight.Bold else FontWeight.Medium,
            fontStyle = if (italic) FontStyle.Italic else null,
            color = foreground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.drawBehind {
                drawLine(
                    color = underline,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = UNDERLINE_WIDTH.toPx(),
                    pathEffect = if (limit) dashEffect() else null
                )
            }
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontStyle = if (italic) FontStyle.Italic else null,
            fontWeight = if (labelBold) FontWeight.Bold else null,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 2
        )
    }
}

/**
 * The ISF colour for text. The plain sensitivity colour is too dark to read as text on the dialog, so
 * it is mixed 40 % toward the text colour. Chart lines keep the plain colour.
 */
@Composable
internal fun isfTextColor(): Color = lerp(AapsTheme.elementColors.sensitivity, MaterialTheme.colorScheme.onSurface, ISF_TEXT_MIX)

/** An operator between equation values, e.g. [Op.DIVIDE]. */
@Composable
internal fun EquationOp(symbol: String) {
    Text(
        text = symbol,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = AapsSpacing.small)
    )
}

/** A small grey note line under an equation. */
@Composable
internal fun EquationNote(text: String, color: Color? = null) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color ?: MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Draws value labels inside a chart. */
internal class ChartText(private val measurer: TextMeasurer, private val style: TextStyle) {

    /** Draws [text] above [anchor] (or below it with [below]), moved inside the canvas when needed. */
    fun draw(
        scope: DrawScope,
        text: String,
        anchor: Offset,
        below: Boolean = false,
        color: Color = Color.Unspecified,
        fontStyle: FontStyle? = null,
        fontWeight: FontWeight? = null
    ) {
        val layout = measurer.measure(
            text,
            style.copy(color = color.takeOrElse { style.color }, fontStyle = fontStyle ?: style.fontStyle, fontWeight = fontWeight ?: style.fontWeight)
        )
        val gap = CHART_DOT_RADIUS.value * scope.density + 2f
        val y = if (below) anchor.y + gap else anchor.y - gap - layout.size.height
        scope.drawText(
            textLayoutResult = layout,
            topLeft = Offset(
                (anchor.x - layout.size.width / 2f).coerceIn(0f, (scope.size.width - layout.size.width).coerceAtLeast(0f)),
                y.coerceIn(0f, (scope.size.height - layout.size.height).coerceAtLeast(0f))
            )
        )
    }
}

/**
 * A chart frame: axes with [xTicks] and [yTicks] labels, then [draw] inside the plot area. [description]
 * is what a screen reader says for the whole chart. Time charts run left to right in every language.
 */
@Composable
internal fun ChartCanvas(
    xTicks: List<ScaleTick>,
    yTicks: List<ScaleTick>,
    description: String,
    draw: DrawScope.(plot: Rect, text: ChartText) -> Unit
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val valueStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
    val axisColor = MaterialTheme.colorScheme.outlineVariant
    val chartText = ChartText(measurer, valueStyle)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT)
            .semantics { contentDescription = description }
    ) {
        val gap = AapsSpacing.small.toPx()
        val yLabels = yTicks.map { measurer.measure(it.label, labelStyle) }
        val xLabels = xTicks.map { measurer.measure(it.label, labelStyle) }
        val left = (yLabels.maxOfOrNull { it.size.width } ?: 0) + gap
        val bottom = size.height - (xLabels.maxOfOrNull { it.size.height } ?: 0) - gap
        val plot = Rect(left, gap, size.width - gap, bottom)
        drawLine(axisColor, Offset(plot.left, plot.top), Offset(plot.left, plot.bottom))
        drawLine(axisColor, Offset(plot.left, plot.bottom), Offset(plot.right, plot.bottom))
        yTicks.forEachIndexed { i, tick ->
            val layout = yLabels[i]
            val y = (plot.yAt(tick.fraction) - layout.size.height / 2f).coerceIn(0f, size.height - layout.size.height)
            drawText(layout, topLeft = Offset(left - gap - layout.size.width, y))
        }
        xTicks.forEachIndexed { i, tick ->
            val layout = xLabels[i]
            val x = (plot.xAt(tick.fraction) - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
            drawText(layout, topLeft = Offset(x, bottom + gap))
        }
        draw(plot, chartText)
    }
}

/** A one-line scale (autosens ratio, target): a track with tick labels under it and [draw] on top. */
@Composable
internal fun ScaleCanvas(
    ticks: List<ScaleTick>,
    description: String,
    draw: DrawScope.(track: Rect, text: ChartText) -> Unit
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val valueStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
    val chartText = ChartText(measurer, valueStyle)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT * 0.6f)
            .semantics { contentDescription = description }
    ) {
        val gap = AapsSpacing.small.toPx()
        val labels = ticks.map { measurer.measure(it.label, labelStyle) }
        val labelHeight = labels.maxOfOrNull { it.size.height } ?: 0
        val trackHeight = BAR_HEIGHT.toPx() * 0.7f
        val centerY = (size.height - labelHeight - gap) * 0.6f
        val track = Rect(CHART_DOT_RADIUS.toPx(), centerY - trackHeight / 2, size.width - CHART_DOT_RADIUS.toPx(), centerY + trackHeight / 2)
        ticks.forEachIndexed { i, tick ->
            val layout = labels[i]
            val x = (track.xAt(tick.fraction) - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
            drawText(layout, topLeft = Offset(x, size.height - labelHeight))
        }
        draw(track, chartText)
    }
}

internal fun Rect.xAt(fraction: Float): Float = left + width * fraction.coerceIn(0f, 1f)
internal fun Rect.yAt(fraction: Float): Float = bottom - height * fraction.coerceIn(0f, 1f)
internal fun Rect.at(point: ChartPoint): Offset = Offset(xAt(point.x), yAt(point.y))

internal fun DrawScope.dashEffect(): PathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))

/** Dots of 1 dp with 2 dp gaps, as the profile basal line of the overview graph. */
internal fun DrawScope.dotEffect(): PathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 2.dp.toPx()))

/** A line through [points] inside [plot]: solid, [dashed], or [dotted] like the prediction lines of the overview graph. */
internal fun DrawScope.drawPolyline(plot: Rect, points: List<ChartPoint>, color: Color, dashed: Boolean = false, dotted: Boolean = false) {
    if (points.size < 2) return
    val path = Path()
    points.forEachIndexed { i, point ->
        val p = plot.at(point)
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    val effect = when {
        dotted -> PathEffect.dashPathEffect(floatArrayOf(0.1f, CHART_STROKE.toPx() * 3))
        dashed -> dashEffect()
        else   -> null
    }
    val width = if (dotted) CHART_STROKE.toPx() * 1.5f else CHART_STROKE.toPx()
    drawPath(path, color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round, pathEffect = effect))
}

/** Fills the area between the [lower] and [upper] lines, which must have the same x values. */
internal fun DrawScope.drawBand(plot: Rect, lower: List<ChartPoint>, upper: List<ChartPoint>, color: Color) {
    if (lower.size < 2 || lower.size != upper.size) return
    val path = Path()
    upper.forEachIndexed { i, point ->
        val p = plot.at(point)
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    lower.asReversed().forEach { point ->
        val p = plot.at(point)
        path.lineTo(p.x, p.y)
    }
    path.close()
    drawPath(path, color)
}

/**
 * A step line: each point holds its value until the next point, as the basal of the overview graph.
 * [fill] colours the area under it; [dotted] draws it like the profile basal.
 */
internal fun DrawScope.drawStepLine(plot: Rect, points: List<ChartPoint>, color: Color, width: Float, fill: Color? = null, dotted: Boolean = false) {
    if (points.size < 2) return
    val line = Path()
    points.forEachIndexed { i, point ->
        val p = plot.at(point)
        if (i == 0) line.moveTo(p.x, p.y) else {
            line.lineTo(p.x, plot.yAt(points[i - 1].y))
            line.lineTo(p.x, p.y)
        }
    }
    if (fill != null) {
        val area = Path().apply {
            addPath(line)
            lineTo(plot.xAt(points.last().x), plot.bottom)
            lineTo(plot.xAt(points.first().x), plot.bottom)
            close()
        }
        drawPath(area, fill)
    }
    drawPath(line, color, style = Stroke(width = width, cap = StrokeCap.Round, pathEffect = if (dotted) dotEffect() else null))
}
