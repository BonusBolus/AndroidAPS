package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import kotlin.math.abs

/** The lowest value of one prediction on the guard line. [position] is 0..1 of the line. */
@Immutable
data class GuardBarMark(val position: Float, val value: String, val curve: PredictionCurve, val partOfGuard: Boolean)

/** One part of the guard: [fraction] 0..1 of the guard comes from [curve], e.g. "43% of carbs left". */
@Immutable
data class GuardShare(val curve: PredictionCurve, val fraction: Float, val text: String)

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
    /** What the guard is made of, always one of four: COB and UAM, COB alone, UAM alone or IOB alone. */
    val shares: List<GuardShare> = emptyList(),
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
    /** The line whose end set eventual BG: the small centre of the dot is in its colour. Null when naive + dev set it. */
    val eventualFrom: PredictionCurve? = null,
    /** True when eventual BG is not below min BG: the lane between them is green, else red. */
    val eventualOk: Boolean = true,
    /** BG itself is below the low limit: the check fails too, as `DetermineBasalSMB` checks `bg < low || guard < low`. */
    val bgBelowLow: Boolean = false
) {
    /** The low check of the loop: BG and the guard at or above the low limit. */
    val passed: Boolean get() = allowed && !bgBelowLow
}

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
    val bad: Boolean = false,
    /** The popup: how the delta is picked and its limit made, as bars. Null when the deltas are not stored. */
    val popup: DeltaPopup? = null
)

/**
 * The popup of a delta row. First how the delta is picked ([pick]: when each delta is measured, then the deltas as
 * bars with a line at the one taken). Then max delta shows BG with its 20 % lane, which runs down as the limit line of
 * the Δ max bar; min delta shows how dev and naive + dev are made ([eventual]), how Δ expected is made, and Δ min
 * against it. Plain numbers in the BG unit (per 5 min). [zoom] fits the bottom rows; [full] (max delta only) is the
 * whole BG scale.
 */
@Immutable
data class DeltaPopup(
    val pick: DeltaPick,
    /** 20 % of BG, or Δ expected. */
    val limit: String,
    val bad: Boolean,
    /** BG of the run and its share for the limit, e.g. "20%" (max delta only). [shareApprox]: the shown numbers are rounded. */
    val bg: String? = null,
    val share: String = "",
    val shareApprox: Boolean = false,
    /** How Δ expected is made (min delta only): `BGI + ( target − eventual ) ÷ 24`. Null when not stored. */
    val expected: DeltaFactorSum? = null,
    /** How dev and naive + dev are made (min delta only). Null when not stored. */
    val eventual: SmbEventual? = null,
    val zoom: DeltaScale,
    val full: DeltaScale? = null
)

/** Positions 0..1 on one delta scale. [terms] only on the scale of the deltas. [bg] can be above 1: then BG is off the bar, an arrow. */
@Immutable
data class DeltaScale(val zero: Float, val terms: List<Float> = emptyList(), val result: Float, val limit: Float, val bg: Float? = null)

/**
 * [maxDelta] against 20 % of BG: above it SMB is off (SMB dialog). [minDelta] against the expected delta (temp basal
 * dialog), with [smbLine] above it: min delta counts only with SMB off. The min delta row is always shown; grey when
 * this run did not use it ([minUsed]), with [minNote] saying why it is used or not. Null rows are not shown.
 */
@Immutable
data class DeltaCheck(
    val maxDelta: DeltaRow?,
    val minDelta: DeltaRow? = null,
    val minUsed: Boolean = true,
    val minNote: String = "",
    /** False when a delta check changed the result of this run: a cross before the title, else a check mark. */
    val passed: Boolean = true,
    /** SMB on or off in this run, with the reason, e.g. "SMB off: guard below low". */
    val smbLine: String = ""
)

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

/** What a tap on the guard line opens. */
private enum class GuardTarget { LOW, MIN_BG, GUARD }

/**
 * The guard check: the guard line with its labels and the COB/UAM share bar, with a pass mark. A tap on a label opens
 * how that value is made. The same in the SMB and the temp basal dialog.
 */
@Composable
internal fun GuardChecks(bar: SmbGuardBar, mix: SmbGuardMix?, lowSource: SmbLowSource?, eventualCounts: Boolean = false) {
    var open by remember { mutableStateOf<GuardTarget?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        val showMix = if (mix != null) ({ open = GuardTarget.GUARD }) else null
        SectionHeader(stringResource(UiStrings.chip_details_guard_label), MaterialTheme.colorScheme.onSurface, onTitleClick = showMix, passed = bar.passed && (!eventualCounts || bar.eventualOk))
        GuardBar(
            bar = bar,
            onClick = { target -> if (target != GuardTarget.LOW || lowSource != null) if (target != GuardTarget.GUARD || mix != null) open = target }
        )
        GuardShares(bar.shares)
    }
    when (open) {
        GuardTarget.GUARD  -> mix?.let { GuardMixDialog(it, onDismiss = { open = null }) }
        GuardTarget.LOW    -> lowSource?.let { LowSourceDialog(it, onDismiss = { open = null }) }
        GuardTarget.MIN_BG -> MinBgDialog(bar.minBg, onDismiss = { open = null })
        null               -> Unit
    }
}

/** The delta check: the purple delta rows with a pass mark, after a soft divider when [divider]. */
@Composable
internal fun DeltaChecks(delta: DeltaCheck, divider: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        if (divider) SoftDivider()
        SectionHeader(stringResource(UiStrings.chip_details_delta_title), AapsTheme.generalColors.bgDelta, passed = delta.passed)
        DeltaRows(delta)
    }
}

/** One label of the guard line: drawn at [x], opens [target] on a tap. */
private class GuardLabel(val x: Float, val anchorY: Float, val layout: TextLayoutResult, val target: GuardTarget)

/** Where the labels were drawn, for the taps. Written while drawing, read by the tap handler. */
private class GuardHits {

    val boxes = mutableListOf<Pair<Rect, GuardTarget>>()
}

