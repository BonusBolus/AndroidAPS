package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.interfaces.overview.graph.SeriesType
import app.aaps.ui.UiStrings
import app.aaps.core.interfaces.overview.graph.DeviationType
import app.aaps.ui.compose.overview.graphs.createColumnLine
import app.aaps.ui.compose.overview.graphs.deviationColor
import app.aaps.ui.compose.overview.graphs.createSeriesLine
import app.aaps.ui.compose.overview.graphs.rememberSeriesColors
import androidx.compose.runtime.remember

/** Alpha of the shade for the 7-day average bars and the autosens line of the 24 h chart. */
private const val SHADE_ALPHA = 0.6f

/** Alpha of the autosens min..max band in the 24 h chart. */
private const val BAND_ALPHA = 0.12f

/** The deviation charts are lower than the other charts: there are two of them. */
private const val DEVIATION_CHART_SHARE = 0.6f

/** What the autosens dialog shows. All values are display-ready. */
@Immutable
data class AutosensDetailsUiState(
    /** The top lines, e.g. "Autosens Value: 100%" and (bold) "Autosens in algorithm: 115%". */
    val lines: List<DialogLine>,
    /** How the autosens value is made (oref1 only). Null when it is not known: then that part is hidden. */
    val calc: AutosensCalc? = null,
    /**
     * How dynamic ISF makes the algorithm ratio from the TDD and carbs. Only with dynamic ISF and "adjust
     * sensitivity" on, and only when that is the ratio the algorithm used. Null otherwise.
     */
    val tdd: AutosensTdd? = null,
    /** Autosens and algorithm ratio of the last 24 h. Null when there is no history. */
    val history: RatioHistory? = null
)

/** oref1 autosens: the deviations, both periods and `min(8 h, 24 h) → limits = autosens`. */
@Immutable
data class AutosensCalc(
    /** The autosens value, with "%", e.g. "100%". */
    val autosensValue: String,
    /** The BG unit of the deviations, "mmol/L" or "mg/dL". */
    val bgUnit: String,
    /** The deviations of the last 8 h and 24 h. */
    val deviations: DeviationStrips,
    /** How the 8 h ratio is made. */
    val period8h: AutosensPeriod,
    /** How the 24 h ratio is made. */
    val period24h: AutosensPeriod,
    /** The autosens ratio after min(8 h, 24 h) and the limits, plain number, e.g. "1.00". */
    val autosensRatio: String,
    /** Autosens min, plain number, e.g. "0.70". */
    val minLabel: String,
    /** Autosens max, plain number, e.g. "1.20". */
    val maxLabel: String,
    /**
     * True when the shown numbers do not give the result exactly: rounding, or less than 24 h of data
     * (then only a part of the ratio is used). The sum then shows "≈".
     */
    val approx: Boolean = false,
    /** The ISF of the sums is the ISF for carbs: the average ISF, or the profile ISF when there is no average. */
    val isfIsAverage: Boolean = true,
    /** "Too little data: 60% of the ratio used", or empty. */
    val dataNote: String = ""
)

/** The dynamic ISF ratio: `insulin ratio ÷ carbs factor = algorithm ratio`. */
@Immutable
data class AutosensTdd(
    /** Insulin last 24 h ÷ 7-day average, plain number, e.g. "1.49". */
    val insulinRatio: String,
    /** Insulin of the last 24 h in U, e.g. "38.2 U"; bar fraction relative to the larger of the two. */
    val insulinLast24h: BarValue,
    /** Average insulin per day of the last 7 days in U. */
    val insulin7dAvg: BarValue,
    /** Carbs last 24 h ÷ 7-day average, plain number, e.g. "1.49". Empty when the carbs are not used. */
    val carbsRatio: String,
    /** Carbs of the last 24 h in g, e.g. "268 g". */
    val carbsLast24h: BarValue,
    /** Average carbs per day of the last 7 days in g. */
    val carbs7dAvg: BarValue,
    /** Carbs factor of the sum: (carbs ratio − 1) × 0.6 + 1, plain number, e.g. "1.29". */
    val carbsFactor: String,
    /** The ratio the algorithm uses, plain number, e.g. "1.15". */
    val algorithmRatio: String,
    /** The scale under the sum: 1.00 and the result. */
    val scale: RatioScale,
    /** True when the shown numbers do not give the result exactly because of rounding: "≈". */
    val approx: Boolean = false
)

