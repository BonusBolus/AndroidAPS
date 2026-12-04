package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.overview.graph.SeriesType
import app.aaps.ui.compose.overview.graphs.createSeriesLine
import app.aaps.ui.compose.overview.graphs.rememberSeriesColors
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Slider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.remember
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.overview.graph.DeviationType
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.COB_FAILOVER_DOT_ALPHA
import app.aaps.ui.compose.overview.graphs.createColumnLine
import app.aaps.ui.compose.overview.graphs.deviationColor
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.common.Fill

/** Absorbed carbs are drawn as a lighter shade of the COB colour. */
private const val ABSORBED_ALPHA = 0.45f

/** Alpha of the min carb impact line in the absorption chart: very faint. */
private const val MIN_LINE_ALPHA = 0.5f

/** Key of the min carb impact popup of the top line. */
internal const val MCI_INFO = "mci"

/** Height of the absorption chart: the default, and what the slider allows, in dp. */
private const val ABS_CHART_DEFAULT = 200f
private const val ABS_CHART_MIN = 120f
private const val ABS_CHART_MAX = 360f

/** Where the BGI toggle sits in the chart: right of the left scale, above the time labels. */
private val BGI_TOGGLE_START = 30.dp
private val BGI_TOGGLE_BOTTOM = 26.dp

/** Alpha of the BGI toggle when it is on. */
private const val BGI_ON_ALPHA = 0.3f

/** `MCI × 12 × IC ÷ ISF = g/h`: the lowest absorption the COB calculation uses. Plain numbers. */
@Immutable
data class CobMci(val mci: String, val ic: String, val isf: String, val gramsPerHour: String)

/** Radius of a dot where the min carb impact was used. */
private val FAILOVER_DOT_RADIUS = 3.dp

/** What the COB dialog shows. All values are display-ready. */
@Immutable
data class CobDetailsUiState(
    /** The top lines: "Carbs: 60 g", (bold) "COB: 26 g", "Absorption now: 12 g/h", "Min carb impact: …". */
    val lines: List<DialogLine>,
    /** COB with unit, e.g. "26 g". */
    val cob: String,
    /** One bar per carb entry with active carbs, oldest first. */
    val meals: List<CobMeal>,
    /** The BG unit of the deviations, "mmol/L" or "mg/dL". */
    val bgUnit: String,
    /** Deviations and absorption since the first active meal. */
    val chart: CobChart,
    /** The absorption per hour, oldest first. Empty when there is none. */
    val hours: List<CobHour> = emptyList(),
    /** Share of the 5-min points since the first meal where the minimum was used (slow absorption), e.g. "35%". */
    val slowShare: BarValue? = null,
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
    /** The min carb impact popup of the top line. Null when not known. */
    val mci: CobMci? = null
)

/**
 * One meal bar: absorbed from 0 to [absorbed], remaining COB after it, then the carbs of an extended
 * entry that are still to come ([future]). All 0..1 of the bar; the bars share one scale.
 */
@Immutable
data class CobMeal(
    val absorbed: Float,
    val remaining: Float,
    val future: Float = 0f,
    /** COB / carbs of this meal, with the part still to come in brackets as on the COB chip, e.g. "6 / 40 g", "6 / 40(10) g". */
    val text: String
)

/** The absorption of one hour: the average in g/h and, as a mark, what the min carb impact alone gives. */
@Immutable
data class CobHour(
    /** Start of the hour, e.g. "13:05". */
    val label: String,
    /** "12 g/h" and its fraction of the largest hour. */
    val bar: BarValue,
    /** The minimum on the same scale, 0..1. Null when it is 0. */
    val minFraction: Float?
)