/**
 * The lowest value of each prediction on one BG line, as rings like the "lowest" mark of the prediction chart.
 * The low limit is a dashed red line with the part below it shaded; min BG a dashed green line. The guard is a
 * block in the colours of the lines it is made of (its value is in the guard popup). Eventual BG is a white dot with
 * a small centre in the colour of the line that set it, dark for naive + dev (after a break mark when it is far off). Lows are labelled above the line, the
 * limits below it, in one row, or two when one does not fit. Under the labels two lanes, each in its own row:
 * low limit to guard, then min BG to eventual BG. A lane is soft green when it passes, strong red when not.
 */
@Composable
private fun GuardBar(bar: SmbGuardBar, onClick: (GuardTarget) -> Unit) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val track = MaterialTheme.colorScheme.outlineVariant
    val lowColor = MaterialTheme.colorScheme.error
    val minColor = AapsTheme.generalColors.graphBgInRange
    val ink = MaterialTheme.colorScheme.onSurface
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val guardColors = bar.guardFrom.map { guardCurveColor(it) }.ifEmpty { listOf(ink) }
    // White, so it is not taken for a COB or UAM low; only its small centre tells the line that set it
    val eventualCenter = bar.eventualFrom?.let { guardCurveColor(it) } ?: surface
    val above = bar.points.map { Triple(it, guardCurveColor(it.curve), stringResource(UiStrings.chip_details_marker_lowest, guardCurveName(it.curve), it.value)) }
    val eventualText = stringResource(UiStrings.chip_details_marker_end, bar.eventual)
    val separator = stringResource(UiStrings.chip_details_label_separator)
    val description = stringResource(UiStrings.a11y_guard_bar, bar.guard, bar.low, above.joinToString { it.third })
    val lowAction = stringResource(UiStrings.chip_details_low_how)
    val minAction = stringResource(UiStrings.chip_details_what_is, stringResource(UiStrings.chip_details_min_bg))
    val guardAction = stringResource(UiStrings.chip_details_guard_how)
    val hits = remember { GuardHits() }
    fun measure(text: String, color: Color, bold: Boolean = false, underline: Boolean = false) =
        measurer.measure(text, labelStyle.copy(color = color, fontWeight = if (bold) FontWeight.Bold else null, textDecoration = if (underline) TextDecoration.Underline else null))
    val aboveLayouts = above.map { (mark, color, text) -> mark.position to measure(text, color) } +
        listOfNotNull(bar.eventualFraction?.let { it to measure(eventualText, ink, bold = true) })
    val belowLayouts = listOfNotNull(
        Triple(bar.lowFraction, measure(bar.low, lowColor, underline = true), GuardTarget.LOW),
        bar.minBgFraction?.let { Triple(it, measure(bar.minBg, minColor, underline = true), GuardTarget.MIN_BG) }
    )
    val density = LocalDensity.current
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val widthPx = constraints.maxWidth.toFloat()
        // Only the rows the labels need: one when they fit side by side, else two
        val geometry = with(density) {
            val pad = CHART_DOT_RADIUS.toPx() * 2
            val lineHeight = measurer.measure("0", labelStyle).size.height.toFloat()
            val r = CHART_DOT_RADIUS.toPx() * 0.8f
            fun x(f: Float) = pad + (widthPx - 2 * pad) * f.coerceIn(0f, 1f)
            val space = 2.dp.toPx()
            val aboveRows = if (fitsOneRow(aboveLayouts.map { x(it.first) to it.second.size.width.toFloat() }, widthPx, space)) 1 else 2
            val belowRows = if (fitsOneRow(belowLayouts.map { x(it.first) to it.second.size.width.toFloat() }, widthPx, space)) 1 else 2
            val centerY = 3 * r + aboveRows * lineHeight
            // The lanes a bit lower and further apart, so the connecting lines have room between tight labels
            val laneRow = (LANE_HEIGHT + LANE_BAD_EXTRA + LANE_GAP + GUARD_LANE_DROP / 2).toPx()
            val guardLaneY = centerY + 3 * r + belowRows * lineHeight + (LANE_GAP + GUARD_LANE_DROP).toPx()
            GuardGeometry(pad, lineHeight, r, centerY, guardLaneY, guardLaneY + laneRow, guardLaneY + laneRow + laneRow / 2)
        }
        val height = with(density) { geometry.height.toDp() }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .semantics {
                    contentDescription = description
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(guardAction) { onClick(GuardTarget.GUARD); true },
                        CustomAccessibilityAction(lowAction) { onClick(GuardTarget.LOW); true },
                        bar.minBgFraction?.let { CustomAccessibilityAction(minAction) { onClick(GuardTarget.MIN_BG); true } }
                    )
                }
                .pointerInput(bar) {
                    detectTapGestures { tap ->
                        val slop = TAP_SLOP.toPx()
                        // A label first, else the nearest line
                        hits.boxes.firstOrNull { it.first.inflate(slop).contains(tap) }?.let { onClick(it.second); return@detectTapGestures }
                        fun x(f: Float) = geometry.pad + (size.width - 2 * geometry.pad) * f.coerceIn(0f, 1f)
                        val lines = listOfNotNull(
                            x(bar.lowFraction) to GuardTarget.LOW,
                            x(bar.guardFraction) to GuardTarget.GUARD,
                            bar.minBgFraction?.let { x(it) to GuardTarget.MIN_BG }
                        )
                        onClick(lines.minBy { abs(tap.x - it.first) }.second)
                    }
                }
        ) {
            hits.boxes.clear()
            val (pad, lineHeight, r, centerY) = geometry
            val left = pad
            val width = size.width - 2 * pad
            fun x(f: Float) = left + width * f.coerceIn(0f, 1f)
            val thin = 1.dp.toPx()
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
            // Below the low limit
            drawRect(lowColor.copy(alpha = LOW_SHADE_ALPHA), Offset(left, centerY - 4.dp.toPx()), Size(x(bar.lowFraction) - left, 8.dp.toPx()))
            drawLine(track, Offset(left, centerY), Offset(left + width, centerY), 2.dp.toPx())
            drawLine(lowColor, Offset(x(bar.lowFraction), centerY - 3 * r), Offset(x(bar.lowFraction), centerY + 3 * r), 2.dp.toPx(), pathEffect = dash)
            bar.minBgFraction?.let { drawLine(minColor, Offset(x(it), centerY - 3 * r), Offset(x(it), centerY + 3 * r), 2.dp.toPx(), pathEffect = dash) }
            // The lows as rings, as the "lowest" mark of the prediction chart
            above.forEach { (mark, color, _) ->
                val at = Offset(x(mark.position), centerY)
                drawCircle(surface, r, at)
                drawCircle(color, r, at, style = Stroke(2.dp.toPx()))
            }
            // Eventual BG: a white dot with a centre in the colour of the line that set it, after a break mark when far off
            val ex = bar.eventualFraction?.let { x(it) }
            if (ex != null) {
                if (bar.eventualOff) {
                    val bx = ex - 3 * r
                    listOf(-r, 0f).forEach { o -> drawLine(quiet, Offset(bx + o - r / 2, centerY + r), Offset(bx + o + r / 2, centerY - r), 1.5.dp.toPx()) }
                }
                drawCircle(ink, r, Offset(ex, centerY))
                drawCircle(eventualCenter, r * EVENTUAL_CENTER_SHARE, Offset(ex, centerY))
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
            val gap = 3 * r
            val sep = measure(separator, quiet)
            val aboveBoxes = placeLabels(
                aboveLayouts.map { (f, layout) -> GuardLabel(x(f), centerY - r, layout, GuardTarget.GUARD) },
                up = true, lineY = centerY, gap = gap, lineHeight = lineHeight, separator = sep, leader = quiet, thin = thin
            )
            val belowBoxes = placeLabels(
                belowLayouts.map { (f, layout, target) -> GuardLabel(x(f), centerY + 3 * r, layout, target) },
                up = false, lineY = centerY, gap = gap, lineHeight = lineHeight, separator = sep, leader = quiet, thin = thin
            )
            hits.boxes += aboveBoxes + belowBoxes
            val labels = belowBoxes.map { it.first }
            /** A lane from [from] to [to] at [y], joined to both by thin lines that stop at a label. */
            fun lane(from: Float, fromColor: Color, fromY: Float, to: Float, toColor: Color, toY: Float, y: Float, ok: Boolean) {
                gappedLine(fromColor, from, fromY, y, labels, thin)
                gappedLine(toColor, to, toY, y, labels, thin)
                if (ok) {
                    val h = LANE_HEIGHT.toPx()
                    drawRoundRect(minColor.copy(alpha = LANE_ALPHA), Offset(minOf(from, to), y - h / 2), Size(abs(to - from), h), CornerRadius(h / 2))
                } else {
                    // Not passed: the problem is strong, with a solid red edge
                    val h = (LANE_HEIGHT + LANE_BAD_EXTRA).toPx()
                    val topLeft = Offset(minOf(from, to), y - h / 2)
                    drawRoundRect(lowColor.copy(alpha = LANE_BAD_ALPHA), topLeft, Size(abs(to - from), h), CornerRadius(h / 2))
                    drawRoundRect(lowColor, topLeft, Size(abs(to - from), h), CornerRadius(h / 2), style = Stroke(thin))
                }
            }
            // Row 1: the low limit to the guard; row 2: min BG to eventual BG (its lines pass row 1)
            lane(x(bar.lowFraction), lowColor, centerY + gap, gx, ink, centerY + gh / 2, geometry.guardLaneY, bar.allowed)
            val mx = bar.minBgFraction?.let { x(it) }
            if (mx != null && ex != null) lane(mx, minColor, centerY + gap, ex, ink, centerY + r, geometry.eventualLaneY, bar.eventualOk)
        }
    }
}

