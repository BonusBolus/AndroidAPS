package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.aaps.ui.compose.overview.graphs.createPredictionLine

/** Alpha of the autosens min..max band in the 24 h chart. */
private const val BAND_ALPHA = 0.12f

/** The deviation charts are lower than the other charts: there are two of them. */
private const val DEVIATION_CHART_SHARE = 0.6f

/** Heights of the 8 h and 24 h rows of deviation dots. */
private const val ROW_8H = 0.7f
private const val ROW_24H = 0.3f

/** The deviation dots are many: a bit see-through, so a crowd shows. */
private const val DOT_ALPHA = 0.6f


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
    val history: RatioHistory? = null,
    /** True when the loop did not use the autosens value (TDD ratio, temp target, autosens off): [calc] is faded. */
    val calcNotUsed: Boolean = false,
    /** Why the autosens value was not used, shown above the faded part. */
    val notUsedNote: String = ""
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
    /** True when rounding makes the shown numbers not give the result exactly: "≈". */
    val approx: Boolean = false,
    /** The ratio of the period that was used (8 h or 24 h), before the limits, plain number. */
    val picked: String = "",
    /** [picked] held to the limits, plain number. */
    val clamped: String = "",
    /** The limit that cut [picked], plain number, e.g. "1.20". Empty when no limit cut it. */
    val clampedBy: String = "",
    /** True when the limit that cut it is the min: `max( min , picked )`, else `min( max , picked )`. */
    val clampedAtMin: Boolean = false,
    /** The share of the ratio used with too little data, e.g. "0.60". Empty with enough data. */
    val dataFactor: String = "",
    /** The ISF of the sums is the ISF for carbs: the average ISF, or the profile ISF when there is no average. */
    val isfIsAverage: Boolean = true,
    /** "Too little data: 60% of the ratio used", or empty. */
    val dataNote: String = "",
    /** `min( 8 h , 24 h )` held to the limits, on one bar. Null in old previews. */
    val limits: AutosensLimits? = null,
    /** How many hours of deviations each period had. Null when not known. */
    val dataUsed: AutosensDataUsed? = null
)

/** The deviations each period had, on one 0..24 h scale (fractions), and where full autosens starts. */
@Immutable
data class AutosensDataUsed(
    val period8h: AutosensDataBar,
    val period24h: AutosensDataBar,
    /** Where full autosens starts (4 h), 0..1. */
    val fullAt: Float,
    /** That time as a label, e.g. "4 h". */
    val fullLabel: String,
    /** True when oref1 added zeros to a period that was not full. */
    val padded: Boolean,
    /** Where autosens starts to count (1 h), 0..1. */
    val startAt: Float = 0f,
    /** The share of the ratio that is used, e.g. "83%". Empty when not known. */
    val used: String = "",
    /** True when the whole ratio is used (4 h of data or more). */
    val usedFull: Boolean = true,
    /** `( hours − 1 h ) ÷ 3 h = used`: the hours of data, the start and the span, e.g. "3.5 h", "1 h", "3 h". */
    val usedHours: String = "",
    val startLabel: String = "",
    val spanLabel: String = ""
)

/** One period: [data] the real values, [total] with the added zeros, both 0..1 of 24 h; [hours] e.g. "3.5 h". */
@Immutable
data class AutosensDataBar(val data: Float, val total: Float, val hours: String)

/**
 * The 8 h and 24 h ratios, the autosens min..max band and the result on one ratio scale (0.70 to 1.20, wider
 * when a value is outside). Positions 0..1; labels plain numbers.
 */