/** The deviation chart of the COB dialog. All positions are fractions of the plot. */
@Immutable
data class CobChart(
    /** One point per 5 min, oldest first, the last point is now. */
    val points: List<CobPoint>,
    /** Height of deviation 0, 0..1. */
    val zeroY: Float,
    /** Where each meal starts, 0..1, oldest first. Drawn as lines with a number badge at the top. */
    val mealX: List<Float>,
    /** Time labels, e.g. "−2h", "−1h", "now". */
    val xTicks: List<ScaleTick>,
    /** Deviation labels in the BG unit per 5 min, e.g. "0", "1". On the right. */
    val deviationTicks: List<ScaleTick>,
    /** Carb absorption labels in g/h, e.g. "0", "10", "20". On the left. */
    val absorptionTicks: List<ScaleTick> = emptyList(),
    /** Height of the lowest absorption the calculation uses (min carb impact), on the left scale. Null when not known. */
    val minAbsorptionY: Float? = null,
    /** COB over the same time, 0..1 of its own small chart, and its labels in g. */
    val cob: List<ChartPoint> = emptyList(),
    val cobTicks: List<ScaleTick> = emptyList()
)

/** One 5-min point of the COB chart. */
@Immutable
data class CobPoint(
    /** Time, 0..1. */
    val x: Float,
    /** Height of the deviation, 0..1. */
    val deviationY: Float,
    /** The colour class of the deviation, as on the overview deviation graph. */
    val type: DeviationType = DeviationType.CSF,
    /** True when the deviation was below the min carb impact and the minimum was used. */
    val minUsed: Boolean,
    /** Height of the carb absorption in g/h on the left scale, 0..1. */
    val absorptionY: Float,
    /** Height of the BGI (the BG change the insulin explains) on the deviation scale, 0..1. */
    val bgiY: Float = 0f
)

