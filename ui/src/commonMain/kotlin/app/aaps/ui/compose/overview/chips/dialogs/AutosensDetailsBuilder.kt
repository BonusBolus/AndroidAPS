package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.time.T
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.AutosensData
import app.aaps.core.interfaces.aps.AutosensResult
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.aps.RtDetails
import app.aaps.core.interfaces.aps.Sensitivity
import app.aaps.core.interfaces.concurrent.withLock
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.BooleanNonKey
import app.aaps.core.keys.DoubleKey
import app.aaps.core.objects.aps.IsfForCarbs
import app.aaps.ui.UiStrings
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.ui.CoreUiStrings
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Builds the autosens dialog. The oref1 part comes from the newest autosens result (the values the
 * sensitivity plugin stored); the dynamic ISF part from the loop result ([RtDetails]).
 */
@Inject
class AutosensDetailsBuilder(
    private val iobCobCalculator: IobCobCalculator,
    private val persistenceLayer: PersistenceLayer,
    private val preferences: Preferences,
    private val dateUtil: DateUtil,
    private val aapsLogger: AAPSLogger,
    private val source: ChipDetailsSource
) {

    suspend fun build(): AutosensDetailsUiState {
        val now = dateUtil.now()
        val ads = iobCobCalculator.ads
        val last = ads.getLastAutosensData("AutosensDetails", aapsLogger, dateUtil)
        val rt = source.lastRt()
        val algorithmRatio = rt?.sensitivityRatio?.takeIf { it > 0.0 }
        val ratioSource = currentRatioSource()
        val lines = buildList {
            // Where the algorithm ratio comes from: in a popup on the autosens line
            val note = sourceNote(ratioSource)
            last?.let { add(DialogLine(source.rh.gs(CoreUiStrings.autosens_long, it.autosensResult.ratio * 100), info = note.orEmpty())) }
            algorithmRatio?.let { add(DialogLine(source.rh.gs(CoreUiStrings.algorithm_long, it * 100), LineEmphasis.VALUE)) }
            if (last == null) note?.let { add(DialogLine(it)) }
            if (source.isClient) add(DialogLine(source.rh.gs(UiStrings.chip_details_client_autosens)))
            if (isEmpty()) add(source.noDataLine())
        }
        // The ISF of the autosens result: the average ISF at the time it was made
        val at = last?.time ?: now
        val isfIsAverage = IsfForCarbs.load(persistenceLayer, at, at).averageMgdl(at) != null
        val autosensHistory = ads.dataLock.withLock {
            val table = ads.autosensDataTable
            (0 until table.size()).map { table.valueAt(it) }.filter { it.time > now - T.hours(24).msecs() }.map { it.time to it.autosensResult.ratio }
        }
        val results = persistenceLayer.getApsResults(now - T.hours(24).msecs(), now)
            .mapNotNull { r -> (r.rawData() as? RT)?.sensitivityRatio?.takeIf { it > 0.0 }?.let { r.date to it } }
        return AutosensDetailsUiState(
            lines = lines,
            // A client gets no 8 h / 24 h values from the main phone: that part is not shown there
            calc = if (source.isClient) null else last?.let { calc(it, isfIsAverage) },
            tdd = if (rt?.runningDynamicIsf == true && algorithmRatio != null) rt.details?.let { tdd(it, algorithmRatio) } else null,
            history = history(autosensHistory, results, now, showBand = ratioSource == RatioSource.AUTOSENS),
            // UNKNOWN or no run: not faded, there is nothing that says it was not used
            calcNotUsed = ratioSource != null && ratioSource != RatioSource.AUTOSENS && ratioSource != RatioSource.UNKNOWN,
            notUsedNote = sourceNote(ratioSource).orEmpty()
        )
    }

    /** Where the algorithm ratio comes from. */
    enum class RatioSource { AUTOSENS, TDD, DYN_NO_ADJUST, AUTOSENS_OFF, TEMP_TARGET, UNKNOWN }

    /** Where the ratio of the newest loop run comes from. Null when there is no run. */
    fun currentRatioSource(): RatioSource? {
        val rt = source.lastRt() ?: return null
        val request = source.lastRequest()
        // Whether the algorithm read autosens at all: the plugins write this text when autosens is off
        val autosensUsed =
            if (source.isClient) preferences.get(BooleanNonKey.AutosensUsedOnMainPhone)
            else request?.autosensResult?.let { it.sensResult != AUTOSENS_DISABLED }
        return ratioSource(rt, autosensUsed, request?.autosensResult?.ratio)
    }

    /**
     * @param autosensUsed whether the algorithm read autosens, null when not known
     * @param autosensRatio the autosens ratio the algorithm got (master only), to see whether a temp target replaced it
     */
    internal fun ratioSource(rt: RT, autosensUsed: Boolean?, autosensRatio: Double?): RatioSource {
        val df = source.decimalFormatter
        return when {
            rt.runningDynamicIsf -> when (rt.details?.adjustSensitivity) {
                true  -> RatioSource.TDD
                false -> RatioSource.DYN_NO_ADJUST
                null  -> RatioSource.UNKNOWN
            }
            // A temp target ratio replaces the ratio the algorithm got, also when autosens is off (then 1.00)
            autosensRatio != null && rt.sensitivityRatio != null && df.to2Decimal(autosensRatio) != df.to2Decimal(rt.sensitivityRatio ?: 1.0) -> RatioSource.TEMP_TARGET
            autosensUsed == false -> RatioSource.AUTOSENS_OFF
            autosensUsed == null  -> RatioSource.UNKNOWN
            else                  -> RatioSource.AUTOSENS
        }
    }

    private fun sourceNote(ratioSource: RatioSource?): String? = when (ratioSource) {
        RatioSource.TDD           -> source.rh.gs(UiStrings.chip_details_source_tdd)
        RatioSource.DYN_NO_ADJUST -> source.rh.gs(UiStrings.chip_details_source_dyn_no_adjust)
        RatioSource.AUTOSENS_OFF  -> source.rh.gs(UiStrings.chip_details_source_autosens_off)
        RatioSource.TEMP_TARGET   -> source.rh.gs(UiStrings.chip_details_source_temp_target)
        else                      -> null
    }

    private val autosensMin get() = preferences.get(DoubleKey.AutosensMin)
    private val autosensMax get() = preferences.get(DoubleKey.AutosensMax)

    /** The oref1 sums. Null when the result is not from oref1 (no medians stored). */
    internal fun calc(data: AutosensData, isfIsAverage: Boolean = true): AutosensCalc? {
        val result = data.autosensResult
        val median8h = result.median8h ?: return null
        val median24h = result.median24h ?: return null
        val ratio8h = result.ratio8h ?: return null
        val ratio24h = result.ratio24h ?: return null
        val sens = result.sensUsed?.takeIf { it > 0.0 } ?: return null
        val maxDailyBasal = result.maxDailyBasal?.takeIf { it > 0.0 } ?: return null
        val df = source.decimalFormatter
        fun period(median: Double, ratio: Double): AutosensPeriod {
            // `1 + median × 12 ÷ ISF ÷ max basal` with the numbers as they are shown
            val shown = 1 + source.deviationRounded(median) * 12 / source.bgRounded(sens) / round(maxDailyBasal, 2)
            return AutosensPeriod(
                median = source.deviation(median),
                isf = source.bg(sens),
                maxBasal = df.to2Decimal(maxDailyBasal),
                ratio = df.to2Decimal(ratio),
                approx = df.to2Decimal(shown) != df.to2Decimal(ratio)
            )
        }
        val ratioText = df.to2Decimal(result.ratio)
        // SensitivityOref1Plugin takes the 8 h ratio only when it is lower (raw values, a tie takes 24 h); hoursUsed says which
        val used8h = result.hoursUsed?.let { it == 8 } ?: (ratio8h < ratio24h)
        val picked = if (used8h) ratio8h else ratio24h
        // fillResult: clamp to the limits, then use only a part of it with too little data, then round to 0.01
        val clamped = min(max(picked, autosensMin), autosensMax)
        val factor = result.dataFactor ?: 1.0
        val shown = if (factor < 1.0) factor * (round(clamped, 2) - 1) + 1 else clamped
        return AutosensCalc(
            autosensValue = source.rh.gs(CoreUiStrings.units_format_percent, (result.ratio * 100).roundToInt()),
            bgUnit = source.bgUnit,
            deviations = strips(result),
            // min() of the two rounded ratios: a tie uses both
            period8h = period(median8h, ratio8h).copy(used = used8h),
            period24h = period(median24h, ratio24h).copy(used = !used8h),
            autosensRatio = ratioText,
            minLabel = df.to2Decimal(autosensMin),
            maxLabel = df.to2Decimal(autosensMax),
            // Only rounding: the clamp and the data part are shown as their own steps
            approx = df.to2Decimal(shown) != ratioText,
            picked = df.to2Decimal(picked),
            clamped = df.to2Decimal(clamped),
            clampedBy = when {
                picked < autosensMin -> df.to2Decimal(autosensMin)
                picked > autosensMax -> df.to2Decimal(autosensMax)
                else                 -> ""
            },
            clampedAtMin = picked < autosensMin,
            dataFactor = if (factor < 1.0) df.to2Decimal(factor) else "",
            isfIsAverage = isfIsAverage,
            dataNote = result.dataFactor?.takeIf { it < 1.0 }?.let { source.rh.gs(UiStrings.chip_details_too_little_data, (it * 100).roundToInt()) }.orEmpty(),
            limits = limits(ratio8h, ratio24h, result.ratio),
            dataUsed = dataUsed(result)
        )
    }

    /** How many hours of deviations each period had, on one 0..24 h scale. Null when the values are not stored. */
    private fun dataUsed(result: AutosensResult): AutosensDataUsed? {
        val size8h = result.deviations8h?.size ?: return null
        val size24h = result.deviations24h?.size ?: return null
        fun bar(size: Int, window: Int) = AutosensDataBar(
            data = realValues(size, window) / VALUES_24H.toFloat(),
            total = size / VALUES_24H.toFloat(),
            hours = source.rh.gs(UiStrings.chip_details_hours_value, source.decimalFormatter.to1Decimal(size / VALUES_PER_HOUR))
        )
        val factor = result.dataFactor
        val span = Sensitivity.MIN_HOURS_FULL_AUTOSENS - Sensitivity.MIN_HOURS
        fun hours(h: Double) = source.rh.gs(UiStrings.chip_details_hours_value, if (h % 1.0 == 0.0) source.decimalFormatter.to0Decimal(h) else source.decimalFormatter.to1Decimal(h))
        val period8h = bar(size8h, VALUES_8H)
        val period24h = bar(size24h, VALUES_24H)
        return AutosensDataUsed(
            period8h = period8h,
            period24h = period24h,
            fullAt = (Sensitivity.MIN_HOURS_FULL_AUTOSENS / 24.0).toFloat(),
            fullLabel = source.rh.gs(UiStrings.chip_details_hours_value, source.decimalFormatter.to0Decimal(Sensitivity.MIN_HOURS_FULL_AUTOSENS)),
            padded = period8h.total > period8h.data || period24h.total > period24h.data,
            startAt = (Sensitivity.MIN_HOURS / 24.0).toFloat(),
            // fillResult: used = ( min( max( 1 h , hours ) , 4 h ) − 1 h ) ÷ 3 h, so the hours come back from it
            used = factor?.let { source.rh.gs(CoreUiStrings.units_format_percent, (it * 100).roundToInt()) }.orEmpty(),
            usedFull = factor == null || factor >= 1.0,
            usedHours = factor?.let { hours(Sensitivity.MIN_HOURS + it * span) }.orEmpty(),
            startLabel = hours(Sensitivity.MIN_HOURS),
            spanLabel = hours(span)
        )
    }

    /** `min( 8 h , 24 h )` held to autosens min..max, on one ratio scale. */
    private fun limits(ratio8h: Double, ratio24h: Double, result: Double): AutosensLimits {
        val df = source.decimalFormatter
        val (lo, hi) = ratioRange(listOf(ratio8h, ratio24h, result, autosensMin, autosensMax))
        return AutosensLimits(
            ratio8h = fraction(ratio8h, lo, hi),
            ratio24h = fraction(ratio24h, lo, hi),
            result = fraction(result, lo, hi),
            bandStart = fraction(autosensMin, lo, hi),
            bandEnd = fraction(autosensMax, lo, hi),
            one = fraction(1.0, lo, hi),
            ratio8hLabel = df.to2Decimal(ratio8h),
            ratio24hLabel = df.to2Decimal(ratio24h),
            resultLabel = df.to2Decimal(result),
            minLabel = df.to2Decimal(autosensMin),
            maxLabel = df.to2Decimal(autosensMax),
            oneLabel = df.to2Decimal(1.0)
        )
    }

    /**
     * The deviations of both periods as columns, lowest to highest: oref1 stores them sorted, without their
     * times, so they cannot be drawn over time. The middle column is the median. Both charts share one scale.
     */
    private fun strips(result: AutosensResult): DeviationStrips {
        val values8h = result.deviations8h?.map { source.bgValue(it) }?.sorted() ?: emptyList()
        val values24h = result.deviations24h?.map { source.bgValue(it) }?.sorted() ?: emptyList()
        val all = values8h + values24h + 0.0
        val (range, ticks) = niceRange(all.min(), all.max().let { if (it <= all.min()) all.min() + 1.0 else it }, 2)
        val lo = range.start
        val hi = range.endInclusive
        val zeroY = fraction(0.0, lo, hi)
        val df = source.decimalFormatter
        fun columns(values: List<Double>, median: Double?): DeviationColumns {
            fun x(i: Int) = if (values.size < 2) 0.5f else i / (values.size - 1f)
            return DeviationColumns(
                positive = values.mapIndexed { i, v -> ChartPoint(x(i), if (v > 0.0) fraction(v, lo, hi) else zeroY) },
                negative = values.mapIndexed { i, v -> ChartPoint(x(i), if (v < 0.0) fraction(v, lo, hi) else zeroY) },
                medianY = fraction(source.bgValue(median ?: 0.0), lo, hi)
            )
        }
        val format: (Double) -> String = { if (source.isMmol) df.to1Decimal(it) else df.to0Decimal(it) }
        return DeviationStrips(
            period8h = columns(values8h, result.median8h),
            period24h = columns(values24h, result.median24h),
            zeroY = zeroY,
            yTicks = source.valueTicks(ticks, lo, hi, format),
            // The same values as dots on one line per period: x is the deviation
            dots8h = values8h.map { fraction(it, lo, hi) },
            dots24h = values24h.map { fraction(it, lo, hi) },
            median8hX = fraction(source.bgValue(result.median8h ?: 0.0), lo, hi),
            median24hX = fraction(source.bgValue(result.median24h ?: 0.0), lo, hi),
            zeroX = zeroY,
            xTicks = source.valueTicks(ticks, lo, hi, format)
        )
    }

    /**
     * The dynamic ISF ratio: `OpenAPSSMBPlugin.DynIsfResult.autosensResult`, worked out again from the stored
     * inputs only to show it. Shown only when that gives the ratio the algorithm used: a ratio from elsewhere
     * (a temp target) must not be explained with this sum.
     */
    internal fun tdd(d: RtDetails, algorithmRatio: Double): AutosensTdd? {
        if (d.adjustSensitivity != true) return null
        val last24h = d.tddLast24H ?: return null
        val week = d.tdd7D ?: return null
        val carbs24h = d.carbsLast24H ?: return null
        val carbs7d = d.carbs7D ?: return null
        val df = source.decimalFormatter
        val insulinUsed = last24h > 0.0 && week > 0.0
        val tddRatio = if (insulinUsed) last24h / week else 1.0
        val carbsUsed = carbs24h != 0.0 && carbs7d != 0.0 && d.carbs7DAllDaysHaveCarbs == true
        val carbsRatio = if (carbsUsed) carbs24h / carbs7d else 1.0
        val carbsFactor = if (carbsUsed) ((carbsRatio - 1.0) * 0.6) + 1.0 else 1.0
        if (df.to2Decimal(tddRatio / carbsFactor) != df.to2Decimal(algorithmRatio)) return null
        val rh = source.rh
        val insulinLargest = max(last24h, week).takeIf { it > 0.0 } ?: 1.0
        val carbsLargest = max(carbs24h, carbs7d).takeIf { it > 0.0 } ?: 1.0
        fun units(u: Double) = rh.gs(CoreUiStrings.value_with_unit, df.to1Decimal(u), rh.gs(CoreUiStrings.insulin_unit_shortname))
        fun grams(g: Double) = rh.gs(InterfacesStrings.format_carbs, g.roundToInt())
        val (low, high) = ratioRange(listOf(algorithmRatio, tddRatio))
        // No band: the dynamic ISF ratio is not held to the autosens min and max
        val scale = RatioScale(
            bandStart = null,
            bandEnd = null,
            one = fraction(1.0, low, high),
            result = fraction(algorithmRatio, low, high),
            minLabel = df.to2Decimal(low),
            maxLabel = df.to2Decimal(high),
            oneLabel = df.to2Decimal(1.0)
        )
        val shown = round(tddRatio, 2) / round(carbsFactor, 2)
        return AutosensTdd(
            insulinRatio = df.to2Decimal(tddRatio),
            insulinLast24h = BarValue(units(last24h), (last24h / insulinLargest).toFloat()),
            insulin7dAvg = BarValue(units(week), (week / insulinLargest).toFloat()),
            carbsRatio = if (carbsUsed) df.to2Decimal(carbsRatio) else "",
            carbsLast24h = BarValue(grams(carbs24h), (carbs24h / carbsLargest).toFloat()),
            carbs7dAvg = BarValue(grams(carbs7d), (carbs7d / carbsLargest).toFloat()),
            carbsFactor = df.to2Decimal(carbsFactor),
            insulinNote = if (insulinUsed) "" else rh.gs(UiStrings.chip_details_tdd_insulin_not_used),
            carbsNote = when {
                carbsUsed                              -> ""
                d.carbs7DAllDaysHaveCarbs != true      -> rh.gs(UiStrings.chip_details_tdd_carbs_not_all_days)
                else                                   -> rh.gs(UiStrings.chip_details_tdd_carbs_zero)
            },
            algorithmRatio = df.to2Decimal(algorithmRatio),
            algorithmPercent = source.rh.gs(CoreUiStrings.units_format_percent, (algorithmRatio * 100).roundToInt()),
            scale = scale,
            approx = df.to2Decimal(shown) != df.to2Decimal(algorithmRatio)
        )
    }

    /** Autosens (from the autosens data) and the algorithm ratio (from the stored loop results) of the last 24 h. */
    internal fun history(autosens: List<Pair<Long, Double>>, algorithm: List<Pair<Long, Double>>, now: Long, showBand: Boolean = true): RatioHistory? {
        if (autosens.size < 2 && algorithm.size < 2) return null
        val start = now - T.hours(24).msecs()
        val values = autosens.map { it.second } + algorithm.map { it.second } + autosensMin + autosensMax
        val (range, ticks) = niceRange(values.min(), values.max(), 3)
        val lo = range.start
        val hi = range.endInclusive
        val df = source.decimalFormatter
        fun points(list: List<Pair<Long, Double>>) = list.map { (t, v) -> ChartPoint(fraction(t.toDouble(), start.toDouble(), now.toDouble()), fraction(v, lo, hi)) }
        return RatioHistory(
            autosens = points(autosens),
            algorithm = points(algorithm),
            bandLow = fraction(autosensMin, lo, hi),
            bandHigh = fraction(autosensMax, lo, hi),
            xTicks = source.timeTicks(start, now, now, 12),
            yTicks = source.valueTicks(ticks, lo, hi) { df.to1Decimal(it) },
            bandLowLabel = df.to2Decimal(autosensMin),
            bandHighLabel = df.to2Decimal(autosensMax),
            showBand = showBand,
            autosensNow = autosens.lastOrNull()?.let { df.to2Decimal(it.second) }.orEmpty(),
            algorithmNow = algorithm.lastOrNull()?.let { df.to2Decimal(it.second) }.orEmpty()
        )
    }

    /** A ratio scale of 0.70 to 1.20, wider only when a value is outside it. */
    private fun ratioRange(values: List<Double>): Pair<Double, Double> {
        val lo = min(SCALE_LOW, values.min() - SCALE_MARGIN)
        val hi = max(SCALE_HIGH, values.max() + SCALE_MARGIN)
        return (if (values.min() < SCALE_LOW) lo else SCALE_LOW) to (if (values.max() > SCALE_HIGH) hi else SCALE_HIGH)
    }

    companion object {

        private const val SCALE_MARGIN = 0.05
        private const val SCALE_LOW = 0.7
        private const val SCALE_HIGH = 1.2

        /** 5-min values per hour, and in the 8 h and 24 h windows of oref1 autosens. */
        private const val VALUES_PER_HOUR = 12.0
        private const val VALUES_8H = 96
        private const val VALUES_24H = 288

        /** oref1 adds at most this many zero deviations when a window is not full (90 min). */
        private const val MAX_ZEROS = 18

        /**
         * The real values in a stored deviation list of [size]: with n < [window] values `SensitivityOref1Plugin`
         * adds round((1 − n ÷ window) × 18) zeros. The largest n that gives [size] is the answer.
         */
        internal fun realValues(size: Int, window: Int): Int =
            (size downTo max(0, size - MAX_ZEROS)).firstOrNull { n ->
                n + (if (n < window) ((1 - n.toDouble() / window) * MAX_ZEROS).roundToInt() else 0) == size
            } ?: size

        /** The sensResult the APS plugins write when autosens is off. */
        private const val AUTOSENS_DISABLED = "autosens disabled"
    }
}
