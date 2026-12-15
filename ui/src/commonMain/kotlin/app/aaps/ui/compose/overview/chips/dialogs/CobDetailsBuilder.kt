package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.model.CA
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.AutosensData
import app.aaps.core.interfaces.concurrent.withLock
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.plugin.ActivePlugin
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
import kotlin.math.abs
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
    private val activePlugin: ActivePlugin,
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
        // The IC the newest 5 min used: the profile of that time, not of now
        val ic = table.lastOrNull()?.let { profileFunction.getProfile(it.time)?.getIc(it.time) }
        val now = source.dateUtil.now()
        // The ISF of the COB calculation is the average ISF, or the profile ISF when there is none
        val isfIsAverage = IsfForCarbs.load(persistenceLayer, now, now).averageMgdl(now) != null
        // The entries the active carbs come from, and the parts of extended carbs that are still to come
        // (the "(…)" of the COB chip, `IobCobCalculatorPlugin.getCobInfo`), so one extended entry is one bar
        // From earlier than the first active part: an extended entry whose first parts are absorbed starts before it
        val firstActive = table.lastOrNull()?.activeCarbsList?.minOfOrNull { it.time } ?: now
        val entries = persistenceLayer.getCarbsFromTimeNotExpanded(firstActive - T.hours(MAX_EXTENDED_HOURS).msecs(), true)
        val future = persistenceLayer.getCarbsFromTimeExpanded(now + 1, true)
        return build(table, cobText, ic, now, isfIsAverage, entries, future, source.loopRun()?.rt?.COB, activePlugin.activeSensitivity.isMinCarbsAbsorptionDynamic)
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
        future: List<CA> = emptyList(),
        loopCob: Double? = null,
        mciDynamic: Boolean = false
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
            // What the last loop run got (meal_data.mealCOB); on a client this is the master's value
            loopCob?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(UiStrings.chip_details_cob_in_loop), rh.gs(InterfacesStrings.format_carbs, it.toInt())))) }
            if (last == null) add(source.noDataLine())
            else {
                if (stale) add(DialogLine(rh.gs(UiStrings.chip_details_absorption_at, source.dateUtil.timeString(last.time), df.to0Decimal(rateNow))))
                else add(DialogLine(rh.gs(UiStrings.chip_details_absorption_now, df.to0Decimal(rateNow))))
            }
            if (source.isClient) add(DialogLine(rh.gs(UiStrings.chip_details_client_cob)))
        }
        if (last == null || ic == null) return empty(lines, cobText)
        // A meal still in the active list with 0 g left (shown as "0 / 68 g") is absorbed too: the list keeps
        // a carb entry until its last fraction of a gram is gone
        val (open, done) = meals.partition { it.remaining >= ABSORBED_GRAMS || it.future > 0.0 }
        // The fully absorbed meals of the last hours, for the toggle "show absorbed meals"
        val absorbedMeals = done + absorbedMeals(meals, entries, now).map { it.copy(dropped = dropped(table, it)) }
        val withAbsorbed = if (absorbedMeals.isEmpty()) null else view(table, (open + absorbedMeals).sortedBy { it.time }, now, stale)
        val active = if (open.isEmpty()) null else view(table, open, now, stale)
        if (active == null && withAbsorbed == null) return empty(lines, cobText)
        val minImpact = last.usedMinCarbsImpact
        val per5min = df.to1Decimal(last.this5MinAbsorption)
        val rate = df.to0Decimal(rateNow)
        val shownPer5 = max(source.deviationRounded(last.deviation), source.deviationRounded(minImpact)) * round(ic, 1) / source.bgRounded(last.sens)
        val shown = active ?: CobView(emptyList(), emptyChart(), emptyList(), null)
        return CobDetailsUiState(
            lines = lines,
            cob = cobText,
            meals = shown.meals,
            bgUnit = source.bgUnit,
            chart = shown.chart,
            hours = shown.hours,
            slowShare = shown.slowShare,
            withAbsorbed = withAbsorbed,
            deviation = source.deviation(last.deviation),
            minDeviation = source.deviation(minImpact),
            minUsed = minImpact > last.deviation,
            // The popup of "MCI": setting × 12 × IC ÷ ISF in g/h, the lowest absorption it gives now
            minSum = if (last.sens > 0.0 && minImpact > 0.0)
                CobMinSum(source.deviation(minImpact), df.to1Decimal(ic), source.bg(last.sens), df.to0Decimal(minImpact * 12 * ic / last.sens))
            else null,
            ic = df.to1Decimal(ic),
            isf = source.bg(last.sens),
            per5min = per5min,
            rate = rate,
            approx = df.to1Decimal(shownPer5) != per5min || df.to0Decimal(round(last.this5MinAbsorption, 1) * 12) != rate,
            isfIsAverage = isfIsAverage,
            // Carbs just entered: the newest 5 min absorbed nothing, the sum would show what was not absorbed
            notYet = last.this5MinAbsorption <= 0.0,
            mciDynamic = mciDynamic
        )
    }

    /**
     * The meal bars, the chart and the hours for [meals], from the first of them to the newest data. The left
     * scale is the true absorption in g/h. The min carb impact is drawn per 5 min, because IC and ISF can
     * change in this time: then it is not one flat line.
     */
    private fun view(table: List<AutosensData>, meals: List<Meal>, now: Long, stale: Boolean): CobView? {
        val rh = source.rh
        val df = source.decimalFormatter
        val first = meals.first().time
        val points = table.filter { it.time >= first }
        if (points.size < 2) return null
        val start = points.first().time.toDouble()
        val end = points.last().time.toDouble()
        // Right scale: deviation and BGI per 5 min, in the BG unit
        // BGI as the overview draws it next to the deviations: −bgi, so a falling BG from insulin is above 0 (bgiCompose)
        // The MCI is on this scale too: the calculation takes max( deviation , MCI ), so a column below the MCI line used the MCI
        val devValues = points.map { source.bgValue(it.deviation) } + points.map { source.bgValue(-it.bgi) } +
            points.filter { minPer5(it) != null }.map { source.bgValue(it.usedMinCarbsImpact) } + 0.0
        val (devRange, devTicks) = niceRange(devValues.min(), devValues.max(), 3)
        fun devY(mgdl: Double) = fraction(source.bgValue(mgdl), devRange.start, devRange.endInclusive)
        val zeroY = devY(0.0)
        // Left scale: carb absorption in g/h, from the same 0 height up to the top
        val rates = points.map { it.this5MinAbsorption * 12 }
        // The lowest absorption the calculation used at each 5 min, in g/h (null where nothing was absorbing)
        val minRates = points.map { minPer5(it)?.times(12) }
        val (absRange, absTicks) = niceRange(0.0, rates.max().coerceAtLeast(1.0), 3)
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
                    bgiY = devY(-it.bgi),
                    minDeviationY = minPer5(it)?.let { _ -> devY(it.usedMinCarbsImpact) }
                )
            },
            zeroY = zeroY,
            mealX = meals.map { fraction(it.time.toDouble(), start, end) },
            xTicks = source.timeTicks(points.first().time, points.last().time, if (stale) now else points.last().time, 1),
            deviationTicks = source.valueTicks(devTicks, devRange.start, devRange.endInclusive, format),
            absorptionTicks = absTicks.filter { it >= 0.0 }.map { ScaleTick(absY(it), df.to0Decimal(it)) },
            // IC or ISF changed in this time when the minimum is not the same all the time
            minChanged = minRates.filterNotNull().let { it.isNotEmpty() && it.max() - it.min() > MIN_RATE_CHANGE },
            cob = points.map { ChartPoint(fraction(it.time.toDouble(), start, end), fraction(it.cob, 0.0, cobRange.endInclusive)) },
            cobTicks = source.valueTicks(cobTicks, 0.0, cobRange.endInclusive) { df.to0Decimal(it) },
            rates = rates(points, start, end, minRates)
        )
        val slowCount = points.count { it.failOverToMinAbsorptionRate }
        val slowShare = slowCount.toDouble() / points.size
        return CobView(
            meals = meals.map {
                CobMeal(
                    absorbed = ((it.carbs - it.remaining - it.dropped) / largest).toFloat().coerceIn(0f, 1f),
                    dropped = (it.dropped / largest).toFloat().coerceIn(0f, 1f),
                    remaining = (it.remaining / largest).toFloat().coerceIn(0f, 1f),
                    future = (it.future / largest).toFloat().coerceIn(0f, 1f),
                    // COB cut to whole grams as on the COB chip (displayText), so the numbers match
                    text = if (it.future > 0.0) rh.gs(UiStrings.chip_details_meal_cob_future, it.remaining.toInt(), it.carbs.roundToInt(), it.future.roundToInt())
                    else rh.gs(UiStrings.chip_details_meal_cob, it.remaining.toInt(), it.carbs.roundToInt())
                )
            },
            chart = chart,
            hours = hours(points),
            slowShare = BarValue(rh.gs(CoreUiStrings.units_format_percent, (slowShare * 100).roundToInt()), slowShare.toFloat())
        )
    }

    /**
     * The ISF (average ISF for the algorithm), the IC and the MCI in g/h over the time of the chart, for the popup
     * of "Abs & dev". The IC is the one the calculation used: absorbed × ISF ÷ max(deviation, MCI), so it is only
     * known where carbs were absorbing. Each from 0 on its own scale.
     */
    private fun rates(points: List<AutosensData>, start: Double, end: Double, minRates: List<Double?>): CobRates {
        val df = source.decimalFormatter
        fun x(d: AutosensData) = fraction(d.time.toDouble(), start, end)
        val isf = points.map { x(it) to source.bgValue(it.sens) }
        val ic = points.mapNotNull { d ->
            val used = max(d.deviation, d.usedMinCarbsImpact)
            if (used > 0.0 && d.this5MinAbsorption > 0.0 && d.sens > 0.0) x(d) to d.this5MinAbsorption * d.sens / used else null
        }
        val mci = points.zip(minRates).mapNotNull { (d, m) -> m?.let { x(d) to it } }
        /** [minDecimals] or more, so two ticks never get the same label (9.5 and 10.0 both "10"). */
        fun line(values: List<Pair<Float, Double>>, minDecimals: Int): Pair<List<ChartPoint>, List<ScaleTick>> {
            if (values.isEmpty()) return emptyList<ChartPoint>() to emptyList()
            // Scaled to the values, not from 0: a small change of ISF or IC is still seen. A flat line gets ± 10 %.
            val lo = values.minOf { it.second }
            val hi = values.maxOf { it.second }
            val margin = if (hi - lo < 1e-9) abs(hi) * FLAT_MARGIN else (hi - lo) * FLAT_MARGIN
            val (range, ticks) = niceRange((lo - margin).coerceAtLeast(0.0), hi + margin.coerceAtLeast(1e-3), 2)
            val step = ticks.zipWithNext { a, b -> b - a }.minOrNull()
            val decimals = when {
                step == null || step >= 1.0 -> minDecimals
                step >= 0.1                 -> max(minDecimals, 1)
                else                        -> 2
            }
            val format: (Double) -> String = when (decimals) {
                0    -> { v -> df.to0Decimal(v) }
                1    -> { v -> df.to1Decimal(v) }
                else -> { v -> df.to2Decimal(v) }
            }
            return values.map { (px, v) -> ChartPoint(px, fraction(v, range.start, range.endInclusive)) } to source.valueTicks(ticks, range.start, range.endInclusive, format)
        }
        val (isfPoints, isfTicks) = line(isf, if (source.isMmol) 1 else 0)
        val (icPoints, icTicks) = line(ic, 0)
        val (mciPoints, mciTicks) = line(mci, 0)
        return CobRates(
            isf = isfPoints,
            isfTicks = isfTicks,
            ic = icPoints,
            icTicks = icTicks,
            mci = mciPoints,
            mciTicks = mciTicks,
            isfUnit = source.rh.gs(if (source.isMmol) InterfacesStrings.profile_isf_units_mmol else InterfacesStrings.profile_isf_units_mgdl),
            icUnit = source.rh.gs(InterfacesStrings.profile_carbs_per_unit),
            mciUnit = source.rh.gs(UiStrings.chip_details_grams_per_hour)
        )
    }

    /**
     * The carb entries of the last [ABSORBED_HOURS] that are fully absorbed: not one of [active] and not
     * still to come. Extended entries count with their whole amount.
     */
    internal fun absorbedMeals(active: List<Meal>, entries: List<CA>, now: Long): List<Meal> {
        val from = now - T.hours(ABSORBED_HOURS).msecs()
        return entries
            .filter { it.amount > 0.0 && it.timestamp in from..now }
            // A joined wizard meal starts at its normal entry, before its eCarbs entry: compare the whole time it covers
            .filter { e -> active.none { m -> m.time < e.timestamp + max(e.duration, 1L) && m.until >= e.timestamp } }
            .map { Meal(it.timestamp, it.amount, 0.0, 0.0, until = it.timestamp + max(it.duration, 1L) - 1) }
    }

    /**
     * What one 5 min would have absorbed at the min carb impact alone, in g: absorbed × min ÷ max(deviation, min),
     * because absorbed = that max × IC ÷ ISF. It follows IC and ISF of that time. Null when nothing was absorbing.
     */
    private fun minPer5(d: AutosensData): Double? {
        val used = max(d.deviation, d.usedMinCarbsImpact)
        return if (used > 0.0 && d.usedMinCarbsImpact > 0.0 && d.this5MinAbsorption > 0.0) d.this5MinAbsorption * d.usedMinCarbsImpact / used else null
    }

    /**
     * The carbs of [meal] that the COB calculation dropped at the absorption cut-off (`AutosensData.removeOldCarbs`):
     * what was left the last time its parts were in the active list. 0 when it was absorbed before that.
     */
    internal fun dropped(table: List<AutosensData>, meal: Meal): Double {
        fun parts(d: AutosensData) = d.activeCarbsList.filter { it.time in meal.time..meal.until }
        val lastSeen = table.lastOrNull { parts(it).isNotEmpty() } ?: return 0.0
        return parts(lastSeen).sumOf { it.remaining }.takeIf { it >= ABSORBED_GRAMS } ?: 0.0
    }

    /**
     * One carb entry with its parts that started ([carbs], [remaining]) and its parts still to come ([future]). It covers [time]..[until].
     * [dropped] is what the cut-off removed before it was absorbed.
     */
    internal data class Meal(val time: Long, val carbs: Double, val remaining: Double, val future: Double, val until: Long = time, val dropped: Double = 0.0)

    /**
     * The meals, oldest first. An extended entry is split into parts every 15 min (`AppRepository.expandCarbs`);
     * its started parts are in [active], its parts after now in [future]. They are put back together into one
     * meal, so its future part moves into the started part as time goes on, e.g. 50(10) → 52(8). The wizard saves
     * a meal as a normal entry and an extended one (its eCarbs, later) at the same moment: a normal entry made
     * within [SAME_MEAL_MS] of an extended one, and not after its start, joins that meal. Every other active carb is
     * its own meal.
     */
    internal fun meals(active: List<AutosensData.CarbsInPast>, entries: List<CA>, future: List<CA>): List<Meal> {
        val extended = entries.filter { it.duration > 0L }
        fun entryOf(time: Long) = extended.firstOrNull { time >= it.timestamp && time < it.timestamp + it.duration }
        // The normal entry saved together with an extended entry
        val normal = entries.filter { it.duration == 0L }
        fun partnerOf(e: CA) = normal.firstOrNull { e.dateCreated > 0 && abs(it.dateCreated - e.dateCreated) <= SAME_MEAL_MS && it.timestamp <= e.timestamp }
        val joined = mutableSetOf<Long>()
        val fromEntries = extended.mapNotNull { entry ->
            val parts = active.filter { entryOf(it.time) == entry }
            val toCome = future.filter { entryOf(it.timestamp) == entry }.sumOf { it.amount }
            val partner = partnerOf(entry)?.let { n -> active.firstOrNull { it.time == n.timestamp && entryOf(it.time) == null } }
            val all = parts + listOfNotNull(partner)
            if (all.isEmpty()) null
            else {
                partner?.let { joined.add(it.time) }
                Meal(all.minOf { it.time }, all.sumOf { it.carbs }, all.sumOf { it.remaining }, toCome, until = entry.timestamp + entry.duration - 1)
            }
        }
        val single = active.filter { entryOf(it.time) == null && it.time !in joined }.map { Meal(it.time, it.carbs, it.remaining, 0.0) }
        return (fromEntries + single).sortedBy { it.time }
    }

    /**
     * The absorption per clock hour, oldest first: the average speed of its 5-min values × 12, in g/h. A part hour
     * (the first and the hour of now) is labelled with its start and its minutes, e.g. "13:25 (35m)". The mark of each
     * row is what that hour would have absorbed at the min carb impact alone ([minPer5]), so it follows IC and ISF.
     */
    internal fun hours(points: List<AutosensData>): List<CobHour> {
        if (points.isEmpty()) return emptyList()
        val hour = T.hours(1).msecs()
        // A 5-min value covers the 5 min before its time: 13:00 belongs to 12:00–13:00. Hours of the local clock.
        val offset = source.dateUtil.getTimeZoneOffsetMinutes(points.last().time) * 60_000L
        val buckets = points.groupBy { (it.time - 1 + offset).floorDiv(hour) }.toList().sortedBy { it.first }.takeLast(MAX_HOURS)
        val rates = buckets.map { (_, list) -> list.map { it.this5MinAbsorption }.average() * 12 to list.map { minPer5(it) ?: 0.0 }.average() * 12 }
        val top = rates.maxOf { max(it.first, it.second) }.takeIf { it > 0.0 } ?: 1.0
        val rh = source.rh
        val df = source.decimalFormatter
        return buckets.zip(rates) { (_, list), (rate, min) ->
            val minutes = list.size * 5
            val from = list.first().time - T.mins(5).msecs()
            CobHour(
                // A part hour shows its start and how long it is, e.g. "13:25 (35m)"
                label = if (minutes >= 60) source.dateUtil.timeString(from)
                else rh.gs(UiStrings.chip_details_part_hour, source.dateUtil.timeString(from), minutes),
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

        /** The ISF, IC and MCI charts go 10 % past their values (a flat line: 10 % of the value). */
        private const val FLAT_MARGIN = 0.1

        /** Autosens data older than this is shown with its time, not as "now". */
        private const val STALE_MS = 10 * 60_000L

        /** A meal with less than this left (it shows as 0 g) counts as fully absorbed. */
        private const val ABSORBED_GRAMS = 0.5

        /** The absorption bars show at most this many hours. */
        private const val MAX_HOURS = 8

        /** Fully absorbed meals of this many hours can be shown. */
        private const val ABSORBED_HOURS = 6L

        /** The min carb impact in g/h counts as changed (IC or ISF changed) when it moves more than this. */
        private const val MIN_RATE_CHANGE = 0.5

        /** A normal and an extended carb entry saved this close together are one meal (the wizard with eCarbs). */
        private const val SAME_MEAL_MS = 60_000L

        /** An extended carb entry can start this many hours before its first active part. */
        private const val MAX_EXTENDED_HOURS = 12L
    }

    private fun emptyChart() = CobChart(emptyList(), 0f, emptyList(), emptyList(), emptyList(), emptyList())

    /** No active meal: only the lines. */
    private fun empty(lines: List<DialogLine>, cobText: String) = CobDetailsUiState(
        lines = lines,
        cob = cobText,
        meals = emptyList(),
        bgUnit = source.bgUnit,
        chart = emptyChart(),
        deviation = "",
        minDeviation = "",
        ic = "",
        isf = "",
        per5min = "",
        rate = ""
    )
}
