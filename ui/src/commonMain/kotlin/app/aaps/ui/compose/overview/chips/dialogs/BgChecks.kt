package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import kotlin.math.abs

/** The lowest value of one prediction on the guard line. [position] is 0..1 of the line. */
@Immutable
data class GuardBarMark(val position: Float, val value: String, val curve: PredictionCurve, val partOfGuard: Boolean)

/**
 * The BG checks of a loop run on one BG line: the lowest predicted values, the low limit and the guard
 * (minGuardBG), and min BG with eventual BG. Plain numbers in the BG unit; positions 0..1 of the line.
 */
@Immutable
data class SmbGuardBar(
    val points: List<GuardBarMark>,
    val lowFraction: Float,
    val low: String,
    val guardFraction: Float,
    val guard: String,
    /** True when the guard is at or above the low limit. */
    val allowed: Boolean,
    /** "43% of carbs left", or empty when the guard does not blend COB and UAM. */
    val carbsLeft: String = "",
    /** "UAM 57%": the rest, the UAM part. */
    val rest: String = "",
    /** The share of carbs left, 0..1, for the bar of COB and UAM. Null when the guard does not blend them. */
    val carbsFraction: Float? = null,
    /** The lines the guard is made of: its block is drawn in their colours, e.g. COB and UAM half and half. */
    val guardFrom: List<PredictionCurve> = emptyList(),
    /** Min BG on the line. Null when not known: then there is no lane to eventual BG either. */
    val minBgFraction: Float? = null,
    val minBg: String = "",
    /** Eventual BG on the line. Null when not known. */
    val eventualFraction: Float? = null,
    val eventual: String = "",
    /** Eventual BG is far past the end of the line: drawn at the end, after a break mark. */
    val eventualOff: Boolean = false,
    /** True when eventual BG is not below min BG: the lane between them is green, else red. */
    val eventualOk: Boolean = true
)

/**
 * One BG change against its limit on a fixed scale: 0 at [zero], the limit at [limitFraction]. Plain numbers in
 * the BG unit per 5 min. [broken]: the value goes past the end of the bar. [bad]: the value switched something off.
 */
@Immutable
data class DeltaRow(
    val value: String,
    val limit: String,
    val zero: Float,
    val valueFraction: Float,
    val limitFraction: Float,
    val broken: Boolean = false,
    val bad: Boolean = false
)

/**
 * [maxDelta] against 20 % of BG: above it SMB is off. [minDelta] against the expected delta: only shown where
 * the loop used it to keep the basal (temp basal, SMB off). Null rows are not shown.
 */
@Immutable
data class DeltaCheck(val maxDelta: DeltaRow?, val minDelta: DeltaRow? = null)

/** The colour of a prediction line in the BG checks. */
@Composable
internal fun guardCurveColor(curve: PredictionCurve): Color = when (curve) {
    PredictionCurve.IOB -> AapsTheme.generalColors.iobPrediction
    PredictionCurve.ZT  -> AapsTheme.generalColors.ztPrediction
    PredictionCurve.COB -> AapsTheme.generalColors.cobPrediction
    PredictionCurve.UAM -> AapsTheme.generalColors.uamPrediction
}

/** The short name of a prediction line in the BG checks. */
@Composable
internal fun guardCurveName(curve: PredictionCurve): String = when (curve) {
    PredictionCurve.IOB -> stringResource(CoreUiStrings.iob)
    PredictionCurve.ZT  -> stringResource(UiStrings.chip_details_zt_prediction)
    PredictionCurve.COB -> stringResource(CoreUiStrings.cob)
    PredictionCurve.UAM -> stringResource(UiStrings.chip_details_uam_prediction)
}

/**
 * The BG checks of the loop, the same in the SMB and the temp basal dialog: the guard line (with the share of
 * carbs left) and the delta rows. A tap on the guard shows what it is made of, a tap near the low line how the
 * low limit is made.
 */
@Composable
internal fun BgChecks(bar: SmbGuardBar?, delta: DeltaCheck?, mix: SmbGuardMix?, lowSource: SmbLowSource?) {
    var showMix by remember { mutableStateOf(false) }
    var showLow by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        bar?.let {
            GuardBar(
                bar = it,
                onGuardClick = if (mix != null) ({ showMix = true }) else null,
                onLowClick = if (lowSource != null) ({ showLow = true }) else null
            )
        }
        delta?.let { DeltaRows(it) }
    }
    mix?.let { if (showMix) GuardMixDialog(it, onDismiss = { showMix = false }) }
    lowSource?.let { if (showLow) LowSourceDialog(it, onDismiss = { showLow = false }) }
}

/**
 * The lowest value of each prediction on one BG line. The parts of the guard are filled dots. The low limit is
 * a dashed red line with the part below it shaded; min BG a dashed green line. The guard is a block in the
 * colours of the lines it is made of, with a red edge when it is below the low limit. Eventual BG is a dot
 * (after a break mark when it is far off). Under the labels a lane from min BG to eventual BG shows the two
 * belong together: green when eventual is not below min BG, red when it is. The share of carbs left is under it.
 */
