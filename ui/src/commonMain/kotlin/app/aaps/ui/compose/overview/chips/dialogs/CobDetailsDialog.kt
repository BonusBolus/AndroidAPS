package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.overview.graph.SeriesType
import app.aaps.ui.compose.overview.graphs.createSeriesLine
import app.aaps.ui.compose.overview.graphs.rememberSeriesColors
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
import app.aaps.ui.compose.overview.graphs.createColumnLine
import app.aaps.ui.compose.overview.graphs.deviationColor
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.common.Fill

/** Absorbed carbs are drawn as a lighter shade of the COB colour. */
private const val ABSORBED_ALPHA = 0.45f

/** Meal lines closer than this (share of the chart width) get one badge, e.g. "1–3". */
private const val MEAL_JOIN = 0.06f

/** The COB chart: 1.5 times the height of a detail chart. */
private const val COB_CHART_SHARE = 1.5f

/** Radius of a dot where the min carb impact was used. */
private val FAILOVER_DOT_RADIUS = 3.dp

/** What the COB dialog shows. All values are display-ready. */
@Immutable
data class CobDetailsUiState(
    /** The top lines: "Carbs: 60 g", (bold) "COB: 26 g", "Absorption now: 12 g/h". */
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
    /** The same views with the fully absorbed meals of the last hours too. Null when there are none. */
    val withAbsorbed: CobView? = null,
    /** The popup of the min carb impact: how it gives the lowest absorption in g/h. Null when not known. */
    val minSum: CobMinSum? = null,
    /** Deviation of the last 5 min, in the BG unit, e.g. "0.56". */
    val deviation: String,
    /** The lowest deviation that is used (min carb impact), in the BG unit, e.g. "0.44". */
    val minDeviation: String,
    /** True when the min carb impact is above the deviation, so max() takes it. */
    val minUsed: Boolean = false,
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
    /** True when the sensitivity plugin makes the MCI from the meal size (Sensitivity AAPS, Weighted Average), not from the setting. */
    val mciDynamic: Boolean = false
)

/** `MCI × 12 × IC ÷ ISF = g/h`: the lowest absorption the COB calculation uses now. Plain numbers. */
@Immutable
data class CobMinSum(val mci: String, val ic: String, val isf: String, val rate: String)

/**
 * The ISF, the IC and the MCI in g/h over the time of the chart, each 0..1 of its own scale from 0, with its
 * labels. The IC is only known where carbs were absorbing.
 */
@Immutable
data class CobRates(
    val isf: List<ChartPoint>,
    val isfTicks: List<ScaleTick>,
    val ic: List<ChartPoint>,
    val icTicks: List<ScaleTick>,
    val mci: List<ChartPoint>,
    val mciTicks: List<ScaleTick>,
    /** The units of the axes, e.g. "mmol/L/U", "g/U", "g/h". */
    val isfUnit: String = "",
    val icUnit: String = "",
    val mciUnit: String = ""
)

/** Meal bars, chart and hours for one choice of meals (active only, or with the absorbed ones). */
@Immutable
data class CobView(val meals: List<CobMeal>, val chart: CobChart, val hours: List<CobHour>, val slowShare: BarValue?)

/**
 * One meal bar: absorbed from 0 to [absorbed], remaining COB after it, then the carbs of an extended
 * entry that are still to come ([future]). All 0..1 of the bar; the bars share one scale.
 */
@Immutable
data class CobMeal(
    val absorbed: Float,
    /** The part the COB calculation dropped at the absorption cut-off, not absorbed. */
    val dropped: Float = 0f,
    val remaining: Float,
    val future: Float = 0f,
    /** COB / carbs of this meal, with the part still to come in brackets as on the COB chip, e.g. "6 / 40 g", "6 / 40(10) g". */
    val text: String
)

/** The absorption of one hour: the average in g/h and, as a mark, what the min carb impact alone gives. */
@Immutable
data class CobHour(
    /** Start of the clock hour, e.g. "13:00"; a part hour with its minutes, e.g. "13:25 · 35 min". */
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
    /** True when the min carb impact in g/h changed in this time (IC or ISF changed): its line is not flat. */
    val minChanged: Boolean = false,
    /** COB over the same time, 0..1 of its own small chart, and its labels in g. */
    val cob: List<ChartPoint> = emptyList(),
    val cobTicks: List<ScaleTick> = emptyList(),
    /** ISF, IC and MCI over the same time, for the popup of "Abs & dev". Null when not known. */
    val rates: CobRates? = null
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
    val bgiY: Float = 0f,
    /** Height of the min carb impact (BG per 5 min) on the deviation scale, 0..1. Null when nothing was absorbing. */
    val minDeviationY: Float? = null
)

