package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import app.aaps.core.data.model.TT
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.ttReasonColor
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.overview.graph.SeriesType
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.createSeriesLine
import app.aaps.ui.compose.overview.graphs.rememberSeriesColors
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.common.Fill

/** Alpha of the part of the scale below the lowest possible target. */
private const val FLOOR_ALPHA = 0.3f

/** Alpha of the profile target line in the 24 h chart. */
private const val PROFILE_ALPHA = 0.6f

/** Alpha of the band of the range min BG … max BG on the target scale. */
private const val RANGE_ALPHA = 0.35f

/** How far under the track the lowest-target label sits: under the profile target label. */
private val FLOOR_LABEL_OFFSET = 14.dp

/** What the target dialog shows. All values are display-ready. */
@Immutable
data class TargetDetailsUiState(
    /** The top lines, e.g. "Profile target: 5.6" and (bold) "Target in algorithm: 4.8", with unit. */
    val lines: List<DialogLine>,
    /**
     * How the algorithm changed the target. Null when it did not (no autosens target change, or a temp
     * target is set): then the sum is not shown.
     */
    val adjustment: TargetAdjustment? = null,
    /** The temp target running now, e.g. "Temp target active: Eating soon". Null when none runs. */
    val tempTarget: StateBoxState? = null,
    /** Why the running temp target was set: the colour of its box. */
    val tempTargetReason: TT.Reason? = null,
    /** Targets of the last 24 h. Null when there is no history. */
    val history: TargetHistory? = null
)

/** A target that autosens moved: `( profile − fixed ) ÷ ratio + fixed = target`. */
@Immutable
data class TargetAdjustment(
    /** The BG unit, "mmol/L" or "mg/dL". */
    val bgUnit: String,
    /** Position of the profile target on the scale, 0..1. */
    val profilePosition: Float,
    /** Position of the target in the algorithm, 0..1. */
    val algorithmPosition: Float,
    /** Position of the lowest possible target (80 mg/dL), 0..1. */
    val floorPosition: Float,
    /** BG labels under the scale, e.g. "3" … "8". */
    val ticks: List<ScaleTick>,
    /** Profile target in the BG unit, plain number, e.g. "5.6". */
    val profileTarget: String,
    /** Target in the algorithm in the BG unit, plain number, e.g. "4.8". */
    val algorithmTarget: String,
    /** Lowest possible target in the BG unit, plain number, e.g. "4.4". */
    val floorTarget: String,
    /** The fixed number of the sum in the BG unit: "60" in mg/dL, "3.3" in mmol/L. */
    val fixed: String,
    /** The autosens ratio the algorithm used, plain number, e.g. "1.49". */
    val ratio: String,
    /** The result of the sum before the lowest possible target, e.g. "78". The same as [algorithmTarget] when not [floored]. */
    val sumTarget: String = algorithmTarget,
    /** True when the sum gave less than the lowest possible target, so the target was raised to it: `max( 80 , 78 )`. */
    val floored: Boolean = false,
    /** True when rounding of the shown numbers makes them not give the sum exactly: "≈". */
    val approx: Boolean = false,
    /** The range min BG … max BG the run used after the same sum (no floor), 0..1 on the scale. Null when not stored. */
    val rangeStart: Float? = null,
    val rangeEnd: Float? = null,
    /** min BG and max BG of that range, plain numbers. */
    val minBg: String = "",
    val maxBg: String = ""
)

/** Targets of the last 24 h, oldest first. Fractions of the plot. */
@Immutable
data class TargetHistory(
    val profile: List<List<ChartPoint>>,
    val algorithm: List<List<ChartPoint>>,
    /** The times a temp target ran: one line each, in the colour of its reason. */
    val tempTargets: List<TempTargetPart> = emptyList(),
    /** Height of the lowest possible target, 0..1. Null when it is outside the range of the chart. */
    val floorY: Float?,
    /** Time labels, e.g. "−24h", "−12h", "now". */
    val xTicks: List<ScaleTick>,
    /** BG labels, e.g. "4", "5", "6". */
    val yTicks: List<ScaleTick>,
    /** The BG unit, "mmol/L" or "mg/dL". */
    val bgUnit: String = "",
    /** The last profile target, plain number, e.g. "5.6". */
    val profileTarget: String = "",
    /** The last target in the algorithm (a temp target when one runs), plain number, e.g. "4.8". */
    val currentTarget: String = "",
    /** Lowest possible target, plain number, e.g. "4.4". */
    val floorTarget: String = "",
    /** The reason of the temp target at the end of the chart (now), for the colour of the last value. Null when none. */
    val currentReason: TT.Reason? = null
)