/** The deviations of the last 8 h and 24 h as columns, on one shared scale. Fractions of the plot. */
@Immutable
data class DeviationStrips(
    val period8h: DeviationColumns,
    val period24h: DeviationColumns,
    /** Where deviation 0 is, 0..1. */
    val zeroY: Float,
    /** Deviation labels, e.g. "−0.4", "0", "0.4". */
    val yTicks: List<ScaleTick>
)

/**
 * The deviations of one period, lowest to highest (x 0..1). [positive] has the columns above 0 and
 * [negative] those below; each list has every x, at 0 where the column belongs to the other list.
 */
@Immutable
data class DeviationColumns(val positive: List<ChartPoint>, val negative: List<ChartPoint>, val medianY: Float)

/** One period of autosens: `1 + median × 12 ÷ ISF ÷ max basal = ratio`. Plain numbers. */
@Immutable
data class AutosensPeriod(
    /** Median deviation per 5 min, in the BG unit, e.g. "0.02". */
    val median: String,
    /** The ISF used, in the BG unit, e.g. "5.6". */
    val isf: String,
    /** Max basal in U/h, e.g. "0.80". */
    val maxBasal: String,
    /** The ratio of this period, e.g. "1.05". */
    val ratio: String,
    /** True when rounding makes the shown numbers not give [ratio] exactly: "≈". */
    val approx: Boolean = false
)

/** A ratio scale. Positions are fractions 0..1 of the scale width. */
@Immutable
data class RatioScale(
    /** Start of the allowed band (autosens min). Null when no limit applies: no band is drawn. */
    val bandStart: Float?,
    /** End of the allowed band (autosens max). */
    val bandEnd: Float?,
    /** Where ratio 1.00 is. */
    val one: Float,
    /** Where the ratio of the algorithm is. */
    val result: Float,
    /** Label at [minPosition], plain number, e.g. "0.70". */
    val minLabel: String,
    /** Label at [maxPosition], plain number, e.g. "1.20". */
    val maxLabel: String,
    /** Ratio 1, formatted like the others, e.g. "1.00". */
    val oneLabel: String,
    /** Where [minLabel] and [maxLabel] sit, 0..1. */
    val minPosition: Float = 0f,
    val maxPosition: Float = 1f
)

/** Ratios of the last 24 h, oldest first. Fractions of the plot. */
@Immutable
data class RatioHistory(
    val autosens: List<ChartPoint>,
    val algorithm: List<ChartPoint>,
    /** Height of autosens min, 0..1. */
    val bandLow: Float,
    /** Height of autosens max, 0..1. */
    val bandHigh: Float,
    /** Time labels, e.g. "−24h", "−12h", "now". */
    val xTicks: List<ScaleTick>,
    /** Ratio labels, e.g. "0.7", "1.0", "1.6". */
    val yTicks: List<ScaleTick>,
    /** Autosens min and max as labels of the band, e.g. "0.70", "1.20". */
    val bandLowLabel: String,
    val bandHighLabel: String,
    /**
     * Whether the autosens min..max band is drawn. Only when the algorithm ratio is the autosens ratio: the
     * dynamic ISF TDD ratio and a temp target ratio are not held to these limits.
     */
    val showBand: Boolean = true,
    /** The newest autosens and algorithm ratio, for the screen reader, e.g. "1.00". */
    val autosensNow: String,
    val algorithmNow: String
)

/** Autosens dialog: how autosens is made, how the algorithm ratio is made, and both over 24 h. */
@Composable
fun AutosensDetailsDialog(state: AutosensDetailsUiState, onDismiss: () -> Unit) {
    val autosens = AapsTheme.elementColors.autosens
    val calc = state.calc
    val tdd = state.tdd
    val history = state.history
    val hasContent = calc != null || tdd != null || history != null
    ChipDetailsDialog(
        title = stringResource(CoreUiStrings.sensitivity),
        lines = state.lines,
        onDismiss = onDismiss,
        content = if (!hasContent) null else ({
            // 1. What the algorithm uses.
            if (tdd != null) TddPart(tdd)
            // 2. The autosens value itself.
            if (calc != null) {
                if (tdd != null) HorizontalDivider()
                val range = stringResource(UiStrings.chip_details_range, calc.minLabel, calc.maxLabel)
                SectionHeader(stringResource(UiStrings.chip_details_autosens_value, calc.autosensValue), autosens)
                DeviationChart(calc)
                EquationBox {
                    val isfLabel = stringResource(if (calc.isfIsAverage) UiStrings.chip_details_avg_isf else UiStrings.chip_details_profile_isf_short)
                    PeriodRow("1", calc.period8h, stringResource(UiStrings.chip_details_median_8h), stringResource(UiStrings.chip_details_8h), isfLabel)
                    PeriodRow("2", calc.period24h, stringResource(UiStrings.chip_details_median_24h), stringResource(UiStrings.chip_details_24h), isfLabel)
                    EquationRow(badge = "3") {
                        EquationOp(Op.MIN_OPEN)
                        EquationTerm(calc.period8h.ratio, stringResource(UiStrings.chip_details_8h), autosens)
                        EquationOp(Op.COMMA)
                        EquationTerm(calc.period24h.ratio, stringResource(UiStrings.chip_details_24h), autosens)
                        EquationOp(Op.CLOSE)
                        EquationOp(Op.ARROW)
                        EquationTerm(range, stringResource(UiStrings.chip_details_limits))
                        EquationOp(if (calc.approx) Op.APPROX else Op.EQUALS)
                        EquationTerm(calc.autosensRatio, stringResource(UiStrings.chip_details_autosens), autosens, result = true)
                    }
                    if (calc.dataNote.isNotEmpty()) EquationNote(calc.dataNote)
                }
            }
            // 3. Both over the last 24 h.
            if (history != null) {
                if (calc != null || tdd != null) HorizontalDivider()
                HistoryPart(history)
            }
        })
    )
}