/** Meal lines close together share one badge: the badge label and the meal numbers (1-based) under it. */
private data class MealBadge(val x: Float, val label: String, val meals: List<Int>)

private fun mealBadges(mealX: List<Float>): List<MealBadge> {
    val groups = mutableListOf<MutableList<Int>>()
    mealX.forEachIndexed { i, x ->
        val last = groups.lastOrNull()
        if (last != null && x - mealX[last.last()] < MEAL_JOIN) last.add(i) else groups.add(mutableListOf(i))
    }
    return groups.map { g -> MealBadge(mealX[g.first()], if (g.size == 1) "${g.first() + 1}" else "${g.first() + 1}–${g.last() + 1}", g.map { it + 1 }) }
}

/** What a popup of the COB dialog explains. */
private enum class CobInfo { ABS_DEV, ABSORPTION, DEVIATION, MIN }

/** COB dialog: the active meals, the deviations and absorption since the first one, and how the rate is made. */
@Composable
fun CobDetailsDialog(state: CobDetailsUiState, onDismiss: () -> Unit) {
    val cob = AapsTheme.elementColors.cob
    val absorbed = cob.copy(alpha = ABSORBED_ALPHA)
    // The MCI in its own amber: line and dots
    val failover = AapsTheme.generalColors.minCarbImpact
    val minColor = failover
    val gramsPerHour = stringResource(UiStrings.chip_details_grams_per_hour)
    val badgeColor = MaterialTheme.colorScheme.outlineVariant
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    // Off by default: the BGI line, on the deviation scale
    var showBgi by rememberSaveable { mutableStateOf(false) }
    // The fully absorbed meals: off, unless there is no active meal
    val active = CobView(state.meals, state.chart, state.hours, state.slowShare)
    var showAbsorbed by rememberSaveable { mutableStateOf(state.meals.isEmpty()) }
    val view = if (showAbsorbed) state.withAbsorbed ?: active else active
    val chart = view.chart
    var info by remember { mutableStateOf<CobInfo?>(null) }
    var openBadge by remember { mutableStateOf<MealBadge?>(null) }

    // The overview styles: deviations as columns standing on 0 in their type colour, the failover dots of the COB graph
    val types = remember(chart) { chart.points.map { it.type }.distinct() }
    val absorptionLine = remember(cob) { LineCartesianLayer.Line(fill = LineCartesianLayer.LineFill.single(Fill(cob)), stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp)) }
    val minLine = remember(minColor) {
        LineCartesianLayer.Line(
            fill = LineCartesianLayer.LineFill.single(Fill(minColor)),
            stroke = LineCartesianLayer.LineStroke.Dashed(thickness = 1.5.dp, cap = StrokeCap.Round, dashLength = 4.dp, gapLength = 3.dp)
        )
    }
    val seriesColors = rememberSeriesColors()
    val bgiLine = remember(seriesColors) { createSeriesLine(SeriesType.BGI, seriesColors) }
    val badges = remember(chart) { mealBadges(chart.mealX) }

    // Without a meal there is nothing to draw: only the lines.
    ChipDetailsDialog(title = stringResource(CoreUiStrings.cob), lines = state.lines, onDismiss = onDismiss, content = if (view.meals.isEmpty()) null else ({
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                Box(modifier = Modifier.weight(1f)) { SectionHeader(stringResource(InterfacesStrings.carbs), cob, value = state.cob, valueAfterTitle = true) }
                // Show or hide the fully absorbed meals: the bars and the charts follow
                if (state.withAbsorbed != null) CompactToggle(stringResource(UiStrings.chip_details_show_absorbed), selected = showAbsorbed, onClick = { showAbsorbed = !showAbsorbed })
            }
            view.meals.forEachIndexed { i, meal ->
                BarRow(
                    label = (i + 1).toString(),
                    value = meal.text,
                    segments = listOf(
                        TrackSegment(0f, meal.absorbed, absorbed),
                        // Dropped at the cut-off: not absorbed, so a hollow part
                        TrackSegment(meal.absorbed, meal.absorbed + meal.dropped, absorbed, style = SegmentStyle.CUT),
                        TrackSegment(meal.absorbed + meal.dropped, meal.absorbed + meal.dropped + meal.remaining, cob),
                        // Extended carbs still to come: they move into COB as time goes on
                        TrackSegment(meal.absorbed + meal.dropped + meal.remaining, meal.absorbed + meal.dropped + meal.remaining + meal.future, cob, style = SegmentStyle.EXTENDED)
                    ),
                    numbered = true,
                    labelWeight = MEAL_LABEL_WEIGHT,
                    valueWeight = MEAL_VALUE_WEIGHT
                )
            }
            LegendRow(note = stringResource(UiStrings.chip_details_oldest_first)) {
                LegendItem(stringResource(UiStrings.chip_details_absorbed), absorbed)
                LegendItem(stringResource(CoreUiStrings.cob), cob)
                if (view.meals.any { it.future > 0f }) LegendItem(stringResource(UiStrings.chip_details_to_come), cob, SwatchStyle.EXTENDED)
                if (view.meals.any { it.dropped > 0f }) LegendItem(stringResource(UiStrings.chip_details_dropped_cut_off), absorbed, SwatchStyle.DASHED_BOX)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            SectionHeader(
                stringResource(UiStrings.chip_details_abs_and_dev),
                cob,
                unit = stringResource(UiStrings.chip_details_axes_units, gramsPerHour, stringResource(UiStrings.chip_details_per_5_min, state.bgUnit)),
                onTitleClick = { info = CobInfo.ABS_DEV }
            )
            DetailsChart(
                // Left scale: the carb absorption of each 5 min
                series = listOf(ChartSeries(chart.points.map { ChartPoint(it.x, it.absorptionY) }, absorptionLine)),
                // Right scale: the deviations, the min carb impact (the calculation takes the larger) and the BGI when switched on
                endSeries = buildList {
                    types.forEach { type ->
                        add(ChartSeries(chart.points.map { ChartPoint(it.x, if (it.type == type) it.deviationY else chart.zeroY) }, createColumnLine(deviationColor(type))))
                    }
                    val min = chart.points.mapNotNull { p -> p.minDeviationY?.let { ChartPoint(p.x, it) } }
                    if (min.size > 1) add(ChartSeries(min, minLine))
                    if (showBgi) add(ChartSeries(chart.points.map { ChartPoint(it.x, it.bgiY) }, bgiLine))
                },
                xTicks = chart.xTicks,
                yTicks = chart.absorptionTicks,
                endTicks = chart.deviationTicks,
                startLabelColor = cob,
                description = stringResource(UiStrings.a11y_cob_deviations, state.minDeviation),
                zeroY = chart.zeroY,
                // Meal lines close together share one badge; a tap on it lists the meals
                vLines = badges.mapIndexed { i, b -> ChartVLine(b.x, badgeColor, b.label, tapId = i) },
                // The dots where the minimum was used: on the MCI line, above the lower deviation column
                marks = chart.points.filter { it.minUsed }.map { ChartMark(ChartPoint(it.x, it.minDeviationY ?: it.absorptionY), failover, size = FAILOVER_DOT_RADIUS) },
                onTap = { i -> openBadge = badges.getOrNull(i) }
            )
            // The labels of the chart on one line with the BGI switch; a tap explains each
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                LegendItem(stringResource(UiStrings.chip_details_abs_short), cob, SwatchStyle.LINE, onClick = { info = CobInfo.ABSORPTION })
                LegendItem(stringResource(UiStrings.chip_details_dev_short), quiet, onClick = { info = CobInfo.DEVIATION })
                LegendItem(stringResource(UiStrings.chip_details_mci_short), failover, SwatchStyle.DOT, onClick = { info = CobInfo.MIN })
                Spacer(Modifier.weight(1f))
                CompactToggle(stringResource(UiStrings.chip_details_bgi), selected = showBgi, onClick = { showBgi = !showBgi })
            }
            if (showBgi) LegendItem(stringResource(UiStrings.chip_details_bgi_legend), seriesColors.colorFor(SeriesType.BGI), SwatchStyle.LINE)
            view.slowShare?.let { BarRow(stringResource(UiStrings.chip_details_mci_used), it, failover) }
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
                    // The same meal badges as the chart above
                    vLines = badges.mapIndexed { i, b -> ChartVLine(b.x, badgeColor, b.label, tapId = i) },
                    height = DETAILS_CHART_HEIGHT * COB_CHART_SHARE,
                    onTap = { i -> openBadge = badges.getOrNull(i) }
                )
            }
        }
        if (view.hours.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                SectionHeader(stringResource(UiStrings.chip_details_absorption_per_hour), cob, unit = gramsPerHour)
                // Each hour its own min carb impact mark: it follows IC and ISF of that hour
                view.hours.forEach { hour ->
                    BarRow(hour.label, hour.bar.text, listOf(TrackSegment(0f, hour.bar.fraction, cob)), markerFraction = hour.minFraction, markerColor = failover, markerDashed = false, labelWeight = TIME_LABEL_WEIGHT)
                }
                if (view.hours.any { it.minFraction != null }) LegendRow {
                    LegendItem(stringResource(UiStrings.chip_details_mci_short), failover, SwatchStyle.LINE, onClick = { info = CobInfo.MIN })
                }
            }
        }
        if (state.notYet) EquationBox { EquationNote(stringResource(UiStrings.chip_details_not_absorbing_yet)) }
        else EquationBox {
            EquationRow(dense = true) {
                EquationOp(Op.MAX_OPEN)
                // Only the value max() takes is coloured, the other is crossed out
                EquationTerm(state.deviation, stringResource(UiStrings.chip_details_dev_short), struck = state.minUsed, onClick = { info = CobInfo.DEVIATION })
                EquationOp(Op.COMMA)
                EquationTerm(state.minDeviation, stringResource(UiStrings.chip_details_mci_short), cob, struck = !state.minUsed, onClick = { info = CobInfo.MIN })
                EquationOp(Op.CLOSE)
                EquationOp(Op.TIMES)
                EquationTerm(state.ic, stringResource(CoreUiStrings.ic_short), AapsTheme.elementColors.carbs)
                EquationOp(Op.DIVIDE)
                IsfTerm(
                    state.isf,
                    state.isfKind(),
                    stringResource(if (state.isfIsAverage) UiStrings.chip_details_avg_isf else UiStrings.chip_details_profile_isf_short)
                )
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
    info?.let { kind ->
        val title = stringResource(
            when (kind) {
                CobInfo.ABS_DEV    -> UiStrings.chip_details_abs_and_dev
                CobInfo.ABSORPTION -> UiStrings.chip_details_carb_absorption
                CobInfo.DEVIATION  -> UiStrings.chip_details_deviation
                CobInfo.MIN        -> UiStrings.chip_details_min_carb_impact
            }
        )
        InfoDialog(title, onDismiss = { info = null }) {
            when (kind) {
                CobInfo.ABS_DEV    -> AbsDevInfo(chart, state.minSum, cob, quiet, failover, state.isfKind())
                CobInfo.ABSORPTION -> EquationNote(stringResource(UiStrings.chip_details_abs_info))
                CobInfo.DEVIATION  -> EquationNote(stringResource(UiStrings.chip_details_dev_info))
                CobInfo.MIN        -> {
                    EquationNote(stringResource(if (state.mciDynamic) UiStrings.chip_details_mci_info_dynamic else UiStrings.chip_details_mci_info))
                    state.minSum?.let { MinSumRow(it, failover, state.isfKind()) }
                }
            }
        }
    }
    openBadge?.let { badge ->
        InfoDialog(stringResource(InterfacesStrings.carbs), onDismiss = { openBadge = null }) {
            badge.meals.forEach { n -> view.meals.getOrNull(n - 1)?.let { EquationNote(stringResource(UiStrings.chip_details_meal_line, n, it.text)) } }
        }
    }
}

/**
 * The popup of "Abs & dev": absorption and deviation each with its own heading, then the ISF and the IC over the
 * same time (they make the MCI in g/h move) and the MCI in g/h, in the chart style of the overview.
 */
@Composable
private fun AbsDevInfo(chart: CobChart, minSum: CobMinSum?, cob: Color, quiet: Color, mci: Color, isfKind: IsfKind) {
    val isfColor = isfTextColor()
    val icColor = AapsTheme.elementColors.carbs
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            SectionHeader(stringResource(UiStrings.chip_details_carb_absorption), cob)
            EquationNote(stringResource(UiStrings.chip_details_abs_info))
        }
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            SectionHeader(stringResource(UiStrings.chip_details_deviation), MaterialTheme.colorScheme.onSurface)
            EquationNote(stringResource(UiStrings.chip_details_dev_info))
        }
        // Why the MCI in g/h moves, before the charts that show it
        if (chart.minChanged) EquationNote(stringResource(UiStrings.chip_details_min_changed))
        minSum?.let { MinSumRow(it, mci, isfKind) }
        chart.rates?.let { rates ->
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                SectionHeader(stringResource(UiStrings.chip_details_isf_and_ic), quiet)
                val isfLine = remember(isfColor) { LineCartesianLayer.Line(fill = LineCartesianLayer.LineFill.single(Fill(isfColor)), stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp)) }
                val icLine = remember(icColor) { LineCartesianLayer.Line(fill = LineCartesianLayer.LineFill.single(Fill(icColor)), stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp)) }
                AxisUnits(rates.isfUnit, isfColor, rates.icUnit.takeIf { rates.ic.size > 1 }.orEmpty(), icColor)
                DetailsChart(
                    series = if (rates.isf.size > 1) listOf(ChartSeries(rates.isf, isfLine)) else emptyList(),
                    endSeries = if (rates.ic.size > 1) listOf(ChartSeries(rates.ic, icLine)) else emptyList(),
                    xTicks = chart.xTicks,
                    yTicks = rates.isfTicks,
                    endTicks = rates.icTicks,
                    startLabelColor = isfColor,
                    endLabelColor = icColor,
                    description = stringResource(UiStrings.chip_details_isf_and_ic)
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                    LegendItem(stringResource(UiStrings.chip_details_avg_isf), isfColor, SwatchStyle.LINE)
                    LegendItem(stringResource(CoreUiStrings.ic_short), icColor, SwatchStyle.LINE)
                }
            }
            if (rates.mci.size > 1) Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                SectionHeader(stringResource(UiStrings.chip_details_mci_short), mci)
                val mciLine = remember(mci) { LineCartesianLayer.Line(fill = LineCartesianLayer.LineFill.single(Fill(mci)), stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp)) }
                AxisUnits(rates.mciUnit, mci)
                DetailsChart(
                    series = listOf(ChartSeries(rates.mci, mciLine)),
                    xTicks = chart.xTicks,
                    yTicks = rates.mciTicks,
                    startLabelColor = mci,
                    description = stringResource(UiStrings.chip_details_min_carb_impact)
                )
            }
        }
    }
}

