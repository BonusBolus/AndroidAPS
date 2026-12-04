package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.Canvas
import app.aaps.core.ui.compose.AapsTheme
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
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
import androidx.compose.ui.layout.Layout
import app.aaps.ui.compose.overview.graphs.SECOND_TIER_ALPHA
import kotlin.math.abs
import kotlin.math.roundToInt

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

/** Fill of a [SegmentStyle.LIGHT] part and of a [SegmentStyle.CUT] part. */
private const val LIGHT_FILL_ALPHA = 0.3f
private const val CUT_FILL_ALPHA = 0.1f

/** Fill and border of a [SegmentStyle.BLOCKED] bar: a faint red glow. */
private const val BLOCKED_FILL_ALPHA = 0.08f
private const val BLOCKED_BORDER_ALPHA = 0.5f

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
    const val TIMES_2_OPEN = "2 × ("
    const val TIMES_12 = "×12"
    const val SIXTY_TIMES = "60 ×"
    const val APPROX = "≈"
    const val LN_OPEN = "ln("
    const val PLUS_ONE_CLOSE = "+ 1 )"
    const val GREATER_EQUAL = "≥"
    const val ROUND_OPEN = "round("
    const val DIVIDE_60_ROUND_1 = "÷ 60 , 1 )"
    const val HALF_TIMES_OPEN = "½ × ("
    const val CARBS_DAMPING = "− 1 ) × 0.6 + 1"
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
    val emphasis: LineEmphasis = LineEmphasis.NONE,
    /** A short explanation, shown in a popup when the line is tapped. Empty: the line is not tappable. */
    val info: String = "",
    /** Colours the line, e.g. red for "No SMB in this run". Null: the normal text colour. */
    val tone: StateTone? = null,
    /** A popup the dialog draws itself (with coloured values), instead of [info]. Empty: none. */
    val infoKey: String = ""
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

/**
 * How a part of a bar is drawn. The same look means the same thing in every dialog:
 * [SOLID] what is there or given, [LIGHT] what is needed, [CUT] the part a limit cut off, [BLOCKED] a
 * bar that is empty because the result was blocked.
 */
internal enum class SegmentStyle {

    /** A full fill: IOB, the SMB or the rate given. */
    SOLID,

    /** A light fill with a border: what is needed. */
    LIGHT,

    /** A dashed border with a very light fill and square ends: the part a limit cut off. */
    CUT,

    /** An empty bar with a faint red glow: blocked. */
    BLOCKED,

    /** Light diagonal stripes: still to come (extended carbs). */
    STRIPED
}

/**
 * A coloured part of a bar track, from [start] to [end], both 0..1. Only used by the composables.
 * [outline] is the short form of [SegmentStyle.CUT]: insulin that was needed but is not given.
 */
internal data class TrackSegment(
    val start: Float,
    val end: Float,
    val color: Color,
    val outline: Boolean = false,
    val style: SegmentStyle = if (outline) SegmentStyle.CUT else SegmentStyle.SOLID
)

/**
 * The colour of a limit line or value (max basal, max SMB, max IOB, the lowest target): neutral, because a limit
 * is not a danger. Red stays for what stops insulin (the low limit, a zero temp for low BG, SMB blocked).
 */
@Composable
internal fun limitColor(): Color = MaterialTheme.colorScheme.onSurfaceVariant

/*
 * The three insulin colours. Blue means insulin: IOB is always blue (it is in the body); an SMB or a basal is blue
 * only when it is really given, otherwise grey or red. SMB and basal are the colours of the overview BG graph.
 */

/** IOB: its own indigo, so it is not taken for a bolus. */
@Composable
internal fun iobColor(): Color = AapsTheme.generalColors.iobDetail

/** An SMB or bolus that is given: the bolus triangles of the overview graph. */
@Composable
internal fun smbColor(): Color = AapsTheme.elementColors.insulin

/** A basal that is given, as a fill: the basal area of the overview graph. As text use [smbColor]: this is too light to read. */
@Composable
internal fun basalColor(): Color = AapsTheme.elementColors.insulin.copy(alpha = SECOND_TIER_ALPHA)

/**
 * The frame every chip detail dialog shares: the look of `SmbInfoDialog`, the top text lines, a divider
 * and then [content]. With no [content] only the lines are shown.
 */