/** How dynamic ISF makes the ratio the algorithm uses. */
@Composable
private fun TddPart(tdd: AutosensTdd) {
    val insulin = AapsTheme.elementColors.insulin
    val carbs = AapsTheme.elementColors.carbs
    val autosens = AapsTheme.elementColors.autosens
    val last24h = stringResource(UiStrings.chip_details_last_24h)
    val avg7d = stringResource(UiStrings.chip_details_7d_avg)
    SectionHeader(stringResource(UiStrings.chip_details_autosens_in_algorithm, tdd.algorithmRatio), autosens)
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        SectionHeader(stringResource(CoreUiStrings.insulin_label), insulin, value = stringResource(UiStrings.chip_details_ratio, tdd.insulinRatio))
        BarRow(last24h, tdd.insulinLast24h, insulin)
        BarRow(avg7d, tdd.insulin7dAvg, insulin.copy(alpha = SHADE_ALPHA))
    }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        SectionHeader(
            stringResource(InterfacesStrings.carbs),
            carbs,
            value = if (tdd.carbsRatio.isEmpty()) "" else stringResource(UiStrings.chip_details_ratio, tdd.carbsRatio)
        )
        BarRow(last24h, tdd.carbsLast24h, carbs)
        BarRow(avg7d, tdd.carbs7dAvg, carbs.copy(alpha = SHADE_ALPHA))
    }
    EquationBox {
        EquationRow {
            EquationTerm(tdd.insulinRatio, stringResource(CoreUiStrings.insulin_label), insulin)
            EquationOp(Op.DIVIDE)
            EquationTerm(tdd.carbsFactor, stringResource(UiStrings.chip_details_carbs_damped), carbs)
            EquationOp(if (tdd.approx) Op.APPROX else Op.EQUALS)
            EquationTerm(tdd.algorithmRatio, stringResource(UiStrings.chip_details_algorithm), autosens, result = true)
        }
        RatioScaleBar(tdd.scale, tdd.algorithmRatio)
    }
}

/** Autosens and the algorithm ratio of the last 24 h. */
@Composable
private fun HistoryPart(history: RatioHistory) {
    val autosens = AapsTheme.elementColors.autosens
    val last24h = stringResource(UiStrings.chip_details_last_24h)
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(last24h, autosens, unit = stringResource(UiStrings.chip_details_ratio_unit))
        // The overview series: autosens as on the SENS graph, the algorithm ratio dashed as its partner
        val colors = rememberSeriesColors()
        DetailsChart(
            series = listOf(
                ChartSeries(history.autosens, createSeriesLine(SeriesType.SENSITIVITY, colors)),
                ChartSeries(history.algorithm, createSeriesLine(SeriesType.ALGO_AUTOSENS, colors))
            ),
            xTicks = history.xTicks,
            yTicks = history.yTicks,
            description = stringResource(UiStrings.a11y_autosens_history, history.autosensNow, history.algorithmNow),
            shades = if (history.showBand) listOf(ChartShade(history.bandLow, history.bandHigh, autosens.copy(alpha = BAND_ALPHA))) else emptyList(),
            marks = listOfNotNull(history.algorithm.lastOrNull()?.let { ChartMark(it, autosens) })
        )
        LegendRow {
            LegendItem(stringResource(UiStrings.chip_details_autosens), colors.colorFor(SeriesType.SENSITIVITY), SwatchStyle.LINE)
            LegendItem(stringResource(UiStrings.chip_details_algorithm), colors.colorFor(SeriesType.ALGO_AUTOSENS), SwatchStyle.DASHED_LINE)
            if (history.showBand) LegendItem(stringResource(UiStrings.chip_details_autosens_limits, history.bandLowLabel, history.bandHighLabel), autosens.copy(alpha = BAND_ALPHA))
        }
    }
}