/** Where the parts of the guard line are, in px: worked out before drawing so the canvas is only as high as it needs. */
private data class GuardGeometry(
    val pad: Float,
    val lineHeight: Float,
    val r: Float,
    val centerY: Float,
    val guardLaneY: Float,
    val eventualLaneY: Float,
    val height: Float
)

/** True when labels of these widths, centred at their x (clamped to the canvas), fit side by side in one row. */
private fun fitsOneRow(labels: List<Pair<Float, Float>>, total: Float, space: Float): Boolean {
    var end = Float.NEGATIVE_INFINITY
    labels.sortedBy { it.first }.forEach { (x, w) ->
        val tx = (x - w / 2).coerceIn(0f, (total - w).coerceAtLeast(0f))
        if (tx < end) return false
        end = tx + w + space
    }
    return true
}

/**
 * Draws [labels] at their anchors, away from the line ([up]: above it). Up to two rows; a label in the second
 * row gets a thin leader line to its anchor. When that does not fit, all labels of this side go in one shared
 * row, side by side with [separator] between them, each with a leader line. Returns where each label went.
 */
private fun DrawScope.placeLabels(
    labels: List<GuardLabel>,
    up: Boolean,
    lineY: Float,
    gap: Float,
    lineHeight: Float,
    separator: TextLayoutResult,
    leader: Color,
    thin: Float
): List<Pair<Rect, GuardTarget>> {
    val sorted = labels.sortedBy { it.x }
    fun rowTop(row: Int) = if (up) lineY - gap - lineHeight * (row + 1) else lineY + gap + lineHeight * row
    val space = 2.dp.toPx()
    // Try two rows
    val rowEnds = floatArrayOf(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
    val placed = mutableListOf<Pair<GuardLabel, Offset>>()
    var fits = true
    for (label in sorted) {
        val w = label.layout.size.width.toFloat()
        val tx = (label.x - w / 2).coerceIn(0f, size.width - w)
        val row = (0..1).firstOrNull { tx >= rowEnds[it] }
        if (row == null) {
            fits = false
            break
        }
        rowEnds[row] = tx + w + space
        placed += label to Offset(tx, rowTop(row))
    }
    if (!fits) {
        // One shared row, in the far row so the leader lines have room
        placed.clear()
        val sepWidth = separator.size.width.toFloat()
        val total = sorted.sumOf { it.layout.size.width.toDouble() }.toFloat() + sepWidth * (sorted.size - 1)
        val center = sorted.map { it.x }.average().toFloat()
        var tx = (center - total / 2).coerceIn(0f, (size.width - total).coerceAtLeast(0f))
        sorted.forEachIndexed { i, label ->
            if (i > 0) {
                drawText(separator, topLeft = Offset(tx, rowTop(1)))
                tx += sepWidth
            }
            placed += label to Offset(tx, rowTop(1))
            tx += label.layout.size.width
        }
    }
    return placed.map { (label, at) ->
        val size = Size(label.layout.size.width.toFloat(), label.layout.size.height.toFloat())
        val box = Rect(at, size)
        // A leader line from the label to its anchor when the label is not right next to it
        if (at.y != rowTop(0) || abs(box.center.x - label.x) > size.width / 2) {
            val edge = if (up) box.bottom else box.top
            drawLine(leader, Offset(box.center.x, edge), Offset(label.x, label.anchorY), thin)
        }
        drawText(label.layout, topLeft = at)
        label.layout.placeholderRects.filterNotNull().forEach { drawClock(label.layout.layoutInput.style.color, at + it.topLeft, it.size) }
        box to label.target
    }
}

/** A vertical line at [x] from [from] to [to] that stops at each of [labels], so it never runs through text. */
private fun DrawScope.gappedLine(color: Color, x: Float, from: Float, to: Float, labels: List<Rect>, width: Float) {
    val pad = 2.dp.toPx()
    val cuts = labels.filter { x >= it.left - pad && x <= it.right + pad }.map { (it.top - pad) to (it.bottom + pad) }.sortedBy { it.first }
    var y = from
    for ((top, bottom) in cuts) {
        if (bottom <= y || top >= to) continue
        if (top > y) drawLine(color, Offset(x, y), Offset(x, top), width)
        y = maxOf(y, bottom)
    }
    if (y < to) drawLine(color, Offset(x, y), Offset(x, to), width)
}

/**
 * The "With SMB" check on one BG line, drawn like the guard: naive (a diamond), IOB ⏱↓ (a triangle), their average
 * (a block) and the target (dashed). Names above the line, average and target under it. Under the labels a lane
 * from the average to the target: strong red when the average is below target (basal is held back), else soft green.
 */
@Composable
internal fun SmbAverageLine(low: TbrSmbLowTemp) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val track = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val iob = AapsTheme.generalColors.iobPrediction
    val target = AapsTheme.elementColors.tempTarget
    val lowColor = MaterialTheme.colorScheme.error
    val okColor = AapsTheme.generalColors.graphBgInRange
    val naiveText = stringResource(UiStrings.chip_details_marker_naive, low.naive)
    val iobText = stringResource(UiStrings.chip_details_marker_lowest_after, stringResource(CoreUiStrings.iob), low.minIob)
    val averageText = stringResource(UiStrings.chip_details_average_value, low.average)
    val targetText = stringResource(UiStrings.chip_details_target_line, low.target)
    val separator = stringResource(UiStrings.chip_details_label_separator)
    val description = stringResource(UiStrings.a11y_smb_average_line, low.naive, low.minIob, low.average, low.target)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(GUARD_BAR_HEIGHT)
            .semantics { contentDescription = description }
    ) {
        val pad = CHART_DOT_RADIUS.toPx() * 2
        val left = pad
        val width = size.width - 2 * pad
        fun x(f: Float) = left + width * f.coerceIn(0f, 1f)
        val lineHeight = measurer.measure("0", labelStyle).size.height.toFloat()
        val r = CHART_DOT_RADIUS.toPx() * 0.8f
        val centerY = 3 * r + 2 * lineHeight
        val thin = 1.dp.toPx()
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
        fun measure(text: String, color: Color, bold: Boolean = false) =
            measurer.measure(AnnotatedString(text), labelStyle.copy(color = color, fontWeight = if (bold) FontWeight.Bold else null), placeholders = clockSpaces(text))
        val nx = x(low.naiveFraction)
        val ix = x(low.minIobFraction)
        val ax = x(low.averageFraction)
        val tx = x(low.targetFraction)
        drawLine(track, Offset(left, centerY), Offset(left + width, centerY), 2.dp.toPx())
        drawLine(target, Offset(tx, centerY - 3 * r), Offset(tx, centerY + 3 * r), 2.dp.toPx(), pathEffect = dash)
        // Thin dotted lines from naive and IOB ↓ to their average
        listOf(nx, ix).forEach { drawLine(quiet, Offset(it, centerY + r), Offset(ax, centerY + r), thin, pathEffect = dash) }
        // Naive: a diamond, as in the prediction chart
        drawPath(
            Path().apply {
                moveTo(nx, centerY - r * 1.3f)
                lineTo(nx + r * 1.3f, centerY)
                lineTo(nx, centerY + r * 1.3f)
                lineTo(nx - r * 1.3f, centerY)
                close()
            },
            ink
        )
        // The lowest IOB after the start time: a triangle, as in the prediction chart
        drawPath(
            Path().apply {
                moveTo(ix - r * 1.2f, centerY - r)
                lineTo(ix + r * 1.2f, centerY - r)
                lineTo(ix, centerY + r * 1.2f)
                close()
            },
            iob
        )
        // The average: a block, like the guard block
        val bw = 10.dp.toPx()
        val bh = 16.dp.toPx()
        drawRoundRect(ink, Offset(ax - bw / 2, centerY - bh / 2), Size(bw, bh), CornerRadius(2.dp.toPx()))
        val gap = 3 * r
        placeLabels(
            listOf(
                GuardLabel(nx, centerY - r, measure(naiveText, ink), GuardTarget.GUARD),
                GuardLabel(ix, centerY - r, measure(iobText, iob), GuardTarget.GUARD)
            ),
            up = true, lineY = centerY, gap = gap, lineHeight = lineHeight, separator = measure(separator, quiet), leader = quiet, thin = thin
        )
        val below = placeLabels(
            listOf(
                GuardLabel(ax, centerY + bh / 2, measure(averageText, ink, bold = true), GuardTarget.GUARD),
                GuardLabel(tx, centerY + 3 * r, measure(targetText, target), GuardTarget.GUARD)
            ),
            up = false, lineY = centerY, gap = gap, lineHeight = lineHeight, separator = measure(separator, quiet), leader = quiet, thin = thin
        ).map { it.first }
        // The lane from the average to the target, under the labels
        val laneY = centerY + gap + 2 * lineHeight + LANE_GAP.toPx()
        gappedLine(ink, ax, centerY + bh / 2, laneY, below, thin)
        gappedLine(target, tx, centerY + 3 * r, laneY, below, thin)
        if (low.belowTarget) {
            val h = (LANE_HEIGHT + LANE_BAD_EXTRA).toPx()
            val topLeft = Offset(minOf(ax, tx), laneY - h / 2)
            drawRoundRect(lowColor.copy(alpha = LANE_BAD_ALPHA), topLeft, Size(abs(tx - ax), h), CornerRadius(h / 2))
            drawRoundRect(lowColor, topLeft, Size(abs(tx - ax), h), CornerRadius(h / 2), style = Stroke(thin))
        } else {
            val h = LANE_HEIGHT.toPx()
            drawRoundRect(okColor.copy(alpha = LANE_ALPHA), Offset(minOf(ax, tx), laneY - h / 2), Size(abs(tx - ax), h), CornerRadius(h / 2))
        }
    }
}

