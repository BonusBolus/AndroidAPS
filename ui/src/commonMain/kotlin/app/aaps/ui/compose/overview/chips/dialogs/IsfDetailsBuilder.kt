package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.time.T
import app.aaps.core.interfaces.aps.RtDetails
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.objects.aps.IsfForCarbs
import app.aaps.core.ui.CoreUiStrings
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.ln

/**
 * Builds the variable ISF dialog from what the loop run stored ([RtDetails]) and from the stored loop
 * results of the last 24 h (the average ISF, by the same rules as [IsfForCarbs]).
 */
@Inject
class IsfDetailsBuilder(
    private val persistenceLayer: PersistenceLayer,
    private val profileFunction: ProfileFunction,
    private val dateUtil: DateUtil,
    private val source: ChipDetailsSource
) {

    suspend fun build(): IsfDetailsUiState {
        val now = dateUtil.now()
        val rt = source.lastRt()
        val profile = profileFunction.getProfile()
        val isfForCarbs = IsfForCarbs.load(persistenceLayer, now, now)
        val variableSens = rt?.variable_sens?.takeIf { it > 0.0 }
        val lines = buildList {
            profile?.let { add(DialogLine(source.rh.gs(CoreUiStrings.isf_profile, source.bgValue(it.getProfileIsfMgdl())))) }
            variableSens?.let { add(DialogLine(source.rh.gs(CoreUiStrings.isf_variable, source.bgValue(it)), LineEmphasis.VARIABLE)) }
            profile?.let { add(DialogLine(source.rh.gs(CoreUiStrings.isf_for_carbs, source.bgValue(isfForCarbs.isfMgdl(it, now))), LineEmphasis.AVERAGE)) }
            if (isEmpty()) add(source.noDataLine())
        }
        val details = rt?.details
        return IsfDetailsUiState(
            lines = lines,
            bgUnit = source.bgUnit,
            dynamic = if (rt?.runningDynamicIsf == true && variableSens != null && details != null) dynamic(details, variableSens) else null,
            average = isfForCarbs.valuesMgdl(now)?.let { average(it, now) }
        )
    }

    /** The ISF sum with the inputs of `OpenAPSSMBPlugin.calculateRawDynIsf`. Null when one of them is missing. */
    internal fun dynamic(d: RtDetails, variableSensMgdl: Double): IsfDynamic? {
        val last4h = d.tddLast4H ?: return null
        val last8to4h = d.tddLast8to4H ?: return null
        val day = d.tdd1D ?: return null
        val week = d.tdd7D ?: return null
        val weighted = d.tddWeighted ?: return null
        val adjustment = d.adjustmentFactor ?: return null
        val multiplier = d.profileMultiplier ?: return null
        val divisor = d.insulinDivisor?.takeIf { it > 0 }?.toDouble() ?: return null
        val bgMgdl = d.dynIsfBg ?: return null
        val df = source.decimalFormatter
        val rh = source.rh
        // The parts as calculateRawDynIsf adds them, before the factor
        val last8h = ((1.4 * last4h) + (0.6 * last8to4h)) * 3
        val tdd = (last8h * 0.33) + (week * 0.34) + (day * 0.33)
        val factor = adjustment / 100.0 * multiplier
        val bgTerm = ln((bgMgdl / divisor) + 1)
        val k = if (source.isMmol) K_MGDL / MGDL_PER_MMOL else K_MGDL
        val isf = source.bg(variableSensMgdl)
        val shown = k / (round(tdd, 1) * round(factor, 2) * round(bgTerm, 2))
        val shownText = if (source.isMmol) df.to1Decimal(shown) else df.to0Decimal(shown)
        val largest = maxOf(last8h, day, week).takeIf { it > 0.0 } ?: 1.0
        fun units(u: Double) = rh.gs(CoreUiStrings.value_with_unit, df.to1Decimal(u), rh.gs(CoreUiStrings.insulin_unit_shortname))
        fun share(p: Int) = rh.gs(CoreUiStrings.units_format_percent, p)
        return IsfDynamic(
            tdd = units(tdd),
            tddLast8h = BarValue(units(last8h), (last8h / largest).toFloat(), share(33)),
            tdd1d = BarValue(units(day), (day / largest).toFloat(), share(33)),
            tdd7dAvg = BarValue(units(week), (week / largest).toFloat(), share(34)),
            curve = curve(weighted, divisor, bgMgdl),
            k = df.to0Decimal(k),
            tddValue = df.to1Decimal(tdd),
            factor = df.to2Decimal(factor),
            bgTerm = df.to2Decimal(bgTerm),
            isf = isf,
            bg = source.bg(bgMgdl),
            divisor = if (source.isMmol) df.to1Decimal(divisor / MGDL_PER_MMOL) else df.to0Decimal(divisor),
            approx = shownText != isf
        )
    }

    /** ISF at each BG with the TDD of this run: `1800 ÷ ( TDD × ln( BG ÷ divisor + 1 ) )`. */
    private fun curve(weightedTdd: Double, divisor: Double, bgMgdl: Double): IsfCurve {
        val bgLow = minOf(CURVE_LOW_MGDL, bgMgdl)
        val bgHigh = maxOf(CURVE_HIGH_MGDL, bgMgdl)
        fun isf(bg: Double) = K_MGDL / (weightedTdd * ln((bg / divisor) + 1))
        val bgs = (0..CURVE_POINTS).map { bgLow + (bgHigh - bgLow) * it / CURVE_POINTS }
        val (xRange, xTicks) = niceRange(source.bgValue(bgLow), source.bgValue(bgHigh), 3)
        val (yRange, yTicks) = niceRange(source.bgValue(isf(bgHigh)), source.bgValue(isf(bgLow)), 3)
        fun point(bg: Double) = ChartPoint(
            fraction(source.bgValue(bg), xRange.start, xRange.endInclusive),
            fraction(source.bgValue(isf(bg)), yRange.start, yRange.endInclusive)
        )
        val format: (Double) -> String = { if (source.isMmol) source.decimalFormatter.to1Decimal(it) else source.decimalFormatter.to0Decimal(it) }
        return IsfCurve(
            points = bgs.map { point(it) },
            current = point(bgMgdl),
            xTicks = source.valueTicks(xTicks, xRange.start, xRange.endInclusive, format),
            yTicks = source.valueTicks(yTicks, yRange.start, yRange.endInclusive, format)
        )
    }

    /** The average ISF: the values [IsfForCarbs] adds up, in the user's unit. */
    internal fun average(values: List<Pair<Long, Double>>, now: Long): IsfAverage? {
        if (values.isEmpty()) return null
        val df = source.decimalFormatter
        val start = now - T.hours(24).msecs()
        val inUnits = values.map { it.first to source.bgValue(it.second) }
        val sum = inUnits.sumOf { it.second }
        val average = sum / inUnits.size
        val (range, ticks) = niceRange(inUnits.minOf { it.second }, inUnits.maxOf { it.second }, 3)
        val format: (Double) -> String = { if (source.isMmol) df.to1Decimal(it) else df.to0Decimal(it) }
        val points = inUnits.map { (t, v) -> ChartPoint(fraction(t.toDouble(), start.toDouble(), now.toDouble()), fraction(v, range.start, range.endInclusive)) }
        return IsfAverage(
            points = points,
            averageY = fraction(average, range.start, range.endInclusive),
            current = points.last(),
            xTicks = source.timeTicks(start, now, now, 12),
            yTicks = source.valueTicks(ticks, range.start, range.endInclusive, format),
            sum = df.to0Decimal(sum),
            count = inUnits.size.toString(),
            averageIsf = format(average),
            nowIsf = format(inUnits.last().second),
            // The sum is shown without decimals: check that it still gives the shown average
            approx = format(round(sum, 0) / inUnits.size) != format(average)
        )
    }

    companion object {

        private const val K_MGDL = 1800.0
        private const val MGDL_PER_MMOL = 18.0
        private const val CURVE_LOW_MGDL = 72.0
        private const val CURVE_HIGH_MGDL = 270.0
        private const val CURVE_POINTS = 30
    }
}