/** One period row: `1 + median × 12 ÷ ISF ÷ max basal = ratio`. */
@Composable
private fun PeriodRow(badge: String, period: AutosensPeriod, medianLabel: String, ratioLabel: String, isfLabel: String) {
    EquationRow(badge = badge) {
        EquationOp(Op.ONE_PLUS)
        EquationTerm(period.median, medianLabel)
        EquationOp(Op.TIMES_12)
        EquationOp(Op.DIVIDE)
        EquationTerm(period.isf, isfLabel, isfTextColor())
        EquationOp(Op.DIVIDE)
        EquationTerm(period.maxBasal, stringResource(UiStrings.chip_details_max_basal), AapsTheme.elementColors.tempBasal)
        EquationOp(if (period.approx) Op.APPROX else Op.EQUALS)
        EquationTerm(period.ratio, ratioLabel, AapsTheme.elementColors.autosens, result = true)
    }
}

/**
 * The deviations of 8 h and 24 h as the overview deviation columns (green above 0, red below), lowest to
 * highest, with the median as a line: the middle column.
 */
@Composable
private fun DeviationChart(state: AutosensCalc) {
    val median = AapsTheme.elementColors.autosens
    val strips = state.deviations
    val positiveLine = remember { createColumnLine(deviationColor(DeviationType.POSITIVE)) }
    val negativeLine = remember { createColumnLine(deviationColor(DeviationType.NEGATIVE)) }
    val description = stringResource(UiStrings.a11y_deviation_strips, state.period8h.median, state.period24h.median)
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(
            stringResource(UiStrings.chip_details_deviations),
            MaterialTheme.colorScheme.onSurfaceVariant,
            unit = stringResource(UiStrings.chip_details_per_5_min, state.bgUnit)
        )
        listOf(
            Triple(UiStrings.chip_details_median_8h, strips.period8h, state.period8h.median),
            Triple(UiStrings.chip_details_median_24h, strips.period24h, state.period24h.median)
        ).forEach { (title, columns, value) ->
            SectionHeader(stringResource(title), median, value = value)
            DetailsChart(
                series = listOf(ChartSeries(columns.positive, positiveLine), ChartSeries(columns.negative, negativeLine)),
                xTicks = emptyList(),
                yTicks = strips.yTicks,
                description = description,
                zeroY = strips.zeroY,
                hLines = listOf(ChartHLine(columns.medianY, median, dashed = false)),
                height = DETAILS_CHART_HEIGHT * DEVIATION_CHART_SHARE
            )
        }
        LegendRow(note = stringResource(UiStrings.chip_details_lowest_to_highest)) { LegendItem(stringResource(UiStrings.agp_median), median, SwatchStyle.LINE) }
    }
}

@Composable
private fun RatioScaleBar(scale: RatioScale, result: String) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val band = AapsTheme.generalColors.graphBgInRange
    val tick = MaterialTheme.colorScheme.onSurfaceVariant
    val marker = AapsTheme.elementColors.autosens
    ScaleCanvas(
        ticks = listOf(
            ScaleTick(scale.minPosition, scale.minLabel),
            ScaleTick(scale.one, scale.oneLabel),
            ScaleTick(scale.maxPosition, scale.maxLabel)
        ),
        description = stringResource(UiStrings.a11y_autosens_scale, scale.minLabel, scale.maxLabel, result)
    ) { rect, _ ->
        drawRoundRect(track, topLeft = rect.topLeft, size = rect.size, cornerRadius = CornerRadius(rect.height / 2))
        val bandStart = scale.bandStart
        val bandEnd = scale.bandEnd
        if (bandStart != null && bandEnd != null)
            drawRect(band, topLeft = Offset(rect.xAt(bandStart), rect.top), size = Size(rect.xAt(bandEnd) - rect.xAt(bandStart), rect.height))
        val oneX = rect.xAt(scale.one)
        drawLine(tick, Offset(oneX, rect.top - rect.height / 2), Offset(oneX, rect.bottom + rect.height / 2), CHART_STROKE.toPx())
        val resultX = rect.xAt(scale.result)
        drawLine(marker, Offset(resultX, rect.top - rect.height), Offset(resultX, rect.bottom + rect.height), CHART_STROKE.toPx() * 2)
    }
}