/** What the guard is made of as one bar, always: COB and UAM, or one line alone at 100 %. */
@Composable
private fun GuardShares(shares: List<GuardShare>) {
    if (shares.isEmpty()) return
    val colors = shares.map { guardCurveColor(it.curve) }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        var from = 0f
        BarTrack(segments = shares.mapIndexed { i, share -> TrackSegment(from, (from + share.fraction).also { from = it }, colors[i]) })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            shares.forEachIndexed { i, share -> LegendItem(share.text, colors[i]) }
        }
    }
}

/** What min BG is. Opened from the min BG value on the guard line. */
@Composable
private fun MinBgDialog(minBg: String, onDismiss: () -> Unit) {
    InfoDialog(stringResource(UiStrings.chip_details_min_bg_value, minBg), onDismiss) {
        EquationNote(stringResource(UiStrings.chip_details_min_bg_info))
    }
}

/**
 * The delta rows in their own purple: max delta against 20 % of BG, and min delta against the expected delta.
 * One zero line and one limit line each, the limit value under its line; a tap on the name or the limit
 * explains the check. Min delta is faded and crossed out when the run did not use it, with a note on why it is used or not.
 */
@Composable
private fun DeltaRows(delta: DeltaCheck) {
    val color = AapsTheme.generalColors.bgDelta
    var info by remember { mutableStateOf<Boolean?>(null) }
    // The limit label opens only how the limit is made; the name opens the whole delta popup
    var limitInfo by remember { mutableStateOf<Boolean?>(null) }
    val limitName = stringResource(UiStrings.chip_details_limit_label)
    delta.maxDelta?.let { row ->
        val name = stringResource(UiStrings.chip_details_max_delta_label)
        DeltaRowView(
            row, name, stringResource(UiStrings.chip_details_limit_short, row.limit), color, onClick = { info = true }, onClickLabel = stringResource(UiStrings.chip_details_what_is, name),
            onLimitClick = if (row.popup?.bg != null) ({ limitInfo = true }) else null, onLimitClickLabel = stringResource(UiStrings.chip_details_what_is, limitName)
        )
    }
    // SMB on or off: min delta counts only with SMB off
    if (delta.smbLine.isNotEmpty()) EquationNote(delta.smbLine)
    delta.minDelta?.let { row ->
        val name = stringResource(UiStrings.chip_details_min_delta_label)
        // Not used in this run: faded, as a route part that was not taken
        AfterDecision(faded = !delta.minUsed) {
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                // Why min delta counts in this run, or why not
                if (delta.minNote.isNotEmpty()) EquationNote(delta.minNote)
                DeltaRowView(
                    row, name, stringResource(UiStrings.chip_details_delta_expected, row.limit), color,
                    onClick = { info = false }, onClickLabel = stringResource(UiStrings.chip_details_what_is, name), used = delta.minUsed,
                    onLimitClick = if (row.popup?.expected != null) ({ limitInfo = false }) else null,
                    onLimitClickLabel = stringResource(UiStrings.chip_details_what_is, stringResource(UiStrings.chip_details_expected_delta_label))
                )
            }
        }
    }
    info?.let { max ->
        InfoDialog(stringResource(if (max) UiStrings.chip_details_delta_info_title else UiStrings.chip_details_min_delta_info_title), onDismiss = { info = null }) {
            val row = if (max) delta.maxDelta else delta.minDelta
            if (row != null) {
                // First how the delta is picked and its limit made, as bars, then only the check
                row.popup?.let { DeltaPopupView(it, color) }
                EquationBox {
                    EquationRow(compact = true) {
                        PassMark(delta.passed)
                        if (max) {
                            // Δ max < limit: above it SMB is off
                            EquationTerm(row.value, stringResource(UiStrings.chip_details_max_delta_label), if (row.bad) MaterialTheme.colorScheme.error else color)
                            EquationOp(if (row.bad) Op.GREATER else Op.LESS)
                            EquationTerm(row.limit, stringResource(UiStrings.chip_details_limit_label), result = true, limit = true)
                        } else {
                            // Δ min < Δ expected: the basal (bad), else on to the rest of the run
                            EquationTerm(row.value, stringResource(UiStrings.chip_details_min_delta_label), color)
                            EquationOp(if (row.bad) Op.LESS else Op.GREATER_EQUAL)
                            EquationTerm(row.limit, stringResource(UiStrings.chip_details_expected_delta_label), result = true)
                        }
                    }
                }
            }
            EquationNote(stringResource(if (max) UiStrings.chip_details_delta_info else UiStrings.chip_details_min_delta_info))
        }
    }
    limitInfo?.let { max ->
        val popup = (if (max) delta.maxDelta else delta.minDelta)?.popup
        val close = { limitInfo = null }
        if (max) popup?.let { LimitShareDialog(it, close) }
        else popup?.expected?.let { e -> InfoDialog(stringResource(UiStrings.chip_details_expected_delta_label), onDismiss = close) { ExpectedDeltaRows(e) } }
    }
}

