package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.AutosensData
import app.aaps.core.interfaces.concurrent.withLock
import app.aaps.core.interfaces.iob.IobCobCalculator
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
        return build(table, cobText, ic)
    }

    /** @param table the autosens data, oldest first; @param ic the IC at the newest data in g/U */
    internal fun build(table: List<AutosensData>, cobText: String, ic: Double?): CobDetailsUiState {
        val rh = source.rh
        val df = source.decimalFormatter
        val last = table.lastOrNull()
        val meals = last?.activeCarbsList.orEmpty().sortedBy { it.time }
        val rateNow = (last?.this5MinAbsorption ?: 0.0) * 12
        val lines = listOf(
            DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(InterfacesStrings.carbs), rh.gs(InterfacesStrings.format_carbs, meals.sumOf { it.carbs }.roundToInt()))),
            DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.cob), cobText), LineEmphasis.VALUE),
            DialogLine(rh.gs(UiStrings.chip_details_absorption_now, df.to0Decimal(rateNow)))
        )
        if (last == null || meals.isEmpty() || ic == null) return empty(lines, cobText)

        val first = meals.first().time
        val points = table.filter { it.time >= first }
        if (points.size < 2) return empty(lines, cobText)
        val start = points.first().time.toDouble()
        val end = points.last().time.toDouble()
        val minImpact = last.usedMinCarbsImpact
        fun used(d: AutosensData) = if (d.this5MinAbsorption > 0.0) max(d.deviation, d.usedMinCarbsImpact) else d.deviation
        val devValues = points.map { source.bgValue(it.deviation) } + source.bgValue(minImpact) + 0.0
        val (devRange, devTicks) = niceRange(devValues.min(), devValues.max(), 2)
        val rates = points.map { it.this5MinAbsorption * 12 }
        val (rateRange, rateTicks) = niceRange(rates.min(), rates.max(), 2)
        fun devY(mgdl: Double) = fraction(source.bgValue(mgdl), devRange.start, devRange.endInclusive)
        val largest = meals.maxOf { it.carbs }.takeIf { it > 0.0 } ?: 1.0
        val format: (Double) -> String = { if (source.isMmol) df.to1Decimal(it) else df.to0Decimal(it) }
        val chart = CobChart(
            points = points.map {
                CobPoint(
                    x = fraction(it.time.toDouble(), start, end),
                    deviationY = devY(it.deviation),
                    minUsed = it.failOverToMinAbsorptionRate,
                    usedDeviationY = devY(used(it)),
                    rateY = fraction(it.this5MinAbsorption * 12, rateRange.start, rateRange.endInclusive)
                )
            },
            zeroY = devY(0.0),
            minImpactY = devY(minImpact),
            mealX = meals.map { fraction(it.time.toDouble(), start, end) },
            xTicks = source.timeTicks(points.first().time, points.last().time, points.last().time, 1),
            deviationTicks = source.valueTicks(devTicks, devRange.start, devRange.endInclusive, format),
            rateTicks = source.valueTicks(rateTicks, rateRange.start, rateRange.endInclusive) { df.to0Decimal(it) }
        )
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
                    text = rh.gs(UiStrings.chip_details_meal_cob, it.remaining.roundToInt(), it.carbs.roundToInt())
                )
            },
            bgUnit = source.bgUnit,
            chart = chart,
            deviation = source.deviation(last.deviation),
            minDeviation = source.deviation(minImpact),
            ic = df.to1Decimal(ic),
            isf = source.bg(last.sens),
            per5min = per5min,
            rate = rate,
            approx = df.to1Decimal(shownPer5) != per5min || df.to0Decimal(round(last.this5MinAbsorption, 1) * 12) != rate
        )
    }

    /** No active meal: only the lines. */
    private fun empty(lines: List<DialogLine>, cobText: String) = CobDetailsUiState(
        lines = lines,
        cob = cobText,
        meals = emptyList(),
        bgUnit = source.bgUnit,
        chart = CobChart(emptyList(), 0f, 0f, emptyList(), emptyList(), emptyList(), emptyList()),
        deviation = "",
        minDeviation = "",
        ic = "",
        isf = "",
        per5min = "",
        rate = ""
    )
}