@Immutable
data class AutosensLimits(
    val ratio8h: Float,
    val ratio24h: Float,
    val result: Float,
    val bandStart: Float,
    val bandEnd: Float,
    val one: Float,
    val ratio8hLabel: String,
    val ratio24hLabel: String,
    val resultLabel: String,
    val minLabel: String,
    val maxLabel: String,
    val oneLabel: String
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
    /** Why the insulin ratio is 1.00 (a day with 0 U), or empty when it is used. */
    val insulinNote: String = "",
    /** Why the carbs are not used, or empty when they are. */
    val carbsNote: String = "",
    /** The ratio the algorithm uses, plain number, e.g. "1.15". */
    val algorithmRatio: String,
    /** The same ratio in %, for the heading, e.g. "115%". */
    val algorithmPercent: String = "",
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
    val yTicks: List<ScaleTick>,
    /** The same deviations as dots on one line per period, x 0..1 by value. */
    val dots8h: List<Float> = emptyList(),
    val dots24h: List<Float> = emptyList(),
    val median8hX: Float = 0.5f,
    val median24hX: Float = 0.5f,
    /** Where deviation 0 is along x, 0..1. */
    val zeroX: Float = 0.5f,
    /** Deviation labels along x for the dots, e.g. "−0.4", "0", "0.4". */
    val xTicks: List<ScaleTick> = emptyList()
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
    val approx: Boolean = false,
    /** False when min() took the other period: crossed out. */
    val used: Boolean = true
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
    var showMaxBasal by remember { mutableStateOf(false) }
    ChipDetailsDialog(
        title = stringResource(CoreUiStrings.sensitivity),
        lines = state.lines,
        onDismiss = onDismiss,
        content = if (!hasContent) null else ({
            // 1. What the algorithm uses, and how it comes from the TDD.
            if (tdd != null) {
                SectionHeader(stringResource(UiStrings.chip_details_autosens_in_algorithm, tdd.algorithmPercent), autosens)
                TddPart(tdd)
            }
            // 2. The autosens value itself.
            if (calc != null) {
                if (tdd != null) HorizontalDivider()
                // Not used by the loop: one visible line, the part itself faded as the steps after a decision
                if (state.calcNotUsed && state.notUsedNote.isNotEmpty()) EquationNote(state.notUsedNote)
                AfterDecision(faded = state.calcNotUsed) {
                val range = stringResource(UiStrings.chip_details_range, calc.minLabel, calc.maxLabel)
                SectionHeader(stringResource(UiStrings.chip_details_autosens_value, calc.autosensValue), autosens)
                DeviationChart(calc)
                EquationBox {
                    val isfLabel = stringResource(if (calc.isfIsAverage) UiStrings.chip_details_avg_isf else UiStrings.chip_details_profile_isf_short)
                    PeriodRow(calc.period8h, stringResource(UiStrings.chip_details_median_8h), stringResource(UiStrings.chip_details_8h), isfLabel, calc.isfIsAverage) { showMaxBasal = true }
                    PeriodRow(calc.period24h, stringResource(UiStrings.chip_details_median_24h), stringResource(UiStrings.chip_details_24h), isfLabel, calc.isfIsAverage) { showMaxBasal = true }
                    val limits = calc.limits
                    if (limits != null) LimitsBar(limits, calc.approx && calc.dataFactor.isEmpty())
                    else EquationRow(dense = true) {
                        EquationOp(Op.MIN_OPEN)
                        // The value min() does not take is crossed out
                        EquationTerm(calc.period8h.ratio, stringResource(UiStrings.chip_details_8h), autosens, struck = !calc.period8h.used)
                        EquationOp(Op.COMMA)
                        EquationTerm(calc.period24h.ratio, stringResource(UiStrings.chip_details_24h), autosens, struck = !calc.period24h.used)
                        EquationOp(Op.CLOSE)
                        EquationOp(Op.ARROW)
                        EquationTerm(range, stringResource(UiStrings.chip_details_limits))
                        EquationOp(if (calc.approx) Op.APPROX else Op.EQUALS)
                        EquationTerm(calc.autosensRatio, stringResource(UiStrings.chip_details_autosens), autosens, result = true)
                    }
                    ClampAndDataRows(calc)
                    if (calc.dataUsed == null && calc.dataNote.isNotEmpty()) EquationNote(calc.dataNote)
                }
                calc.dataUsed?.let {
                    HorizontalDivider()
                    DataUsedPart(it, calc.dataNote)
                }
                }
            }
            // 3. Both over the last 24 h.
            if (history != null) {
                if (calc != null || tdd != null) HorizontalDivider()
                HistoryPart(history)
            }
        })
    )
    if (showMaxBasal && calc != null) {
        InfoDialog(stringResource(UiStrings.chip_details_max_basal), onDismiss = { showMaxBasal = false }) {
            EquationNote(stringResource(UiStrings.chip_details_autosens_max_basal_note, calc.period8h.maxBasal))
        }
    }
}