/** The limit of max delta: `20 % × BG = lim`. Nothing without BG. */
@Composable
private fun LimitShareDialog(p: DeltaPopup, onDismiss: () -> Unit) {
    val bg = p.bg ?: return
    val limitName = stringResource(UiStrings.chip_details_limit_label)
    InfoDialog(limitName, onDismiss = onDismiss) {
        EquationBox {
            EquationRow(compact = true) {
                EquationTerm(p.share, "")
                EquationOp(Op.TIMES)
                EquationTerm(bg, stringResource(CoreUiStrings.bg_label))
                EquationOp(if (p.shareApprox) Op.APPROX else Op.EQUALS)
                EquationTerm(p.limit, limitName, result = true, limit = true, used = true)
            }
        }
    }
}

/** The time range of a delta, e.g. "2.5–7.5 min". */
@Composable
private fun deltaRangeText(kind: DeltaKind): String = stringResource(
    when (kind) {
        DeltaKind.LAST      -> UiStrings.chip_details_last_delta_range
        DeltaKind.SHORT_AVG -> UiStrings.chip_details_short_avg_delta_range
        DeltaKind.LONG_AVG  -> UiStrings.chip_details_long_avg_delta_range
    }
)

/** The time range of a delta in minutes before now, oldest first, as the glucose status measures it. */
private fun deltaMinutes(kind: DeltaKind): Pair<Float, Float> = when (kind) {
    DeltaKind.LAST      -> 7.5f to 2.5f
    DeltaKind.SHORT_AVG -> 17.5f to 2.5f
    DeltaKind.LONG_AVG  -> DELTA_TIMELINE_MINUTES to 17.5f
}