/** COB dialog: the active meals, the deviations and absorption since the first one, and how the rate is made. */
@Composable
fun CobDetailsDialog(state: CobDetailsUiState, onDismiss: () -> Unit) {
    val cob = AapsTheme.elementColors.cob
    val absorbed = cob.copy(alpha = ABSORBED_ALPHA)
    val failover = AapsTheme.generalColors.cobPrediction.copy(alpha = COB_FAILOVER_DOT_ALPHA)
    val gramsPerHour = stringResource(UiStrings.chip_details_grams_per_hour)
    val badgeColor = MaterialTheme.colorScheme.outlineVariant
    val chart = state.chart
    // Off by default: the BGI line, on the deviation scale
    var showBgi by rememberSaveable { mutableStateOf(false) }
    var showAbsDev by remember { mutableStateOf(false) }
    // The height of the absorption chart, only while the dialog is open
    var absHeight by rememberSaveable { mutableFloatStateOf(ABS_CHART_DEFAULT) }
    val mciLabel = stringResource(UiStrings.chip_details_mci)
    val chartHeightLabel = stringResource(UiStrings.chip_details_chart_height)

    // The overview styles: deviations as columns standing on 0 in their type colour, the failover dots of the COB graph
    val types = remember(chart) { chart.points.map { it.type }.distinct() }
    val absorptionLine = remember(cob) { LineCartesianLayer.Line(fill = LineCartesianLayer.LineFill.single(Fill(cob)), stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp)) }
    val seriesColors = rememberSeriesColors()
    val bgiLine = remember(seriesColors) { createSeriesLine(SeriesType.BGI, seriesColors) }

    // Without an active meal there is nothing to draw: only the lines.
    ChipDetailsDialog(
        title = stringResource(CoreUiStrings.cob),
        lines = state.lines,
        onDismiss = onDismiss,
        lineInfo = { key -> if (key == MCI_INFO) state.mci?.let { MciEquation(it, failover) } },
        content = if (state.meals.isEmpty()) null else ({
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            SectionHeader(stringResource(InterfacesStrings.carbs), cob, value = state.cob)
            state.meals.forEachIndexed { i, meal ->
                BarRow(
                    label = (i + 1).toString(),
                    value = meal.text,
                    segments = listOf(
                        TrackSegment(0f, meal.absorbed, absorbed),
                        TrackSegment(meal.absorbed, meal.absorbed + meal.remaining, cob),
                        // Extended carbs still to come: striped, they move into COB as time goes on
                        TrackSegment(meal.absorbed + meal.remaining, meal.absorbed + meal.remaining + meal.future, cob, style = SegmentStyle.STRIPED)
                    ),
                    numbered = true
                )
            }
            LegendRow(note = stringResource(UiStrings.chip_details_oldest_first)) {
                LegendItem(stringResource(UiStrings.chip_details_absorbed), absorbed)
                LegendItem(stringResource(CoreUiStrings.cob), cob)
                if (state.meals.any { it.future > 0f }) LegendItem(stringResource(UiStrings.chip_details_to_come), cob, SwatchStyle.STRIPED)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            SectionHeader(
                stringResource(UiStrings.chip_details_abs_dev),
                MaterialTheme.colorScheme.onSurfaceVariant,
                unit = stringResource(UiStrings.chip_details_axes_units, gramsPerHour, stringResource(UiStrings.chip_details_per_5_min, state.bgUnit)),
                onClick = { showAbsDev = true }
            )
            Box {
            DetailsChart(
                // Left scale: the carb absorption, with the dots where the minimum was used
                series = listOf(ChartSeries(chart.points.map { ChartPoint(it.x, it.absorptionY) }, absorptionLine)),
                // Right scale: the deviations, and the BGI when switched on
                endSeries = buildList {
                    types.forEach { type ->
                        add(ChartSeries(chart.points.map { ChartPoint(it.x, if (it.type == type) it.deviationY else chart.zeroY) }, createColumnLine(deviationColor(type))))
                    }
                    if (showBgi) add(ChartSeries(chart.points.map { ChartPoint(it.x, it.bgiY) }, bgiLine))
                },
                xTicks = chart.xTicks,
                yTicks = chart.absorptionTicks,
                endTicks = chart.deviationTicks,
                startLabelColor = cob,
                description = stringResource(UiStrings.a11y_cob_deviations, state.minDeviation),
                zeroY = chart.zeroY,
                vLines = chart.mealX.mapIndexed { i, x -> ChartVLine(x, badgeColor, (i + 1).toString()) },
                // The lowest absorption, very faint
                hLines = listOfNotNull(chart.minAbsorptionY?.let { ChartHLine(it, failover.copy(alpha = MIN_LINE_ALPHA)) }),
                // The dots where the minimum was used, on top of the deviation columns
                marks = chart.points.filter { it.minUsed }.map { ChartMark(ChartPoint(it.x, it.absorptionY), failover, size = FAILOVER_DOT_RADIUS) },
                height = absHeight.dp,
                // The absorption line runs over the deviation columns, as the BGI line
                endUnder = true
            )
                // A small BGI switch in the bottom left of the chart
                val bgiColor = seriesColors.colorFor(SeriesType.BGI)
                Text(
                    text = stringResource(UiStrings.chip_details_bgi),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (showBgi) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = BGI_TOGGLE_START, bottom = BGI_TOGGLE_BOTTOM)
                        .clip(MaterialTheme.shapes.small)
                        .background(if (showBgi) bgiColor.copy(alpha = BGI_ON_ALPHA) else MaterialTheme.colorScheme.surfaceContainerHigh)
                        .toggleable(value = showBgi, role = Role.Switch, onValueChange = { showBgi = it })
                        .padding(horizontal = AapsSpacing.medium, vertical = AapsSpacing.small)
                )
            }
            Slider(
                value = absHeight,
                onValueChange = { absHeight = it },
                valueRange = ABS_CHART_MIN..ABS_CHART_MAX,
                modifier = Modifier.semantics { contentDescription = chartHeightLabel }
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                LegendItem(stringResource(UiStrings.chip_details_abs_short), cob, SwatchStyle.LINE, onClick = { showAbsDev = true })
                LegendItem(stringResource(UiStrings.chip_details_dev_short), MaterialTheme.colorScheme.onSurfaceVariant, onClick = { showAbsDev = true })
                LegendItem(stringResource(UiStrings.chip_details_min_used_dots), failover, SwatchStyle.DOT)
                if (showBgi) LegendItem(stringResource(UiStrings.chip_details_bgi_legend), seriesColors.colorFor(SeriesType.BGI), SwatchStyle.LINE)
            }
            state.slowShare?.let { BarRow(stringResource(UiStrings.chip_details_slow_absorption), it, failover) }
        }
        // COB over the same time, under the deviations
        if (chart.cob.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                SectionHeader(stringResource(CoreUiStrings.cob), cob, unit = stringResource(CoreUiStrings.shortgramm))
                val cobLine = remember(cob) {
                    LineCartesianLayer.Line(
                        fill = LineCartesianLayer.LineFill.single(Fill(cob)),
                        stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp),
                        areaFill = LineCartesianLayer.AreaFill.single(Fill(cob.copy(alpha = ABSORBED_ALPHA)))
                    )
                }
                DetailsChart(
                    series = listOf(ChartSeries(chart.cob, cobLine)),
                    xTicks = chart.xTicks,
                    yTicks = chart.cobTicks,
                    description = stringResource(CoreUiStrings.cob),
                    vLines = chart.mealX.map { ChartVLine(it, badgeColor) },
                    height = DETAILS_CHART_HEIGHT / 2
                )
            }
        }
        if (state.hours.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                SectionHeader(stringResource(UiStrings.chip_details_absorption_per_hour), cob, unit = gramsPerHour)
                // One min carb impact line through all hours, in a neutral colour so it stands out from the bars, named under it
                val minLine = state.hours.mapNotNull { it.minFraction }.maxOrNull()
                StackedBarRows(minLine, MaterialTheme.colorScheme.onSurface, limitLabel = mciLabel) {
                    state.hours.forEach { hour -> BarRow(hour.label, hour.bar, cob) }
                }
            }
        }
        if (state.notYet) EquationBox { EquationNote(stringResource(UiStrings.chip_details_not_absorbing_yet)) }
        else EquationBox {
            EquationRow(dense = true) {
                EquationOp(Op.MAX_OPEN)
                EquationTerm(state.deviation, stringResource(UiStrings.chip_details_dev_short))
                EquationOp(Op.COMMA)
                EquationTerm(state.minDeviation, mciLabel, failover)
                EquationOp(Op.CLOSE)
                EquationOp(Op.TIMES)
                EquationTerm(state.ic, stringResource(CoreUiStrings.ic_short), AapsTheme.elementColors.carbs)
                EquationOp(Op.DIVIDE)
                EquationTerm(state.isf, stringResource(if (state.isfIsAverage) UiStrings.chip_details_avg_isf else UiStrings.chip_details_profile_isf_short), isfTextColor())
                EquationOp(if (state.approx) Op.APPROX else Op.EQUALS)
                EquationTerm(state.per5min, stringResource(UiStrings.chip_details_grams_per_5_min), cob, result = true)
            }
            EquationRow(compact = true) {
                EquationTerm(state.per5min, stringResource(UiStrings.chip_details_grams_per_5_min), cob)
                EquationOp(Op.TIMES)
                EquationOp("12")
                EquationOp(Op.EQUALS)
                EquationTerm(state.rate, gramsPerHour, cob, result = true)
            }
        }
    }))
    if (showAbsDev) InfoDialog(stringResource(UiStrings.chip_details_absorption_and_deviations), onDismiss = { showAbsDev = false }) {
        Text(stringResource(UiStrings.chip_details_abs_dev_info), style = MaterialTheme.typography.bodyMedium)
    }
}

/** `MCI × 12 × IC ÷ ISF = g/h`, each value in its colour: the popup of the min carb impact line. */
@Composable
private fun MciEquation(mci: CobMci, mciColor: Color) {
    val cob = AapsTheme.elementColors.cob
    EquationBox {
        EquationRow(compact = true) {
            EquationTerm(mci.mci, stringResource(UiStrings.chip_details_mci), mciColor)
            EquationOp(Op.TIMES_12)
            EquationOp(Op.TIMES)
            EquationTerm(mci.ic, stringResource(CoreUiStrings.ic_short), AapsTheme.elementColors.carbs)
            EquationOp(Op.DIVIDE)
            EquationTerm(mci.isf, stringResource(CoreUiStrings.isf_short), isfTextColor())
            EquationOp(Op.EQUALS)
            EquationTerm(mci.gramsPerHour, stringResource(UiStrings.chip_details_grams_per_hour), cob, result = true)
        }
        EquationNote(stringResource(UiStrings.chip_details_mci_note))
    }
}