@Composable
internal fun ChipDetailsDialog(
    title: String,
    lines: List<DialogLine>,
    onDismiss: () -> Unit,
    lineInfo: (@Composable ColumnScope.(key: String) -> Unit)? = null,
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
                    lines.forEach { DialogLineText(it, lineInfo) }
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

/** A small popup that explains one value: [title], the [content] (equations, notes) and OK. */
@Composable
internal fun InfoDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title, modifier = Modifier.semantics { heading() }) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.large), content = content) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(CoreUiStrings.ok)) } }
    )
}

/**
 * One top line of a detail dialog, centred, drawn as strong as its [DialogLine.emphasis]. A line with an
 * [DialogLine.info] is underlined and opens it in a popup.
 */
@Composable
internal fun DialogLineText(line: DialogLine, lineInfo: (@Composable ColumnScope.(key: String) -> Unit)? = null) {
    var open by remember { mutableStateOf(false) }
    val custom = lineInfo.takeIf { line.infoKey.isNotEmpty() }
    val hasInfo = line.info.isNotEmpty() || custom != null
    Text(
        text = line.text,
        textDecoration = if (hasInfo) TextDecoration.Underline else null,
        modifier = if (hasInfo) Modifier.clickable(role = Role.Button, onClick = { open = true }) else Modifier,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = when (line.emphasis) {
            LineEmphasis.NONE                         -> null
            LineEmphasis.VALUE, LineEmphasis.VARIABLE -> FontWeight.Medium
            LineEmphasis.AVERAGE                      -> FontWeight.Bold
        },
        fontStyle = if (line.emphasis == LineEmphasis.VARIABLE) FontStyle.Italic else null,
        color = line.tone?.let { toneColor(it) }
            ?: if (line.emphasis == LineEmphasis.NONE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center
    )
    if (open) InfoDialog(line.text, onDismiss = { open = false }) {
        if (custom != null) custom(line.infoKey) else EquationNote(line.info)
    }
}

/** The heading of a bar group or chart: [title] at the start, then [value] (bold) or [unit] (small) at the end. */
@Composable
internal fun SectionHeader(title: String, color: Color, value: String = "", unit: String = "", onClick: (() -> Unit)? = null) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        // A title with a tap explains the section: underlined, as the other tappable texts
        Box(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = color,
                textDecoration = if (onClick != null) TextDecoration.Underline else null,
                modifier = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
            )
        }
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
    markerColor: Color = Color.Unspecified,
    moreMarkers: List<BarMarker> = emptyList(),
    valueBold: Boolean = false,
    valueColor: Color = Color.Unspecified,
    onLabelClick: (() -> Unit)? = null,
    onLabelClickLabel: String? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
    ) {
        Box(modifier = Modifier.weight(LABEL_WEIGHT)) {
            if (numbered) NumberBadge(label)
            else Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                // A label with a tap explains the bar: underlined, as the other tappable values
                textDecoration = if (onLabelClick != null) TextDecoration.Underline else null,
                modifier = if (onLabelClick != null) Modifier.clickable(role = Role.Button, onClickLabel = onLabelClickLabel, onClick = onLabelClick) else Modifier
            )
        }
        BarTrack(
            segments = segments,
            markerFraction = markerFraction,
            markerColor = markerColor,
            moreMarkers = moreMarkers,
            modifier = Modifier.weight(BAR_WEIGHT)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = valueColor.takeOrElse { MaterialTheme.colorScheme.onSurface },
            fontWeight = if (valueBold) FontWeight.Bold else null,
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
internal fun BarRow(
    label: String,
    bar: BarValue,
    color: Color,
    markerFraction: Float? = null,
    markerColor: Color = Color.Unspecified,
    onLabelClick: (() -> Unit)? = null,
    onLabelClickLabel: String? = null
) =
    BarRow(
        label = label,
        value = bar.text,
        segments = listOf(TrackSegment(0f, bar.fraction, color)),
        share = bar.share,
        markerFraction = markerFraction,
        markerColor = markerColor,
        onLabelClick = onLabelClick,
        onLabelClickLabel = onLabelClickLabel
    )

/** A line across a bar track at [fraction], dashed (a limit or zero) or solid (a result). */
internal data class BarMarker(val fraction: Float, val color: Color, val dashed: Boolean = true)

/**
 * A rounded bar track with coloured [segments], an optional dashed [markerFraction] line and [moreMarkers].
 * Decorative: the values are text next to it.
 */
@Composable
internal fun BarTrack(
    segments: List<TrackSegment>,
    modifier: Modifier = Modifier,
    markerFraction: Float? = null,
    markerColor: Color = Color.Unspecified,
    moreMarkers: List<BarMarker> = emptyList()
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
            val left = size.width * minOf(start, end)
            val width = size.width * abs(end - start)
            val stroke = CHART_STROKE.toPx()
            // The border inside the part, so it is not cut by the edge of the track
            val inner = Offset(left + stroke / 2, stroke / 2)
            val innerSize = Size((width - stroke).coerceAtLeast(0f), size.height - stroke)
            when (segment.style) {
                SegmentStyle.SOLID   -> drawRect(segment.color, Offset(left, 0f), Size(width, size.height))
                SegmentStyle.LIGHT   -> {
                    drawRect(segment.color.copy(alpha = segment.color.alpha * LIGHT_FILL_ALPHA), Offset(left, 0f), Size(width, size.height))
                    drawRect(segment.color, inner, innerSize, style = Stroke(stroke / 2))
                }
                SegmentStyle.CUT     -> {
                    drawRect(segment.color.copy(alpha = segment.color.alpha * CUT_FILL_ALPHA), Offset(left, 0f), Size(width, size.height))
                    drawRect(segment.color, inner, innerSize, style = Stroke(stroke, pathEffect = dashEffect()))
                }
                SegmentStyle.STRIPED -> {
                    drawRect(segment.color.copy(alpha = segment.color.alpha * CUT_FILL_ALPHA), Offset(left, 0f), Size(width, size.height))
                    clipRect(left, 0f, left + width, size.height) { drawStripes(segment.color) }
                }
                SegmentStyle.BLOCKED -> {
                    drawRect(segment.color.copy(alpha = BLOCKED_FILL_ALPHA), Offset(left, 0f), Size(width, size.height))
                    drawRoundRect(segment.color.copy(alpha = BLOCKED_BORDER_ALPHA), inner, innerSize, CornerRadius(size.height / 2), style = Stroke(stroke))
                }
            }
        }
        (listOfNotNull(markerFraction?.let { BarMarker(it, markerColor) }) + moreMarkers).forEach { marker ->
            val x = size.width * marker.fraction.coerceIn(0f, 1f)
            drawLine(
                color = marker.color,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = CHART_STROKE.toPx(),
                pathEffect = if (marker.dashed) dashEffect() else null
            )
        }
    }
}