/** The colour of a delta: one of three tints of the delta purple, so each bar matches its lane on the time line. */
@Composable
private fun deltaTint(kind: DeltaKind): Color {
    val base = AapsTheme.generalColors.bgDelta
    return when (kind) {
        DeltaKind.LAST      -> lerp(base, MaterialTheme.colorScheme.onSurface, DELTA_TINT_MIX)
        DeltaKind.SHORT_AVG -> base
        DeltaKind.LONG_AVG  -> lerp(base, MaterialTheme.colorScheme.surface, DELTA_TINT_MIX)
    }
}

/** A delta bar from [zero] to [to], striped back when below 0. */
private fun deltaSegment(zero: Float, to: Float, color: Color) =
    if (to >= zero) TrackSegment(zero, to, color) else TrackSegment(to, zero, color, style = SegmentStyle.NEGATIVE)

/**
 * When each delta is measured: a time line over the full width, from [DELTA_TIMELINE_MINUTES] min ago to now, with one
 * lane per delta in its tint and its name in the lane. A dashed line runs up through all lanes at each start and end
 * of a lane and at now, so it shows which lanes meet there. One row of labels under the axis; a label without room is left out.
 */
@Composable
internal fun DeltaTimeline(kinds: List<DeltaKind>) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val track = MaterialTheme.colorScheme.outlineVariant
    val inLane = MaterialTheme.colorScheme.surface
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall
    val tints = kinds.map { deltaTint(it) }
    val names = kinds.map { deltaLabel(it) }
    val ranges = kinds.map { deltaRangeText(it) }
    // The minutes where a lane starts or ends, then now: oldest first
    val tickMinutes = (kinds.flatMap { deltaMinutes(it).toList() } + 0f).distinct().sortedDescending()
    val tickTexts = tickMinutes.map { tickText(it) }
    val density = LocalDensity.current
    val laneText = measurer.measure(names.first(), style).size
    val lane = with(density) { laneText.height.toDp() } + TIMELINE_LANE_PAD * 2
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val width = with(density) { maxWidth.toPx() }
        val gapPx = with(density) { TIMELINE_LANE_PAD.toPx() }
        fun x(minutesAgo: Float): Float {
            val f = 1f - minutesAgo / DELTA_TIMELINE_MINUTES
            return (if (rtl) 1f - f else f) * width
        }
        // One row, the oldest first: a label that would touch one already placed is left out (its line stays)
        val tickLayouts = tickTexts.map { measurer.measure(it, style.copy(color = quiet)) }
        val placed = mutableMapOf<Int, ClosedFloatingPointRange<Float>>()
        tickMinutes.indices.forEach { i ->
            val w = tickLayouts[i].size.width.toFloat()
            val left = (x(tickMinutes[i]) - w / 2).coerceIn(0f, (width - w).coerceAtLeast(0f))
            if (placed.values.none { left < it.endInclusive + gapPx && it.start < left + w + gapPx }) placed[i] = left..(left + w)
        }
        val labelHeight = with(density) { (tickLayouts.maxOfOrNull { it.size.height } ?: 0).toDp() }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height((lane + TIMELINE_LANE_GAP) * kinds.size + TIMELINE_TICK + labelHeight)
                .semantics { contentDescription = kinds.indices.joinToString { "${names[it]} ${ranges[it]}" } }
        ) {
            val h = lane.toPx()
            val step = h + TIMELINE_LANE_GAP.toPx()
            val axisY = step * kinds.size
            val tick = TIMELINE_TICK.toPx()
            // Behind the lanes: from the top through every lane down to the labels
            tickMinutes.forEach { m -> drawLine(quiet, Offset(x(m), 0f), Offset(x(m), axisY + tick), 1.dp.toPx(), pathEffect = dashEffect()) }
            kinds.forEachIndexed { i, kind ->
                val (from, to) = deltaMinutes(kind)
                val left = minOf(x(from), x(to))
                val laneWidth = abs(x(to) - x(from))
                val top = i * step
                drawRoundRect(tints[i], Offset(left, top), Size(laneWidth, h), CornerRadius(h / 2))
                val fits = measurer.measure(names[i], style).size.width + 4 * gapPx <= laneWidth
                val layout = measurer.measure(names[i], style.copy(color = if (fits) inLane else tints[i], fontWeight = FontWeight.Bold))
                val w = layout.size.width.toFloat()
                // Beside the lane on its older side when the name does not fit in it
                val tx = if (fits) left + (laneWidth - w) / 2 else (if (rtl) left + laneWidth + gapPx else left - gapPx - w).coerceIn(0f, (width - w).coerceAtLeast(0f))
                drawText(layout, topLeft = Offset(tx, top + (h - layout.size.height) / 2))
            }
            drawLine(track, Offset(0f, axisY), Offset(size.width, axisY), 1.dp.toPx())
            placed.forEach { (i, at) -> drawText(tickLayouts[i], topLeft = Offset(at.start, axisY + tick)) }
        }
    }
}