/** The target of a temp target over the time it ran, and why it was set (for its colour). */
@Immutable
data class TempTargetPart(val points: List<ChartPoint>, val reason: TT.Reason)

/** Target dialog: how autosens moved the target (long press on the target chip). */
@Composable
fun TargetDetailsDialog(state: TargetDetailsUiState, onDismiss: () -> Unit) {
    val adjustment = state.adjustment
    val history = state.history
    val hasContent = adjustment != null || state.tempTarget != null || history != null
    ChipDetailsDialog(
        title = stringResource(CoreUiStrings.target_label),
        lines = state.lines,
        onDismiss = onDismiss,
        content = if (!hasContent) null else ({
            state.tempTarget?.let { StateBox(it, color = state.tempTargetReason.ttReasonColor(AapsTheme.generalColors)) }
            adjustment?.let { TargetAdjustmentContent(it) }
            history?.let {
                if (adjustment != null || state.tempTarget != null) HorizontalDivider()
                TargetHistoryChart(it)
            }
        })
    )
}

@Composable
private fun TargetAdjustmentContent(adjustment: TargetAdjustment) {
    val target = AapsTheme.elementColors.tempTarget
    val floor = limitColor()
    val track = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val floorLabel = stringResource(UiStrings.chip_details_autosens_floor, adjustment.floorTarget)
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(stringResource(CoreUiStrings.target_label), target, unit = adjustment.bgUnit)
        ScaleCanvas(
            ticks = adjustment.ticks,
            description = stringResource(UiStrings.a11y_target_scale, adjustment.profileTarget, adjustment.algorithmTarget, adjustment.floorTarget),
            roomBelow = true
        ) { rect, text ->
            drawRoundRect(track, rect.topLeft, rect.size, CornerRadius(rect.height / 2))
            // The range min BG … max BG of the run, as a band on the track
            val rangeStart = adjustment.rangeStart
            val rangeEnd = adjustment.rangeEnd
            if (rangeStart != null && rangeEnd != null) {
                val left = rect.xAt(rangeStart)
                drawRoundRect(target.copy(alpha = RANGE_ALPHA), Offset(left, rect.top), rect.size.copy(width = rect.xAt(rangeEnd) - left), CornerRadius(rect.height / 2))
            }
            val floorX = rect.xAt(adjustment.floorPosition)
            drawRoundRect(floor.copy(alpha = FLOOR_ALPHA), rect.topLeft, rect.size.copy(width = floorX - rect.left), CornerRadius(rect.height / 2))
            drawLine(floor, Offset(floorX, rect.top - rect.height), Offset(floorX, rect.bottom + rect.height), CHART_STROKE.toPx() / 2, pathEffect = dashEffect())
            val from = Offset(rect.xAt(adjustment.profilePosition), rect.center.y)
            val to = Offset(rect.xAt(adjustment.algorithmPosition), rect.center.y)
            val r = CHART_DOT_RADIUS.toPx()
            drawLine(target, from, to, CHART_STROKE.toPx())
            drawCircle(surface, r, from)
            drawCircle(target, r, from, style = Stroke(CHART_STROKE.toPx()))
            drawCircle(target, r, to)
            // The target in the algorithm above the track, the profile target below it: they never overlap.
            // The same number twice is shown once.
            text.draw(this, adjustment.algorithmTarget, to)
            if (adjustment.profileTarget != adjustment.algorithmTarget) text.draw(this, adjustment.profileTarget, from, below = true, color = target)
            // The lowest possible target under its line, one row lower than the profile target so they do not meet
            text.draw(this, floorLabel, Offset(floorX, rect.bottom + FLOOR_LABEL_OFFSET.toPx()), below = true, color = floor, fontWeight = FontWeight.Normal)
        }
        if (adjustment.rangeStart != null) LegendRow {
            LegendItem(stringResource(UiStrings.chip_details_range_in_algorithm, adjustment.minBg, adjustment.maxBg), target.copy(alpha = RANGE_ALPHA), SwatchStyle.BOX)
        }
    }
    EquationBox {
        EquationRow {
            EquationOp(Op.OPEN)
            EquationTerm(adjustment.profileTarget, stringResource(CoreUiStrings.profile), target)
            EquationOp(Op.MINUS)
            EquationTerm(adjustment.fixed, stringResource(UiStrings.chip_details_fixed))
            EquationOp(Op.CLOSE)
            EquationOp(Op.DIVIDE)
            EquationTerm(adjustment.ratio, stringResource(UiStrings.chip_details_algorithm), AapsTheme.elementColors.autosens)
            EquationOp(Op.PLUS)
            EquationTerm(adjustment.fixed, stringResource(UiStrings.chip_details_fixed))
            EquationOp(if (adjustment.approx) Op.APPROX else Op.EQUALS)
            if (adjustment.floored) EquationTerm(adjustment.sumTarget, stringResource(UiStrings.chip_details_sum))
            else EquationTerm(adjustment.algorithmTarget, stringResource(CoreUiStrings.target_label), target, result = true)
        }
        // The lowest possible target is a limit: the sum is struck, the floor is used
        if (adjustment.floored) EquationRow {
            EquationOp(Op.MAX_OPEN)
            EquationTerm(adjustment.floorTarget, stringResource(UiStrings.chip_details_autosens_floor_label), limitColor(cut = true), limit = true)
            EquationOp(Op.COMMA)
            EquationTerm(adjustment.sumTarget, stringResource(UiStrings.chip_details_sum), struck = true)
            EquationOp(Op.CLOSE)
            EquationOp(Op.EQUALS)
            EquationTerm(adjustment.algorithmTarget, stringResource(CoreUiStrings.target_label), target, result = true)
        }
    }

}

