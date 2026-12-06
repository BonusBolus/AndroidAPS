package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.model.CA
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.AutosensData
import app.aaps.core.interfaces.concurrent.withLock
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.overview.graph.DeviationType
import app.aaps.core.objects.aps.IsfForCarbs
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.extensions.displayText
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Builds the COB dialog from the autosens data, the values the COB calculation stored for every 5 min
 * (`PrepareGraphDataRunner`: absorbed = max(deviation, min impact) × IC ÷ ISF for carbs).
 */
@Inject
class CobDetailsBuilder(
    private val iobCobCalculator: IobCobCalculator,
    private val profileFunction: ProfileFunction,
    private val persistenceLayer: PersistenceLayer,
    private val source: ChipDetailsSource
) {

    suspend fun build(): CobDetailsUiState {
        val ads = iobCobCalculator.ads
        val table = ads.dataLock.withLock {
            val t = ads.autosensDataTable
            (0 until t.size()).map { t.valueAt(it) }
        }
        val cobText = iobCobCalculator.getCobInfo("CobDetails").displayText(source.rh, source.decimalFormatter)
            ?: source.rh.gs(CoreUiStrings.value_unavailable_short)
        val ic = table.lastOrNull()?.let { profileFunction.getProfile()?.getIc(it.time) }
        val now = source.dateUtil.now()
        // The ISF of the COB calculation is the average ISF, or the profile ISF when there is none
        val isfIsAverage = IsfForCarbs.load(persistenceLayer, now, now).averageMgdl(now) != null
        // The entries the active carbs come from, and the parts of extended carbs that are still to come
        // (the "(…)" of the COB chip, `IobCobCalculatorPlugin.getCobInfo`), so one extended entry is one bar
        // From earlier than the first active part: an extended entry whose first parts are absorbed starts before it
        val firstActive = table.lastOrNull()?.activeCarbsList?.minOfOrNull { it.time } ?: now
        val entries = persistenceLayer.getCarbsFromTimeNotExpanded(firstActive - T.hours(MAX_EXTENDED_HOURS).msecs(), true)
        val future = persistenceLayer.getCarbsFromTimeExpanded(now + 1, true)
        return build(table, cobText, ic, now, isfIsAverage, entries, future)
    }

    /**
     * @param table the autosens data, oldest first; @param ic the IC at the newest data in g/U
     * @param entries the carb entries (not split) the active carbs come from
     * @param future the parts of split (extended) carbs that start after now
     */
    internal fun build(
        table: List<AutosensData>,
        cobText: String,
        ic: Double?,
        now: Long,
        isfIsAverage: Boolean = true,
        entries: List<CA> = emptyList(),
        future: List<CA> = emptyList()
    ): CobDetailsUiState {
        val rh = source.rh
        val df = source.decimalFormatter
        val last = table.lastOrNull()
        val meals = meals(last?.activeCarbsList.orEmpty(), entries, future)
        val rateNow = (last?.this5MinAbsorption ?: 0.0) * 12
        // Old data: say when it is from instead of "now"
        val stale = last != null && now - last.time > STALE_MS
        val lines = buildList {
            add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(InterfacesStrings.carbs), rh.gs(InterfacesStrings.format_carbs, meals.sumOf { it.carbs }.roundToInt()))))
            add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.cob), cobText), LineEmphasis.VALUE))
            if (last == null) add(source.noDataLine())
            else {
                if (stale) add(DialogLine(rh.gs(UiStrings.chip_details_absorption_at, source.dateUtil.timeString(last.time), df.to0Decimal(rateNow))))
                else add(DialogLine(rh.gs(UiStrings.chip_details_absorption_now, df.to0Decimal(rateNow))))
                // The lowest absorption the calculation uses, as a BG rise per 5 min. It is stored only while
                // carbs were absorbing (COB before > 0): 0 is "not used", not the setting.
                if (last.usedMinCarbsImpact > 0.0) {
                    val minImpact = rh.gs(CoreUiStrings.value_with_unit, source.deviation(last.usedMinCarbsImpact), rh.gs(UiStrings.chip_details_per_5_min, source.bgUnit))
                    // A tap shows the lowest absorption it gives: setting × 12 × IC ÷ ISF in g/h
                    val info = ic?.takeIf { last.sens > 0.0 }?.let {
                        rh.gs(
                            UiStrings.chip_details_min_carb_impact_info,
                            source.deviation(last.usedMinCarbsImpact),
                            df.to1Decimal(it),
                            source.bg(last.sens),
                            df.to0Decimal(last.usedMinCarbsImpact * 12 * it / last.sens)
                        )
                    }.orEmpty()
                    add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(UiStrings.chip_details_min_carb_impact), minImpact), info = info))
                }
            }
            if (source.isClient) add(DialogLine(rh.gs(UiStrings.chip_details_client_cob)))
        }
        if (last == null || meals.isEmpty() || ic == null) return empty(lines, cobText)

        val first = meals.first().time
        val points = table.filter { it.time >= first }
        if (points.size < 2) return empty(lines, cobText)
        val start = points.first().time.toDouble()
        val end = points.last().time.toDouble()
        val minImpact = last.usedMinCarbsImpact
        // Right scale: deviation and BGI per 5 min, in the BG unit
        // BGI as the overview draws it next to the deviations: −bgi, so a falling BG from insulin is above 0 (bgiCompose)
        val devValues = points.map { source.bgValue(it.deviation) } + points.map { source.bgValue(-it.bgi) } + 0.0
        val (devRange, devTicks) = niceRange(devValues.min(), devValues.max(), 3)
        fun devY(mgdl: Double) = fraction(source.bgValue(mgdl), devRange.start, devRange.endInclusive)
        val zeroY = devY(0.0)
        // Left scale: carb absorption in g/h, from the same 0 height up to the top
        val rates = points.map { it.this5MinAbsorption * 12 }
        // The lowest absorption the calculation uses, in g/h: min carb impact × 12 × IC ÷ ISF
        val minRate = if (last.sens > 0.0 && minImpact > 0.0) minImpact * 12 * ic / last.sens else null
        val (absRange, absTicks) = niceRange(0.0, maxOf(rates.max(), minRate ?: 0.0).coerceAtLeast(1.0), 3)
        val (cobRange, cobTicks) = niceRange(0.0, points.maxOf { it.cob }.coerceAtLeast(1.0), 2)
        fun absY(rate: Double) = zeroY + (1f - zeroY) * fraction(rate, 0.0, absRange.endInclusive)
        val largest = meals.maxOf { it.carbs + it.future }.takeIf { it > 0.0 } ?: 1.0
        val format: (Double) -> String = { if (source.isMmol) df.to1Decimal(it) else df.to0Decimal(it) }
        val chart = CobChart(
            points = points.map {
                CobPoint(
                    x = fraction(it.time.toDouble(), start, end),
                    deviationY = devY(it.deviation),
                    type = deviationType(it),
                    minUsed = it.failOverToMinAbsorptionRate,
                    absorptionY = absY(it.this5MinAbsorption * 12),
                    bgiY = devY(-it.bgi)
                )
            },
            zeroY = zeroY,
            mealX = meals.map { fraction(it.time.toDouble(), start, end) },
            xTicks = source.timeTicks(points.first().time, points.last().time, if (stale) now else points.last().time, 1),
            deviationTicks = source.valueTicks(devTicks, devRange.start, devRange.endInclusive, format),
            absorptionTicks = absTicks.filter { it >= 0.0 }.map { ScaleTick(absY(it), df.to0Decimal(it)) },
            minAbsorptionY = minRate?.let { absY(it) },
            cob = points.map { ChartPoint(fraction(it.time.toDouble(), start, end), fraction(it.cob, 0.0, cobRange.endInclusive)) },
            cobTicks = source.valueTicks(cobTicks, 0.0, cobRange.endInclusive) { df.to0Decimal(it) }
        )
        val slowCount = points.count { it.failOverToMinAbsorptionRate }
        val slowShare = slowCount.toDouble() / points.size
        val per5min = df.to1Decimal(last.this5MinAbsorption)
        val rate = df.to0Decimal(rateNow)
        val shownPer5 = max(source.deviationRounded(last.deviation), source.deviationRounded(minImpact)) * round(ic, 1) / source.bgRounded(last.sens)
        return CobDetailsUiState(
            lines = lines,
            cob = cobText,
            meals = meals.map {
                CobMeal(
                    absorbed = ((it.carbs - it.remaining) / largest).toFloat().coerceIn(0f, 1f),
                    remaining = (it.remaining / largest).toFloat().coerceIn(0f, 1f),
                    future = (it.future / largest).toFloat().coerceIn(0f, 1f),
                    text = if (it.future > 0.0) rh.gs(UiStrings.chip_details_meal_cob_future, it.remaining.roundToInt(), it.carbs.roundToInt(), it.future.roundToInt())
                    else rh.gs(UiStrings.chip_details_meal_cob, it.remaining.roundToInt(), it.carbs.roundToInt())
                )
            },
            bgUnit = source.bgUnit,
            chart = chart,
            hours = hours(points),
            slowShare = BarValue(rh.gs(CoreUiStrings.units_format_percent, (slowShare * 100).roundToInt()), slowShare.toFloat()),
            deviation = source.deviation(last.deviation),
            minDeviation = source.deviation(minImpact),
            ic = df.to1Decimal(ic),
            isf = source.bg(last.sens),
            per5min = per5min,
            rate = rate,
            approx = df.to1Decimal(shownPer5) != per5min || df.to0Decimal(round(last.this5MinAbsorption, 1) * 12) != rate,
            isfIsAverage = isfIsAverage,
            // Carbs just entered: the newest 5 min absorbed nothing, the sum would show what was not absorbed
            notYet = last.this5MinAbsorption <= 0.0
        )
    }

    /** One carb entry with its parts that started ([carbs], [remaining]) and its parts still to come ([future]). */
    internal data class Meal(val time: Long, val carbs: Double, val remaining: Double, val future: Double)

    /**
     * The meals, oldest first. An extended entry is split into parts every 15 min (`AppRepository.expandCarbs`);
     * its started parts are in [active], its parts after now in [future]. They are put back together into one
     * meal, so its future part moves into the started part as time goes on, e.g. 50(10) → 52(8). Every other
     * active carb is its own meal.
     */
    internal fun meals(active: List<AutosensData.CarbsInPast>, entries: List<CA>, future: List<CA>): List<Meal> {
        val extended = entries.filter { it.duration > 0L }
        fun entryOf(time: Long) = extended.firstOrNull { time >= it.timestamp && time < it.timestamp + it.duration }
        val fromEntries = extended.mapNotNull { entry ->
            val parts = active.filter { entryOf(it.time) == entry }
            val toCome = future.filter { entryOf(it.timestamp) == entry }.sumOf { it.amount }
            if (parts.isEmpty()) null
            else Meal(parts.minOf { it.time }, parts.sumOf { it.carbs }, parts.sumOf { it.remaining }, toCome)
        }
        val single = active.filter { entryOf(it.time) == null }.map { Meal(it.time, it.carbs, it.remaining, 0.0) }
        return (fromEntries + single).sortedBy { it.time }
    }

    /**
     * The absorption per hour, oldest first, counted back from the newest data: the average of its 5-min
     * values × 12. The minimum is what the same hour would have absorbed at the min carb impact alone:
     * absorbed × min impact ÷ max(deviation, min impact) for each 5 min, because absorbed = that max × IC ÷ ISF.
     */
    internal fun hours(points: List<AutosensData>): List<CobHour> {
        val newest = points.lastOrNull()?.time ?: return emptyList()
        val hour = T.hours(1).msecs()
        val buckets = (0 until MAX_HOURS).mapNotNull { k ->
            val from = newest - (k + 1) * hour
            val inHour = points.filter { it.time > from && it.time <= newest - k * hour }
            if (inHour.isEmpty()) null else from to inHour
        }.reversed()
        if (buckets.isEmpty()) return emptyList()
        fun minPer5(d: AutosensData): Double {
            val used = max(d.deviation, d.usedMinCarbsImpact)
            return if (used > 0.0) d.this5MinAbsorption * d.usedMinCarbsImpact / used else 0.0
        }
        val rates = buckets.map { (_, list) -> list.map { it.this5MinAbsorption }.average() * 12 to list.map { minPer5(it) }.average() * 12 }
        val top = rates.maxOf { max(it.first, it.second) }.takeIf { it > 0.0 } ?: 1.0
        val rh = source.rh
        val df = source.decimalFormatter
        return buckets.zip(rates) { (from, _), (rate, min) ->
            CobHour(
                label = source.dateUtil.timeString(from),
                bar = BarValue(rh.gs(CoreUiStrings.value_with_unit, df.to0Decimal(rate), rh.gs(UiStrings.chip_details_grams_per_hour)), fraction(rate, 0.0, top)),
                minFraction = if (min > 0.0) fraction(min, 0.0, top) else null
            )
        }
    }

    /** The colour class of a deviation column, as `PrepareGraphDataRunner` gives it to the overview deviation graph. */
    private fun deviationType(d: AutosensData): DeviationType = when {
        d.type == "uam"          -> DeviationType.UAM
        d.type == "csf"          -> DeviationType.CSF
        d.pastSensitivity == "C" -> DeviationType.CSF
        d.pastSensitivity == "+" -> DeviationType.POSITIVE
        d.pastSensitivity == "-" -> DeviationType.NEGATIVE
        else                     -> DeviationType.EQUAL
    }

    companion object {

        /** Autosens data older than this is shown with its time, not as "now". */
        private const val STALE_MS = 10 * 60_000L

        /** The absorption bars show at most this many hours. */
        private const val MAX_HOURS = 8

        /** An extended carb entry can start this many hours before its first active part. */
        private const val MAX_EXTENDED_HOURS = 12L
    }

    /** No active meal: only the lines. */
    private fun empty(lines: List<DialogLine>, cobText: String) = CobDetailsUiState(
        lines = lines,
        cob = cobText,
        meals = emptyList(),
        bgUnit = source.bgUnit,
        chart = CobChart(emptyList(), 0f, emptyList(), emptyList(), emptyList(), emptyList()),
        deviation = "",
        minDeviation = "",
        ic = "",
        isf = "",
        per5min = "",
        rate = ""
    )
}