/** The axis label of a tick of the delta time line, e.g. "−17.5 min" or "now". */
@Composable
private fun tickText(minutesAgo: Float): String = stringResource(
    when (minutesAgo) {
        DELTA_TIMELINE_MINUTES -> UiStrings.chip_details_tick_42_5
        17.5f                  -> UiStrings.chip_details_tick_17_5
        7.5f                   -> UiStrings.chip_details_tick_7_5
        2.5f                   -> UiStrings.chip_details_tick_2_5
        else                   -> UiStrings.chip_details_now_tick
    }
)

/**
 * How a delta is picked: when each delta is measured, then the deltas as bars on their own scale, each in the tint of
 * its lane, with a line at the one max() or min() takes. The others are grey and crossed out, their bars keep their tint.
 */
@Composable
internal fun DeltaPickBars(pick: DeltaPick) {
    val s = pick.scale
    val name = stringResource(
        when {
            pick.max     -> UiStrings.chip_details_max_delta_label
            pick.average -> UiStrings.chip_details_min_avg_delta_label
            else         -> UiStrings.chip_details_min_delta_label
        }
    )
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        DeltaTimeline(pick.terms.map { it.kind })
        HorizontalDivider()
        StackedBarRows(s.result, AapsTheme.generalColors.bgDelta, zeroFraction = s.zero, limitLabel = name, limitUsed = true, labelWeight = DELTA_LABEL_WEIGHT) {
            pick.terms.forEachIndexed { i, term ->
                val tint = deltaTint(term.kind)
                BarRow(
                    label = deltaLabel(term.kind),
                    value = term.value,
                    segments = listOf(deltaSegment(s.zero, s.terms[i], tint)),
                    emphasis = tint,
                    struck = i != pick.used,
                    labelWeight = DELTA_LABEL_WEIGHT
                )
            }
        }
    }
}

/**
 * How the delta of dev is picked, in the three steps of the algorithm, as bars on one scale: `min( Δ last , Δ short
 * avg )`, `min( Δ short avg , Δ long avg )`, then the long average alone. The run stops at the first step with a dev of
 * 0 or more (the last step always counts): the decision line goes there, the steps under it are grey.
 */
@Composable
internal fun DevDeltaBars(c: DevCases) {
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
        DEV_STEPS.indices.forEach { step ->
            DevStepBars(c, step)
            if (step == c.from) DecisionLine(
                title = stringResource(UiStrings.chip_details_dev_delta_used, stringResource(devDeltaName(step))),
                reason = stringResource(
                    when (step) {
                        0    -> UiStrings.chip_details_dev_first_used
                        1    -> UiStrings.chip_details_dev_from_avg_note
                        else -> UiStrings.chip_details_dev_from_long_note
                    }
                ),
                tone = DecisionTone.DELTA
            )
        }
    }
}

/** The deltas of each step of [DevDeltaBars]. */
private val DEV_STEPS = listOf(listOf(DeltaKind.LAST, DeltaKind.SHORT_AVG), listOf(DeltaKind.SHORT_AVG, DeltaKind.LONG_AVG), listOf(DeltaKind.LONG_AVG))

/**
 * One step of [DevDeltaBars] with a line at its value. The label is in a green box when the run used it, in a red box
 * when its dev was below 0; a step the run did not check is grey.
 */
@Composable
private fun DevStepBars(c: DevCases, step: Int) {
    val s = c.scale
    val checked = step <= c.from
    val used = step == c.from
    // The long average alone has no min(): its own value
    val long = c.terms.indexOfFirst { it.kind == DeltaKind.LONG_AVG }
    StackedBarRows(
        c.mins.getOrNull(step) ?: s.terms[long],
        if (checked) AapsTheme.generalColors.bgDelta else notUsedColor(),
        zeroFraction = s.zero,
        limitLabel = stringResource(InterfacesStrings.confirmation_line, stringResource(devDeltaName(step)), c.minValues.getOrNull(step) ?: c.terms[long].value),
        limitUsed = used, limitFailed = checked && !used, limitBold = checked,
        labelWeight = DELTA_LABEL_WEIGHT
    ) {
        DEV_STEPS[step].forEach { kind ->
            val i = c.terms.indexOfFirst { it.kind == kind }
            val tint = if (checked) deltaTint(kind) else notUsedColor()
            BarRow(
                label = deltaLabel(kind),
                value = c.terms[i].value,
                segments = listOf(deltaSegment(s.zero, s.terms[i], tint)),
                // Normal text when the run did not check this step
                emphasis = tint.takeIf { checked },
                struck = checked && c.minLosers.getOrNull(step) == kind,
                keepColor = true,
                labelWeight = DELTA_LABEL_WEIGHT
            )
        }
    }
}

