package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.COB_FAILOVER_DOT_ALPHA
import app.aaps.ui.compose.overview.graphs.createColumnLine
import app.aaps.ui.compose.overview.graphs.rememberCobFailoverDotsLine
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.common.Fill

/** Absorbed carbs are drawn as a lighter shade of the COB colour. */
private const val ABSORBED_ALPHA = 0.45f

/** Alpha of the deviation bars. */
private const val DEVIATION_ALPHA = 0.55f

/** What the COB dialog shows. All values are display-ready. */
@Immutable
data class CobDetailsUiState(
    /** The top lines: "Carbs: 60 g", (bold) "COB: 26 g", "Absorption now: 12 g/h". */
    val lines: List<DialogLine>,
    /** COB with unit, e.g. "26 g". */
    val cob: String,
    /** One bar per active meal, oldest first. */
    val meals: List<CobMeal>,
    /** The BG unit of the deviations, "mmol/L" or "mg/dL". */
    val bgUnit: String,
    /** Deviations and absorption since the first active meal, on one time axis. */
    val chart: CobChart,
    /** Deviation of the last 5 min, in the BG unit, e.g. "0.56". */
    val deviation: String,
    /** The lowest deviation that is used (min carb impact), in the BG unit, e.g. "0.44". */
    val minDeviation: String,
    /** The IC in g/U, e.g. "10". */
    val ic: String,
    /** The ISF for carbs (average ISF of the last 24 h), in the BG unit, e.g. "5.1". */
    val isf: String,
    /** Carbs absorbed in the last 5 min in g, e.g. "1.1". */
    val per5min: String,
    /** The absorption now in g/h, plain number, e.g. "13". */
    val rate: String,
    /** True when rounding makes the shown numbers not give [per5min] exactly: "≈". */
    val approx: Boolean = false,
    /** The ISF is the average ISF; false: there is no average (dynamic ISF off), it is the profile ISF. */
    val isfIsAverage: Boolean = true,
    /** The newest 5 min absorbed nothing yet (carbs just entered): no sum, only a note. */
    val notYet: Boolean = false,
    /** The min carb impact changes over time (AAPS, weighted average): the label says it is the newest value. */
    val minVaries: Boolean = false
)

/** One meal bar: absorbed from 0 to [absorbed], remaining COB from [absorbed] to [absorbed] + [remaining]. */
@Immutable
data class CobMeal(
    /** Absorbed part, 0..1 of the bar (bars share one scale, the largest meal is the full bar). */
    val absorbed: Float,
    /** Remaining part, 0..1 of the bar. */
    val remaining: Float,
    /** COB / carbs of this meal, with unit, e.g. "6 / 40 g". */
    val text: String
)

/**
 * Two charts that share the time axis: the 5-min deviations (top) and the absorption rate (below).
 * All positions are fractions of a plot.
 */
@Immutable
data class CobChart(
    /** One point per 5 min, oldest first, the last point is now. */
    val points: List<CobPoint>,
    /** Height of deviation 0 in the deviation chart, 0..1. */
    val zeroY: Float,
    /** Height of the min carb impact in the deviation chart, 0..1. */
    val minImpactY: Float,
    /** Where each active meal starts, 0..1, oldest first. Drawn as numbered markers. */
    val mealX: List<Float>,
    /** Time labels, under the rate chart, e.g. "−2h", "−1h", "now". */
    val xTicks: List<ScaleTick>,
    /** Deviation labels in the BG unit per 5 min, e.g. "0", "1". */
    val deviationTicks: List<ScaleTick>,
    /**
     * Rate labels in g/h. The rate axis does not start at 0: it is zoomed to the data range with a small
     * margin and nice ticks, and the lowest tick is labelled, e.g. "8", "20", "32".
     */
    val rateTicks: List<ScaleTick>
)

/** One 5-min point of the COB chart. */
@Immutable
data class CobPoint(
    /** Time, 0..1. */
    val x: Float,
    /** Height of the deviation in the deviation chart, 0..1. */
    val deviationY: Float,
    /** True when the deviation was below the min carb impact and the minimum was used. */
    val minUsed: Boolean,
    /** Height of the deviation used for absorption, max(deviation, min impact), in the deviation chart, 0..1. */
    val usedDeviationY: Float,
    /** Height of the absorption rate (g/h) in the zoomed rate chart (see [CobChart.rateTicks]), 0..1. */
    val rateY: Float,
    /** Height of the min carb impact of this point in the deviation chart, 0..1. */
    val minImpactY: Float = 0f
)