@Composable
private fun GuardBar(bar: SmbGuardBar, onGuardClick: (() -> Unit)?, onLowClick: (() -> Unit)?) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val track = MaterialTheme.colorScheme.outlineVariant
    val lowColor = MaterialTheme.colorScheme.error
    val minColor = AapsTheme.generalColors.graphBgInRange
    val ink = MaterialTheme.colorScheme.onSurface
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val guardColors = bar.guardFrom.map { guardCurveColor(it) }.ifEmpty { listOf(ink) }
    val above = bar.points.map { Triple(it, guardCurveColor(it.curve), stringResource(UiStrings.chip_details_marker_lowest, guardCurveName(it.curve), it.value)) }
    val guardText = stringResource(UiStrings.chip_details_guard_value, bar.guard)
    val eventualText = stringResource(UiStrings.chip_details_marker_end, bar.eventual)
    val description = stringResource(UiStrings.a11y_guard_bar, bar.guard, bar.low, above.joinToString { it.third })
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(GUARD_BAR_HEIGHT)
            .semantics { contentDescription = description }
            .pointerInput(bar, onGuardClick, onLowClick) {
                detectTapGestures { tap ->
                    val pad = CHART_DOT_RADIUS.toPx() * 2
                    fun x(f: Float) = pad + (size.width - 2 * pad) * f.coerceIn(0f, 1f)
                    // The nearer of the low line and the guard
                    val toLow = abs(tap.x - x(bar.lowFraction))
                    val toGuard = abs(tap.x - x(bar.guardFraction))
                    if (toLow < toGuard) onLowClick?.invoke() else onGuardClick?.invoke()
                }
            }
    ) {
        val pad = CHART_DOT_RADIUS.toPx() * 2
        val left = pad
        val width = size.width - 2 * pad
        fun x(f: Float) = left + width * f.coerceIn(0f, 1f)
        val lineHeight = measurer.measure("0", labelStyle).size.height.toFloat()
        val r = CHART_DOT_RADIUS.toPx() * 0.8f
        val centerY = 3 * r + 2 * lineHeight
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
        // Below the low limit
        drawRect(lowColor.copy(alpha = LOW_SHADE_ALPHA), Offset(left, centerY - 4.dp.toPx()), Size(x(bar.lowFraction) - left, 8.dp.toPx()))
        drawLine(track, Offset(left, centerY), Offset(left + width, centerY), 2.dp.toPx())
        drawLine(lowColor, Offset(x(bar.lowFraction), centerY - 3 * r), Offset(x(bar.lowFraction), centerY + 3 * r), 2.dp.toPx(), pathEffect = dash)
        bar.minBgFraction?.let { drawLine(minColor, Offset(x(it), centerY - 3 * r), Offset(x(it), centerY + 3 * r), 2.dp.toPx(), pathEffect = dash) }
        /** Places labels at the anchors (x, text, colour, bold) in up to two rows away from the line. */
        fun labels(anchors: List<Triple<Float, String, Pair<Color, Boolean>>>, up: Boolean) {
            val rowEnds = floatArrayOf(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
            anchors.sortedBy { it.first }.forEach { (ax, text, style) ->
                val layout = measurer.measure(text, labelStyle.copy(color = style.first, fontWeight = if (style.second) FontWeight.Bold else null))
                val w = layout.size.width.toFloat()
                val tx = (ax - w / 2).coerceIn(0f, size.width - w)
                val row = if (tx >= rowEnds[0]) 0 else 1
                rowEnds[row] = tx + w + 2.dp.toPx()
                val gap = 3 * r
                val ty = if (up) centerY - gap - lineHeight * (row + 1) else centerY + gap + lineHeight * row
                drawText(layout, topLeft = Offset(tx, ty))
            }
        }
        above.forEach { (mark, color, _) ->
            val at = Offset(x(mark.position), centerY)
            if (mark.partOfGuard) drawCircle(color, r, at)
            else {
                drawCircle(surface, r, at)
                drawCircle(color, r, at, style = Stroke(1.5.dp.toPx(), pathEffect = dash))
            }
        }
        // Eventual BG: a dot, after a break mark when it is far off the line
        val ex = bar.eventualFraction?.let { x(it) }
        if (ex != null) {
            if (bar.eventualOff) {
                val bx = ex - 3 * r
                listOf(-r, 0f).forEach { o -> drawLine(quiet, Offset(bx + o - r / 2, centerY + r), Offset(bx + o + r / 2, centerY - r), 1.5.dp.toPx()) }
            }
            drawCircle(ink, r, Offset(ex, centerY))
        }
        // The guard: a block in the colours of the lines it is made of, top to bottom; a red edge when below low
        val gx = x(bar.guardFraction)
        val gw = 10.dp.toPx()
        val gh = 16.dp.toPx()
        val part = gh / guardColors.size
        guardColors.forEachIndexed { i, c -> drawRect(c, Offset(gx - gw / 2, centerY - gh / 2 + i * part), Size(gw, part)) }
        drawRoundRect(
            if (bar.allowed) surface else lowColor,
            Offset(gx - gw / 2, centerY - gh / 2),
            Size(gw, gh),
            CornerRadius(2.dp.toPx()),
            style = Stroke(if (bar.allowed) 1.dp.toPx() else 2.dp.toPx())
        )
        labels(
            above.map { (mark, color, text) -> Triple(x(mark.position), text, color to false) } +
                listOfNotNull(ex?.let { Triple(it, eventualText, ink to true) }),
            up = true
        )
        labels(
            listOfNotNull(
                Triple(x(bar.lowFraction), bar.low, lowColor to false),
                bar.minBgFraction?.let { Triple(x(it), bar.minBg, minColor to false) },
                Triple(gx, guardText, (if (bar.allowed) ink else lowColor) to true)
            ),
            up = false
        )
        // The lane from min BG to eventual BG, under the labels, joined to both by thin lines
        val mx = bar.minBgFraction?.let { x(it) }
        if (mx != null && ex != null) {
            val laneY = centerY + 3 * r + 2 * lineHeight + LANE_GAP.toPx()
            val laneColor = if (bar.eventualOk) minColor else lowColor
            val thin = 1.dp.toPx()
            drawLine(minColor, Offset(mx, centerY + 3 * r), Offset(mx, laneY), thin)
            drawLine(ink, Offset(ex, centerY + r), Offset(ex, laneY), thin)
            val h = LANE_HEIGHT.toPx()
            drawRoundRect(laneColor.copy(alpha = LANE_ALPHA), Offset(minOf(mx, ex), laneY - h / 2), Size(abs(ex - mx), h), CornerRadius(h / 2))
        }
    }
    // The share of carbs left as a bar: COB part and UAM part of the guard
    bar.carbsFraction?.let { f ->
        val cob = guardCurveColor(PredictionCurve.COB)
        val uam = guardCurveColor(PredictionCurve.UAM)
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            BarTrack(segments = listOf(TrackSegment(0f, f, cob), TrackSegment(f, 1f, uam)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                LegendItem(bar.carbsLeft, cob)
                LegendItem(bar.rest, uam)
            }
        }
    }
}