/** Where [fraction] of the bar is in a bar row of [width] px: label | bar | value (| share), with the spacing between. */
private fun barX(width: Float, fraction: Float, spacing: Float, hasShare: Boolean, rtl: Boolean): Float {
    val gaps = if (hasShare) 3 else 2
    val weights = LABEL_WEIGHT + BAR_WEIGHT + VALUE_WEIGHT + if (hasShare) SHARE_WEIGHT else 0f
    val unit = (width - spacing * gaps) / weights
    val ltr = unit * LABEL_WEIGHT + spacing + unit * BAR_WEIGHT * fraction.coerceIn(0f, 1f)
    return if (rtl) width - ltr else ltr
}

/**
 * Bar rows under each other with one [limitFraction] line through all of their bars (max SMB, max basal,
 * min carb impact), so the limit reads as one line. The rows are [BarRow]s without their own marker;
 * [hasShare] when they have a share column. [limitLabel] is written under the line, centred on it; with
 * [onLimitClick] it is underlined and opens an explanation.
 */
@Composable
internal fun StackedBarRows(
    limitFraction: Float?,
    limitColor: Color,
    hasShare: Boolean = false,
    limitLabel: String = "",
    onLimitClick: (() -> Unit)? = null,
    onLimitClickLabel: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val spacing = AapsSpacing.medium
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraSmall)) {
        LimitBarRows(limitFraction, limitColor, hasShare, content)
        if (limitFraction != null && limitLabel.isNotEmpty()) {
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            Layout(
                content = {
                    Text(
                        text = limitLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = limitColor,
                        textDecoration = if (onLimitClick != null) TextDecoration.Underline else null,
                        modifier = if (onLimitClick != null) Modifier.clickable(role = Role.Button, onClickLabel = onLimitClickLabel, onClick = onLimitClick) else Modifier
                    )
                },
                modifier = Modifier.fillMaxWidth()
            ) { measurables, constraints ->
                val label = measurables.first().measure(constraints.copy(minWidth = 0))
                val width = constraints.maxWidth
                val x = barX(width.toFloat(), limitFraction, spacing.toPx(), hasShare, rtl)
                layout(width, label.height) { label.place((x - label.width / 2f).roundToInt().coerceIn(0, (width - label.width).coerceAtLeast(0)), 0) }
            }
        }
    }
}

