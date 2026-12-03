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
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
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

/** How far under the track the lowest-target label sits: under the profile target label. */
private val FLOOR_LABEL_OFFSET = 14.dp

/** What the target dialog shows. All values are display-ready. */
@Immutable
data class TargetDetailsUiState(
    /** The top lines, e.g. "Profile target: 5.6" and (bold) "Target in algorithm: 4.8", with unit. */
    val lines: List<DialogLine>,
    /**
     * How the algorithm changed the target. Null when it did not (no autosens target change, or a temp
     * target is set): then only [lines] are shown.
     */
    val adjustment: TargetAdjustment? = null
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
    /** Profile target and target in the algorithm over the last 24 h. Null when there is no history. */
    val history: TargetHistory? = null,
    /** True when rounding or the lowest possible target makes the shown numbers not give the target exactly: "≈". */
    val approx: Boolean = false
)

/** Targets of the last 24 h, oldest first. Fractions of the plot. */
@Immutable
data class TargetHistory(
    val profile: List<List<ChartPoint>>,
    val algorithm: List<List<ChartPoint>>,
    /** Height of the lowest possible target, 0..1. Null when it is outside the range of the chart. */
    val floorY: Float?,
    /** Time labels, e.g. "−24h", "−12h", "now". */
    val xTicks: List<ScaleTick>,
    /** BG labels, e.g. "4", "5", "6". */
    val yTicks: List<ScaleTick>
)

/** Target dialog: how autosens moved the target (long press on the target chip). */
@Composable
fun TargetDetailsDialog(state: TargetDetailsUiState, onDismiss: () -> Unit) {
    val adjustment = state.adjustment
    ChipDetailsDialog(
        title = stringResource(CoreUiStrings.target_label),
        lines = state.lines,
        onDismiss = onDismiss,
        content = if (adjustment == null) null else ({ TargetAdjustmentContent(adjustment) })
    )
}

@Composable
private fun TargetAdjustmentContent(adjustment: TargetAdjustment) {
    val target = AapsTheme.elementColors.tempTarget
    val floor = MaterialTheme.colorScheme.error
    val track = MaterialTheme.colorScheme.outlineVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val floorLabel = stringResource(UiStrings.chip_details_min, adjustment.floorTarget)
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(stringResource(CoreUiStrings.target_label), target, unit = adjustment.bgUnit)
        ScaleCanvas(
            ticks = adjustment.ticks,
            description = stringResource(UiStrings.a11y_target_scale, adjustment.profileTarget, adjustment.algorithmTarget, adjustment.floorTarget),
            roomBelow = true
        ) { rect, text ->
            drawRoundRect(track, rect.topLeft, rect.size, CornerRadius(rect.height / 2))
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
            EquationTerm(adjustment.algorithmTarget, stringResource(CoreUiStrings.target_label), target, result = true)
        }
    }
    adjustment.history?.let { history ->
        HorizontalDivider()
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            SectionHeader(stringResource(UiStrings.chip_details_last_24h), target, unit = adjustment.bgUnit)
            // The algorithm target dashed, as the overview's algorithm target series; the target before it thin and solid
            val colors = rememberSeriesColors()
            val algorithmColor = colors.colorFor(SeriesType.ALGO_TARGET)
            val beforeColor = target.copy(alpha = PROFILE_ALPHA)
            val beforeLine = remember(beforeColor) { LineCartesianLayer.Line(fill = LineCartesianLayer.LineFill.single(Fill(beforeColor)), stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 1.dp)) }
            DetailsChart(
                series = history.profile.map { ChartSeries(it, beforeLine) } +
                    history.algorithm.map { ChartSeries(it, createSeriesLine(SeriesType.ALGO_TARGET, colors)) },
                xTicks = history.xTicks,
                yTicks = history.yTicks,
                description = stringResource(UiStrings.a11y_target_history, adjustment.profileTarget, adjustment.algorithmTarget, adjustment.floorTarget),
                hLines = listOfNotNull(history.floorY?.let { ChartHLine(it, floor) }),
                marks = listOfNotNull(history.algorithm.lastOrNull()?.lastOrNull()?.let { ChartMark(it, algorithmColor, text = adjustment.algorithmTarget, below = true) })
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                LegendItem(stringResource(UiStrings.chip_details_profile_target), beforeColor, SwatchStyle.LINE)
                LegendItem(stringResource(UiStrings.chip_details_algorithm_target), algorithmColor, SwatchStyle.DASHED_LINE)
                if (history.floorY != null) LegendItem(floorLabel, floor, SwatchStyle.DASHED_LINE)
            }
        }
    }
}