/**
 * The delta rows in their own purple: max delta against 20 % of BG, and min delta against the expected delta.
 * One zero line and one limit line each; a tap on the name explains the check.
 */
@Composable
private fun DeltaRows(delta: DeltaCheck) {
    val color = AapsTheme.generalColors.bgDelta
    var info by remember { mutableStateOf<Boolean?>(null) }
    delta.maxDelta?.let { row ->
        val name = stringResource(UiStrings.chip_details_delta_label)
        DeltaRowView(row, name, color, onClick = { info = true }, onClickLabel = stringResource(UiStrings.chip_details_what_is, name))
        LegendItem(stringResource(UiStrings.chip_details_delta_limit, row.limit), limitColor(row.bad), SwatchStyle.DASHED_LINE)
    }
    delta.minDelta?.let { row ->
        val name = stringResource(UiStrings.chip_details_min_delta_label)
        DeltaRowView(row, name, color, onClick = { info = false }, onClickLabel = stringResource(UiStrings.chip_details_what_is, name))
        LegendItem(stringResource(UiStrings.chip_details_delta_expected, row.limit), limitColor(), SwatchStyle.DASHED_LINE)
    }
    info?.let { max ->
        InfoDialog(stringResource(if (max) UiStrings.chip_details_delta_info_title else UiStrings.chip_details_min_delta_info_title), onDismiss = { info = null }) {
            EquationNote(stringResource(if (max) UiStrings.chip_details_delta_info else UiStrings.chip_details_min_delta_info))
        }
    }
}

/** One delta as a bar from the zero line, striped below 0, red when it switched something off. */
@Composable
private fun DeltaRowView(row: DeltaRow, name: String, color: Color, onClick: () -> Unit, onClickLabel: String) {
    val fill = if (row.bad) MaterialTheme.colorScheme.error else color
    StackedBarRows(row.limitFraction, limitColor(row.bad), zeroFraction = row.zero) {
        BarRow(
            label = name,
            value = row.value,
            segments = listOf(
                if (row.valueFraction >= row.zero) TrackSegment(row.zero, row.valueFraction, fill, broken = row.broken)
                else TrackSegment(row.valueFraction, row.zero, fill, style = SegmentStyle.NEGATIVE)
            ),
            onLabelClick = onClick,
            onLabelClickLabel = onClickLabel,
            emphasis = color
        )
    }
}

/** Alpha of the shade below the low limit. */
private const val LOW_SHADE_ALPHA = 0.2f

/** Room for two rows of names above the line, two rows of values under it and the lane. */
private val GUARD_BAR_HEIGHT = 112.dp

/** The lane from min BG to eventual BG: its height, its gap to the labels and its strength. */
private val LANE_HEIGHT = 6.dp
private val LANE_GAP = 6.dp
private const val LANE_ALPHA = 0.45f