/**
 * How the delta is picked (time line and bars), a divider, then the limit: max delta shows BG as a line with its 20 %
 * lane, which runs down as the limit line of the Δ max bar ("lim: x" under it opens `20 % × BG = lim`), with a "Full
 * range" toggle for these two rows; min delta shows how dev, naive + dev and Δ expected are made, and Δ min against Δ
 * expected.
 */
@Composable
internal fun DeltaPopupView(p: DeltaPopup, color: Color) {
    var full by remember { mutableStateOf(false) }
    var shareInfo by remember { mutableStateOf(false) }
    val s = p.full?.takeIf { full } ?: p.zoom
    val fill = if (p.bad) MaterialTheme.colorScheme.error else color
    val resultName = stringResource(if (p.pick.max) UiStrings.chip_details_max_delta_label else UiStrings.chip_details_min_delta_label)
    val limitName = stringResource(UiStrings.chip_details_limit_label)
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        // 1. When each delta is measured, then the deltas, a line at the one max() or min() takes
        DeltaPickBars(p.pick)
        HorizontalDivider()
        // 2. The limit, then the delta against it
        val bg = p.bg
        val bgAt = s.bg
        if (bg != null && bgAt != null) {
            if (p.full != null) Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                CompactToggle(stringResource(UiStrings.chip_details_full_range), selected = full, onClick = { full = !full })
            }
            StackedBarRows(
                s.limit, limitColor(p.bad), zeroFraction = s.zero, limitTop = BG_SHARE_LIMIT_TOP,
                limitLabel = stringResource(UiStrings.chip_details_limit_short, p.limit),
                onLimitClick = { shareInfo = true }, onLimitClickLabel = stringResource(UiStrings.chip_details_what_is, limitName)
            ) {
                BgShareRow(stringResource(CoreUiStrings.bg_label), bg, s.zero, s.limit, bgAt, color)
                BarRow(resultName, p.pick.result, listOf(deltaSegment(s.zero, s.result, fill)), emphasis = color, valueBold = true)
            }
        } else {
            p.eventual?.let { e -> EquationBox { DevRows(e, withNaive = true) } }
            p.expected?.let { e -> ExpectedDeltaRows(e) }
            StackedBarRows(s.limit, limitColor(p.bad), zeroFraction = s.zero, limitLabel = stringResource(UiStrings.chip_details_delta_expected, p.limit)) {
                BarRow(resultName, p.pick.result, listOf(deltaSegment(s.zero, s.result, fill)), emphasis = color, valueBold = true)
            }
        }
    }
    // The limit: 20 % of BG
    if (shareInfo) LimitShareDialog(p, onDismiss = { shareInfo = false })
}

/** One delta as a bar from the zero line, striped below 0, red when it switched something off. A tap on the limit label opens [onClick]. */
@Composable
private fun DeltaRowView(
    row: DeltaRow,
    name: String,
    limitLabel: String,
    color: Color,
    onClick: () -> Unit,
    onClickLabel: String,
    used: Boolean = true,
    onLimitClick: (() -> Unit)? = null,
    onLimitClickLabel: String? = null
) {
    val fill = if (row.bad) MaterialTheme.colorScheme.error else color
    // Without its own popup the limit label opens the delta popup too
    StackedBarRows(row.limitFraction, limitColor(row.bad), zeroFraction = row.zero, limitLabel = limitLabel, onLimitClick = onLimitClick ?: onClick, onLimitClickLabel = onLimitClickLabel ?: onClickLabel) {
        BarRow(
            label = name,
            value = row.value,
            segments = listOf(
                if (row.valueFraction >= row.zero) TrackSegment(row.zero, row.valueFraction, fill, broken = row.broken)
                else TrackSegment(row.valueFraction, row.zero, fill, style = SegmentStyle.NEGATIVE)
            ),
            // Not used in this run: crossed out, the bar keeps its colour
            emphasis = color,
            struck = !used,
            // The name and the limit label open the same popup
            onLabelClick = onClick,
            onLabelClickLabel = onClickLabel
        )
    }
}

/** The label width of the delta bars: room for "Δ short avg". */
private const val DELTA_LABEL_WEIGHT = 1.6f

/** The start of the delta time line, in minutes before now. */
private const val DELTA_TIMELINE_MINUTES = 42.5f

/** How far the last and the long average delta move from the delta purple, toward the text and the background colour. */
private const val DELTA_TINT_MIX = 0.3f

/** The room around the text in a lane of the time line, the gap under a lane, and the room between the axis and its labels. */
private val TIMELINE_LANE_PAD = 2.dp
private val TIMELINE_LANE_GAP = 3.dp
private val TIMELINE_TICK = 4.dp

/** Alpha of the shade below the low limit. */
private const val LOW_SHADE_ALPHA = 0.2f

/** The coloured centre of the eventual BG dot, as a share of the dot. */
private const val EVENTUAL_CENTER_SHARE = 0.5f

/** Room for two rows of names above the line, two rows of values under it and the lane. */
private val GUARD_BAR_HEIGHT = 112.dp

/** How far around a label a tap still counts. */
private val TAP_SLOP = 4.dp

/** The lane from min BG to eventual BG: its height, its gap to the labels and its strength. A red lane is stronger and a bit higher. */
private val LANE_HEIGHT = 6.dp
private val LANE_GAP = 6.dp

/** The extra drop of the two guard lanes below the labels. */
private val GUARD_LANE_DROP = 8.dp
private const val LANE_ALPHA = 0.45f
private val LANE_BAD_EXTRA = 2.dp
private const val LANE_BAD_ALPHA = 0.8f