/**
 * The steps of `fillResult` after min(): a limit that cut the ratio (the ratio struck, the limit in the cut colour),
 * then with too little data only a part of it: `part × ( ratio − 1 ) + 1`, rounded to 0.01.
 */
@Composable
private fun ClampAndDataRows(calc: AutosensCalc) {
    val autosens = AapsTheme.elementColors.autosens
    if (calc.clampedBy.isNotEmpty()) EquationRow(dense = true) {
        EquationOp(if (calc.clampedAtMin) Op.MAX_OPEN else Op.MIN_OPEN)
        EquationTerm(calc.clampedBy, stringResource(UiStrings.chip_details_limits), limitColor(cut = true), limit = true)
        EquationOp(Op.COMMA)
        EquationTerm(calc.picked, stringResource(UiStrings.chip_details_ratio_label), autosens, struck = true)
        EquationOp(Op.CLOSE)
        EquationOp(if (calc.dataFactor.isEmpty() && calc.approx) Op.APPROX else Op.EQUALS)
        EquationTerm(calc.clamped, stringResource(UiStrings.chip_details_autosens), autosens, result = calc.dataFactor.isEmpty())
    }
    if (calc.dataFactor.isNotEmpty()) EquationRow(dense = true) {
        EquationTerm(calc.dataFactor, stringResource(UiStrings.chip_details_ratio_used_label))
        EquationOp(Op.TIMES)
        EquationOp(Op.OPEN)
        EquationTerm(calc.clamped, stringResource(UiStrings.chip_details_ratio_label), autosens)
        EquationOp(MINUS_ONE_PLUS_ONE)
        EquationOp(if (calc.approx) Op.APPROX else Op.EQUALS)
        EquationTerm(calc.autosensRatio, stringResource(UiStrings.chip_details_autosens), autosens, result = true)
    }
}

private const val MINUS_ONE_PLUS_ONE = "− 1 ) + 1"

/**
 * Step 3 as one bar: the 8 h ratio (ring), the 24 h ratio (dot), the autosens min..max band, 1.00, and the
 * result (the smaller ratio held to the band, a solid line). No text in the bar: the legend under it names
 * each marker with its value.
 */