/** COB dialog: the active meals, the deviations and absorption since the first one, and how the rate is made. */
@Composable
fun CobDetailsDialog(state: CobDetailsUiState, onDismiss: () -> Unit) {
    val cob = AapsTheme.elementColors.cob
    val absorbed = cob.copy(alpha = ABSORBED_ALPHA)
    val failover = AapsTheme.generalColors.cobPrediction.copy(alpha = COB_FAILOVER_DOT_ALPHA)
    val deviationColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = DEVIATION_ALPHA)
    val gramsPerHour = stringResource(UiStrings.chip_details_grams_per_hour)
    val badgeColor = MaterialTheme.colorScheme.outlineVariant
    val chart = state.chart
    val minLabel = if (state.minVaries) stringResource(UiStrings.chip_details_min_latest, state.minDeviation) else stringResource(UiStrings.chip_details_min, state.minDeviation)
    val usedColor = AapsTheme.elementColors.cob
    // Off by default: the line of the deviation that was really used, drawn over the bars.
    var showUsedLine by rememberSaveable { mutableStateOf(false) }

    // The overview styles: deviations as columns standing on 0, the failover dots of the COB graph
    val columnLine = remember(deviationColor) { createColumnLine(deviationColor) }
    val failoverDots = rememberCobFailoverDotsLine()
    val minLine = remember(cob) {
        LineCartesianLayer.Line(
            fill = LineCartesianLayer.LineFill.single(Fill(cob)),
            stroke = LineCartesianLayer.LineStroke.Dashed(thickness = 1.dp, cap = StrokeCap.Round, dashLength = 4.dp, gapLength = 3.dp)
        )
    }
    val solidCobLine = remember(cob) { LineCartesianLayer.Line(fill = LineCartesianLayer.LineFill.single(Fill(cob))) }
    /** The meal starts: a dashed line, numbered in the first chart. */
    fun mealLines(numbered: Boolean) = chart.mealX.mapIndexed { i, x -> ChartVLine(x, badgeColor, if (numbered) (i + 1).toString() else "") }

    // Without an active meal there is nothing to draw: only the lines.
    ChipDetailsDialog(title = stringResource(CoreUiStrings.cob), lines = state.lines, onDismiss = onDismiss, content = if (state.meals.isEmpty()) null else ({
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            SectionHeader(stringResource(InterfacesStrings.carbs), cob, value = state.cob)
            state.meals.forEachIndexed { i, meal ->
                BarRow(
                    label = (i + 1).toString(),
                    value = meal.text,
                    segments = listOf(
                        TrackSegment(0f, meal.absorbed, absorbed),
                        TrackSegment(meal.absorbed, meal.absorbed + meal.remaining, cob)
                    ),
                    numbered = true
                )
            }
            LegendRow(note = stringResource(UiStrings.chip_details_oldest_first)) {
                LegendItem(stringResource(UiStrings.chip_details_absorbed), absorbed)
                LegendItem(stringResource(CoreUiStrings.cob), cob)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            SectionHeader(
                stringResource(UiStrings.chip_details_deviations),
                MaterialTheme.colorScheme.onSurfaceVariant,
                unit = stringResource(UiStrings.chip_details_per_5_min, state.bgUnit)
            )
            // No time labels here: the rate chart below has them, on the same axis.
            DetailsChart(
                series = buildList {
                    add(ChartSeries(chart.points.map { ChartPoint(it.x, it.deviationY) }, columnLine))
                    // The min carb impact of each point: it can change over time (AAPS, weighted average)
                    add(ChartSeries(chart.points.map { ChartPoint(it.x, it.minImpactY) }, minLine))
                    add(ChartSeries(chart.points.filter { it.minUsed }.map { ChartPoint(it.x, it.minImpactY) }, failoverDots))
                    if (showUsedLine) add(ChartSeries(chart.points.map { ChartPoint(it.x, it.usedDeviationY) }, solidCobLine))
                },
                xTicks = emptyList(),
                yTicks = chart.deviationTicks,
                description = stringResource(UiStrings.a11y_cob_deviations, state.minDeviation),
                zeroY = chart.zeroY,
                vLines = mealLines(numbered = true),
                marks = listOf(ChartMark(ChartPoint(0.9f, chart.minImpactY), cob, text = minLabel, size = 0.dp))
            )
            FilterChip(
                selected = showUsedLine,
                onClick = { showUsedLine = !showUsedLine },
                label = { Text(stringResource(UiStrings.chip_details_dev_line)) }
            )
            SectionHeader(stringResource(UiStrings.chip_details_absorption), cob, unit = gramsPerHour)
            // A line only: the rate axis is zoomed to the data and does not start at 0, so no area
            DetailsChart(
                series = listOf(ChartSeries(chart.points.map { ChartPoint(it.x, it.rateY) }, solidCobLine)),
                xTicks = chart.xTicks,
                yTicks = chart.rateTicks,
                description = stringResource(UiStrings.a11y_cob_curve, state.rate),
                vLines = mealLines(numbered = false),
                marks = listOfNotNull(chart.points.lastOrNull()?.let { ChartMark(ChartPoint(it.x, it.rateY), cob, text = state.rate) })
            )
            LegendRow {
                LegendItem(stringResource(UiStrings.chip_details_deviation), deviationColor)
                LegendItem(stringResource(UiStrings.chip_details_min_used), failover, SwatchStyle.DOT)
                if (showUsedLine) LegendItem(stringResource(UiStrings.chip_details_dev_line_legend), usedColor, SwatchStyle.LINE)
            }
        }
        if (state.notYet) EquationBox { EquationNote(stringResource(UiStrings.chip_details_not_absorbing_yet)) }
        else EquationBox {
            EquationRow {
                EquationOp(Op.MAX_OPEN)
                EquationTerm(state.deviation, stringResource(UiStrings.chip_details_deviation))
                EquationOp(Op.COMMA)
                EquationTerm(state.minDeviation, stringResource(UiStrings.chip_details_min_used), cob)
                EquationOp(Op.CLOSE)
                EquationOp(Op.TIMES)
                EquationTerm(state.ic, stringResource(CoreUiStrings.ic_short), AapsTheme.elementColors.carbs)
                EquationOp(Op.DIVIDE)
                EquationTerm(state.isf, stringResource(if (state.isfIsAverage) UiStrings.chip_details_avg_isf else UiStrings.chip_details_profile_isf_short), isfTextColor())
                EquationOp(if (state.approx) Op.APPROX else Op.EQUALS)
                EquationTerm(state.per5min, stringResource(UiStrings.chip_details_grams_per_5_min), cob, result = true)
            }
            EquationRow {
                EquationTerm(state.per5min, stringResource(UiStrings.chip_details_grams_per_5_min), cob)
                EquationOp(Op.TIMES_12)
                EquationOp(Op.EQUALS)
                EquationTerm(state.rate, gramsPerHour, cob, result = true)
            }
        }
    }))
}