@Composable
private fun LimitBarRows(limitFraction: Float?, limitColor: Color, hasShare: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val spacing = AapsSpacing.medium
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawWithContent {
                drawContent()
                val limit = limitFraction ?: return@drawWithContent
                val x = barX(size.width, limit, spacing.toPx(), hasShare, layoutDirection == LayoutDirection.Rtl)
                drawLine(limitColor, Offset(x, 0f), Offset(x, size.height), CHART_STROKE.toPx(), pathEffect = dashEffect())
            },
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content
    )
}

/** How a legend swatch is drawn. */
internal enum class SwatchStyle { BOX, LIGHT_BOX, DASHED_BOX, STRIPED, DOT, LINE, DASHED_LINE, DOTTED_LINE, RING, DIAMOND, TRIANGLE }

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
                SwatchStyle.LIGHT_BOX   -> {
                    drawRect(color.copy(alpha = color.alpha * LIGHT_FILL_ALPHA))
                    drawRect(color, Offset(0.5.dp.toPx(), 0.5.dp.toPx()), Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()), style = Stroke(1.dp.toPx()))
                }
                SwatchStyle.STRIPED     -> {
                    drawRect(color.copy(alpha = color.alpha * CUT_FILL_ALPHA))
                    clipRect { drawStripes(color) }
                }
                SwatchStyle.TRIANGLE    -> drawPath(
                    Path().apply { moveTo(0f, 1.dp.toPx()); lineTo(size.width, 1.dp.toPx()); lineTo(size.width / 2, size.height - 1.dp.toPx()); close() },
                    color
                )
                SwatchStyle.DASHED_BOX  -> {
                    drawRect(color.copy(alpha = color.alpha * CUT_FILL_ALPHA))
                    drawRect(
                        color = color,
                        topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                        size = Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()),
                        style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 1.5.dp.toPx())))
                    )
                }
                SwatchStyle.DOT         -> drawCircle(color = color, radius = size.width / 4)
                SwatchStyle.LINE        -> drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), CHART_STROKE.toPx())
                SwatchStyle.DASHED_LINE -> drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), CHART_STROKE.toPx(), pathEffect = dashEffect())
                SwatchStyle.DOTTED_LINE -> drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), CHART_STROKE.toPx() / 2, StrokeCap.Round, dotEffect())
                SwatchStyle.RING        -> drawCircle(color = color, radius = size.width / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                SwatchStyle.DIAMOND     -> drawPath(
                    Path().apply {
                        moveTo(center.x, 0f)
                        lineTo(size.width, center.y)
                        lineTo(center.x, size.height)
                        lineTo(0f, center.y)
                        close()
                    },
                    color
                )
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

/** Alpha of [SoftDivider]: a quieter line than the normal divider. */
private const val SOFT_DIVIDER_ALPHA = 0.4f

/** A quiet divider between parts of one block, less strong than the normal divider. */
@Composable
internal fun SoftDivider(modifier: Modifier = Modifier) = HorizontalDivider(modifier = modifier, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SOFT_DIVIDER_ALPHA))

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

/** True inside a compact [EquationRow]: smaller numbers, so a long sum fits on one line. */
private val LocalEquationCompact = compositionLocalOf { false }

/** True inside a dense [EquationRow]: smaller still, for the longest sums. */
private val LocalEquationDense = compositionLocalOf { false }

/** The text style of an equation value or operator, smaller in a compact or dense row. */
@Composable
private fun equationStyle(): TextStyle = when {
    LocalEquationDense.current   -> MaterialTheme.typography.labelMedium
    LocalEquationCompact.current -> MaterialTheme.typography.labelLarge
    else                         -> MaterialTheme.typography.titleSmall
}

/**
 * One equation: values and operators. Always left to right, also in RTL languages, because
 * maths reads left to right there too. [badge] puts a step number in front. Each value keeps its
 * full width; a row that is too wide for the dialog goes on in a second line instead of cutting values.
 */