/** Profile target, target in the algorithm and the temp targets of the last 24 h. */
@Composable
private fun TargetHistoryChart(history: TargetHistory) {
    val target = AapsTheme.elementColors.tempTarget
    val floor = limitColor()
    val floorLabel = stringResource(UiStrings.chip_details_autosens_floor, history.floorTarget)
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(stringResource(UiStrings.chip_details_last_24h), target, unit = history.bgUnit)
        // The algorithm target dashed, as the overview's algorithm target series; the target before it thin and solid
        val colors = rememberSeriesColors()
        val algorithmColor = colors.colorFor(SeriesType.ALGO_TARGET)
        val beforeColor = target.copy(alpha = PROFILE_ALPHA)
        val beforeLine = remember(beforeColor) { LineCartesianLayer.Line(fill = LineCartesianLayer.LineFill.single(Fill(beforeColor)), stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 1.dp)) }
        val generalColors = AapsTheme.generalColors
        // The value of now, only while a temp target runs (then the algorithm did not work the target out): in its colour
        val lastPoint = if (history.currentReason != null) history.tempTargets.lastOrNull()?.points?.lastOrNull() else null
        val lastColor = history.currentReason?.ttReasonColor(generalColors)
        val tempTargetLines = history.tempTargets.map { part ->
            val color = part.reason.ttReasonColor(generalColors)
            ChartSeries(part.points, LineCartesianLayer.Line(fill = LineCartesianLayer.LineFill.single(Fill(color)), stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp)))
        }
        DetailsChart(
            series = history.profile.map { ChartSeries(it, beforeLine) } +
                history.algorithm.map { ChartSeries(it, createSeriesLine(SeriesType.ALGO_TARGET, colors)) } + tempTargetLines,
            xTicks = history.xTicks,
            yTicks = history.yTicks,
            description = stringResource(UiStrings.a11y_target_history, history.profileTarget, history.currentTarget, history.floorTarget),
            hLines = listOfNotNull(history.floorY?.let { ChartHLine(it, floor) }),
            marks = listOfNotNull(lastPoint?.let { point -> lastColor?.let { ChartMark(point, it, text = history.currentTarget, below = true) } })
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            LegendItem(stringResource(UiStrings.chip_details_target_before_autosens), beforeColor, SwatchStyle.LINE)
            LegendItem(stringResource(UiStrings.chip_details_algorithm_target), algorithmColor, SwatchStyle.DASHED_LINE)
            history.tempTargets.lastOrNull()?.let { LegendItem(stringResource(CoreUiStrings.temporary_target), it.reason.ttReasonColor(generalColors), SwatchStyle.LINE) }
            if (history.floorY != null) LegendItem(floorLabel, floor, SwatchStyle.DASHED_LINE)
        }
    }
}