/** The ISF the COB sums use: the average ISF when there is one, else the profile ISF. */
private fun CobDetailsUiState.isfKind(): IsfKind = if (isfIsAverage) IsfKind.AVERAGE else IsfKind.PROFILE

/** `MCI × 12 × IC ÷ ISF = g/h`, in the colours of each value. */
@Composable
private fun MinSumRow(sum: CobMinSum, mci: Color, isfKind: IsfKind) {
    EquationBox {
        EquationRow(compact = true) {
            EquationTerm(sum.mci, stringResource(UiStrings.chip_details_mci_short), mci)
            EquationOp(Op.TIMES)
            EquationOp("12")
            EquationOp(Op.TIMES)
            EquationTerm(sum.ic, stringResource(CoreUiStrings.ic_short), AapsTheme.elementColors.carbs)
            EquationOp(Op.DIVIDE)
            IsfTerm(sum.isf, isfKind)
            EquationOp(Op.EQUALS)
            EquationTerm(sum.rate, stringResource(UiStrings.chip_details_grams_per_hour), mci, result = true)
        }
        EquationNote(stringResource(UiStrings.chip_details_mci_sum_note))
    }
}

/** The unit of the left axis at the start and of the right axis at the end, above a chart, in the colour of its line. */
@Composable
private fun AxisUnits(start: String, startColor: Color, end: String = "", endColor: Color = Color.Unspecified) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(start, style = MaterialTheme.typography.labelSmall, color = startColor, modifier = Modifier.weight(1f))
        if (end.isNotEmpty()) Text(end, style = MaterialTheme.typography.labelSmall, color = endColor)
    }
}