@Composable
internal fun EquationRow(badge: String = "", compact: Boolean = false, dense: Boolean = false, content: @Composable RowScope.() -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalEquationCompact provides compact, LocalEquationDense provides dense) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compact || dense) AapsSpacing.extraSmall else AapsSpacing.small, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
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
 * dialog, where italic means variable ISF and bold means average ISF. With [onClick] the value is a
 * button that explains it ([onClickLabel] is what a screen reader says it does).
 */
@Composable
internal fun RowScope.EquationTerm(
    value: String,
    label: String,
    color: Color? = null,
    result: Boolean = false,
    limit: Boolean = false,
    italic: Boolean = false,
    labelBold: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null
) {
    val foreground = color ?: MaterialTheme.colorScheme.onSurface
    val underline = if (limit) limitColor() else foreground.copy(alpha = UNDERLINE_ALPHA)
    Column(
        modifier = if (onClick != null) Modifier
            .clip(RoundedCornerShape(AapsSpacing.small))
            .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
        else Modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)
    ) {
        Text(
            text = value,
            style = equationStyle().copy(fontFeatureSettings = TABULAR_FIGURES),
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
            // A value with a tap is underlined in its label, as the other tappable texts
            textDecoration = if (onClick != null) TextDecoration.Underline else null,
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
        style = equationStyle(),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** The algorithm's own reason text under a "Reason" heading, so it is not taken for an equation. */
@Composable
internal fun ReasonBox(reason: String) {
    EquationBox {
        Text(
            text = stringResource(CoreUiStrings.reason),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
    }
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
 * A one-line scale (autosens ratio, target): a track with tick labels under it and [draw] on top.
 * With [roomBelow] there is space for a value label under the track too.
 */
@Composable
internal fun ScaleCanvas(
    ticks: List<ScaleTick>,
    description: String,
    roomBelow: Boolean = false,
    onTickTap: ((Int) -> Unit)? = null,
    draw: DrawScope.(track: Rect, text: ChartText) -> Unit
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val valueStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
    val chartText = ChartText(measurer, valueStyle)
    // Where the tick labels were drawn, for a tap on one
    val tickXs = remember(ticks.size) { MutableList(ticks.size) { 0f } }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT * if (roomBelow) 0.95f else 0.6f)
            .semantics { contentDescription = description }
            .then(
                if (onTickTap == null) Modifier
                else Modifier.pointerInput(onTickTap) {
                    detectTapGestures { tap -> tickXs.indices.minByOrNull { abs(tickXs[it] - tap.x) }?.let { onTickTap(it) } }
                }
            )
    ) {
        val gap = AapsSpacing.small.toPx()
        val labels = ticks.map { measurer.measure(it.label, labelStyle) }
        val labelHeight = labels.maxOfOrNull { it.size.height } ?: 0
        val trackHeight = BAR_HEIGHT.toPx() * 0.7f
        val centerY = (size.height - labelHeight - gap) * if (roomBelow) 0.45f else 0.6f
        val track = Rect(CHART_DOT_RADIUS.toPx(), centerY - trackHeight / 2, size.width - CHART_DOT_RADIUS.toPx(), centerY + trackHeight / 2)
        ticks.forEachIndexed { i, tick ->
            val layout = labels[i]
            val x = (track.xAt(tick.fraction) - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
            drawText(layout, topLeft = Offset(x, size.height - labelHeight))
            if (i < tickXs.size) tickXs[i] = x + layout.size.width / 2f
        }
        draw(track, chartText)
    }
}

/** Diagonal stripes over the whole draw area, every [STRIPE_GAP]; clip it first. */
private fun DrawScope.drawStripes(color: Color) {
    val gap = STRIPE_GAP.toPx()
    var x = -size.height
    while (x < size.width) {
        drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), 1.dp.toPx())
        x += gap
    }
}

/** The space between two stripes of [SegmentStyle.STRIPED]. */
private val STRIPE_GAP = 4.dp

internal fun Rect.xAt(fraction: Float): Float = left + width * fraction.coerceIn(0f, 1f)
internal fun DrawScope.dashEffect(): PathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))

/** Dots of 1 dp with 2 dp gaps, as the profile basal line of the overview graph. */
internal fun DrawScope.dotEffect(): PathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 2.dp.toPx()))