@Composable
private fun LimitsBar(limits: AutosensLimits, approx: Boolean) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val marker = AapsTheme.elementColors.autosens
    val band = marker.copy(alpha = BAND_ALPHA)
    val tick = MaterialTheme.colorScheme.onSurfaceVariant
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val resultLabel = if (approx) stringResource(UiStrings.chip_details_approx_value, limits.resultLabel) else limits.resultLabel
    var showLimits by remember { mutableStateOf(false) }
    var showResult by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        ScaleCanvas(
            // A tap on a limit value names the limits
            onTickTap = { i -> if (i != 1) showLimits = true },
            ticks = listOf(ScaleTick(limits.bandStart, limits.minLabel), ScaleTick(limits.one, limits.oneLabel), ScaleTick(limits.bandEnd, limits.maxLabel)),
            description = stringResource(UiStrings.a11y_autosens_limits, limits.ratio8hLabel, limits.ratio24hLabel, limits.minLabel, limits.maxLabel, limits.resultLabel)
        ) { rect, _ ->
            drawRoundRect(track, topLeft = rect.topLeft, size = rect.size, cornerRadius = CornerRadius(rect.height / 2))
            drawRect(band, topLeft = Offset(rect.xAt(limits.bandStart), rect.top), size = Size(rect.xAt(limits.bandEnd) - rect.xAt(limits.bandStart), rect.height))
            val oneX = rect.xAt(limits.one)
            drawLine(tick, Offset(oneX, rect.top - rect.height / 2), Offset(oneX, rect.bottom + rect.height / 2), CHART_STROKE.toPx())
            val resultX = rect.xAt(limits.result)
            drawLine(marker, Offset(resultX, rect.top - rect.height), Offset(resultX, rect.bottom + rect.height), CHART_STROKE.toPx() * 2)
            val r = CHART_DOT_RADIUS.toPx() * 0.8f
            // 8 h a ring, 24 h a filled dot, so both can be told apart when they are close
            val c8 = Offset(rect.xAt(limits.ratio8h), rect.center.y)
            drawCircle(surface, r, c8)
            drawCircle(marker, r, c8, style = Stroke(CHART_STROKE.toPx() * 0.75f))
            drawCircle(marker, r * 0.75f, Offset(rect.xAt(limits.ratio24h), rect.center.y))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            LegendItem(stringResource(UiStrings.chip_details_name_value, stringResource(UiStrings.chip_details_8h), limits.ratio8hLabel), marker, SwatchStyle.RING)
            LegendItem(stringResource(UiStrings.chip_details_name_value, stringResource(UiStrings.chip_details_24h), limits.ratio24hLabel), marker, SwatchStyle.DOT)
            // A tap on autosens tells how it is made
            LegendItem(
                text = stringResource(UiStrings.chip_details_name_value, stringResource(UiStrings.chip_details_autosens), resultLabel),
                color = marker,
                style = SwatchStyle.LINE,
                fontWeight = FontWeight.SemiBold,
                onClick = { showResult = true },
                onClickLabel = stringResource(UiStrings.chip_details_what_is, stringResource(UiStrings.chip_details_autosens))
            )
        }
    }
    if (showLimits) InfoDialog(stringResource(UiStrings.chip_details_limits), onDismiss = { showLimits = false }) {
        EquationNote(stringResource(UiStrings.chip_details_autosens_limits, limits.minLabel, limits.maxLabel))
    }
    if (showResult) InfoDialog(stringResource(UiStrings.chip_details_autosens), onDismiss = { showResult = false }) {
        EquationNote(stringResource(UiStrings.chip_details_min_8h_24h))
    }
}

/**
 * How many hours of deviations each period had: the real values solid, the zeros oref1 added light, on one
 * 0..24 h scale with a dashed line where full autosens starts. Under it the "too little data" note.
 */
@Composable
private fun DataUsedPart(data: AutosensDataUsed, note: String) {
    val color = AapsTheme.elementColors.autosens
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(
            stringResource(UiStrings.chip_details_data_used),
            color,
            unit = stringResource(UiStrings.chip_details_data_used_unit),
            info = stringResource(UiStrings.chip_details_data_used_info)
        )
        // The 4 h line white so it is seen on the pink bars, its label under it; below 4 h a soft band from 1 h to 4 h
        StackedBarRows(
            limitFraction = data.fullAt,
            limitColor = MaterialTheme.colorScheme.onSurface,
            limitLabel = data.fullLabel,
            ramp = if (data.usedFull) null else data.startAt to data.fullAt,
            rampColor = color
        ) {
            listOf(UiStrings.chip_details_8h to data.period8h, UiStrings.chip_details_24h to data.period24h).forEach { (label, bar) ->
                BarRow(
                    label = stringResource(label),
                    value = bar.hours,
                    segments = listOf(TrackSegment(0f, bar.data, color), TrackSegment(bar.data, bar.total, color, style = SegmentStyle.LIGHT))
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            LegendItem(stringResource(UiStrings.chip_details_data), color, SwatchStyle.BOX)
            if (data.padded) LegendItem(stringResource(UiStrings.chip_details_added_zeros), color, SwatchStyle.LIGHT_BOX)
        }
        when {
            data.used.isEmpty() -> if (note.isNotEmpty()) EquationNote(note)
            data.usedFull       -> EquationNote(stringResource(UiStrings.chip_details_ratio_used, data.used))
            // ( 3.5 h − 1 h ) ÷ 3 h = 83 %
            else                -> EquationRow(compact = true) {
                EquationOp(Op.OPEN)
                EquationTerm(data.usedHours, stringResource(UiStrings.chip_details_data), color)
                EquationOp(Op.MINUS)
                EquationTerm(data.startLabel, "")
                EquationOp(Op.CLOSE)
                EquationOp(Op.DIVIDE)
                EquationTerm(data.spanLabel, "")
                EquationOp(Op.EQUALS)
                EquationTerm(data.used, stringResource(UiStrings.chip_details_ratio_used_label), color, result = true)
            }
        }
    }
}

/** How dynamic ISF makes the ratio the algorithm uses. */
@Composable
private fun TddPart(tdd: AutosensTdd) {
    val insulin = AapsTheme.elementColors.insulin
    val carbs = AapsTheme.elementColors.carbs
    val autosens = AapsTheme.elementColors.autosens
    val last24h = stringResource(UiStrings.chip_details_last_24h)
    val avg7d = stringResource(UiStrings.chip_details_7d_avg)
    var showDamping by remember { mutableStateOf(false) }
    val carbsUsed = tdd.carbsRatio.isNotEmpty()
    // ( carbs ratio − 1 ) × 0.6 + 1: the carbs change the ratio less than the insulin does
    if (showDamping) InfoDialog(stringResource(UiStrings.chip_details_carbs_damped_how), onDismiss = { showDamping = false }) {
        EquationBox {
            EquationRow(compact = true) {
                EquationOp(Op.OPEN)
                EquationTerm(tdd.carbsRatio, stringResource(InterfacesStrings.carbs), carbs)
                EquationOp(Op.CARBS_DAMPING)
                EquationOp(Op.EQUALS)
                EquationTerm(tdd.carbsFactor, stringResource(UiStrings.chip_details_carbs_damped), carbs, result = true)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        SectionHeader(stringResource(CoreUiStrings.insulin_label), insulin, value = stringResource(UiStrings.chip_details_ratio, tdd.insulinRatio))
        BarRow(last24h, tdd.insulinLast24h, insulin)
        BarRow(avg7d, tdd.insulin7dAvg, insulin)
        if (tdd.insulinNote.isNotEmpty()) EquationNote(tdd.insulinNote)
    }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        SectionHeader(
            stringResource(InterfacesStrings.carbs),
            carbs,
            value = if (tdd.carbsRatio.isEmpty()) "" else stringResource(UiStrings.chip_details_ratio, tdd.carbsRatio)
        )
        // Carbs the sum does not use: grey bars and one line why
        val carbsBars = if (carbsUsed) carbs else notUsedColor()
        BarRow(last24h, tdd.carbsLast24h, carbsBars)
        BarRow(avg7d, tdd.carbs7dAvg, carbsBars)
        if (tdd.carbsNote.isNotEmpty()) EquationNote(tdd.carbsNote)
    }
    EquationBox {
        EquationRow {
            EquationTerm(tdd.insulinRatio, stringResource(CoreUiStrings.insulin_label), insulin)
            EquationOp(Op.DIVIDE)
            // The factor is 1.00 when the carbs are not used: nothing to explain then
            if (carbsUsed) EquationTerm(tdd.carbsFactor, stringResource(UiStrings.chip_details_carbs_damped), carbs, onClick = { showDamping = true }, onClickLabel = stringResource(UiStrings.chip_details_carbs_damped_how))
            else EquationTerm(tdd.carbsFactor, stringResource(UiStrings.chip_details_carbs_damped), notUsedColor())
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

/** One period row: `1 + median × 12 ÷ ISF ÷ max basal = ratio`. A tap on max basal tells where it comes from. */
@Composable
private fun PeriodRow(period: AutosensPeriod, medianLabel: String, ratioLabel: String, isfLabel: String, isfIsAverage: Boolean, onMaxBasalClick: () -> Unit) {
    EquationRow(dense = true) {
        EquationOp(Op.ONE_PLUS)
        EquationTerm(period.median, medianLabel)
        EquationOp(Op.TIMES_12)
        EquationOp(Op.DIVIDE)
        IsfTerm(period.isf, if (isfIsAverage) IsfKind.AVERAGE else IsfKind.PROFILE, isfLabel)
        EquationOp(Op.DIVIDE)
        EquationTerm(
            value = period.maxBasal,
            label = stringResource(UiStrings.chip_details_max_basal),
            color = AapsTheme.elementColors.tempBasal,
            onClick = onMaxBasalClick,
            onClickLabel = stringResource(UiStrings.chip_details_max_basal_how)
        )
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
    // Columns (sorted) or the dots of each period on one line: the same values, two views
    var dots by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(
            stringResource(UiStrings.chip_details_deviations),
            AapsTheme.elementColors.autosens,
            unit = stringResource(UiStrings.chip_details_per_5_min, state.bgUnit),
            info = stringResource(UiStrings.chip_details_deviations_info)
        )
        if (dots && strips.xTicks.isNotEmpty()) DeviationDots(strips, description)
        else listOf(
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            if (strips.xTicks.isNotEmpty()) FilterChip(selected = dots, onClick = { dots = !dots }, label = { Text(stringResource(UiStrings.chip_details_dots)) })
            LegendItem(stringResource(UiStrings.agp_median), median, if (dots) SwatchStyle.RING else SwatchStyle.LINE)
            if (!dots) Text(
                text = stringResource(UiStrings.chip_details_lowest_to_highest),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** The deviations as dots on two lines (8 h above, 24 h below), x by value, the median as a ring, 0 as a line. */
@Composable
private fun DeviationDots(strips: DeviationStrips, description: String) {
    val dotColor = MaterialTheme.colorScheme.onSurface
    val median = AapsTheme.elementColors.autosens
    val zero = MaterialTheme.colorScheme.onSurfaceVariant
    val dotLine = remember(dotColor) { createPredictionLine(dotColor.copy(alpha = DOT_ALPHA)) }
    DetailsChart(
        series = listOf(
            ChartSeries(strips.dots8h.map { ChartPoint(it, ROW_8H) }, dotLine),
            ChartSeries(strips.dots24h.map { ChartPoint(it, ROW_24H) }, dotLine)
        ),
        xTicks = strips.xTicks,
        yTicks = listOf(ScaleTick(ROW_8H, stringResource(UiStrings.chip_details_8h)), ScaleTick(ROW_24H, stringResource(UiStrings.chip_details_24h))),
        description = description,
        vLines = listOf(ChartVLine(strips.zeroX, zero)),
        marks = listOf(
            ChartMark(ChartPoint(strips.median8hX, ROW_8H), median, MarkStyle.RING),
            ChartMark(ChartPoint(strips.median24hX, ROW_24H), median, MarkStyle.RING)
        ),
        height = DETAILS_CHART_HEIGHT * DEVIATION_CHART_SHARE
    )
}

@Composable
private fun RatioScaleBar(scale: RatioScale, result: String) {
    val track = MaterialTheme.colorScheme.outlineVariant
    // The same light autosens colour as the autosens limits band
    val band = AapsTheme.elementColors.autosens.copy(alpha = BAND_ALPHA)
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
