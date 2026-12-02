package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.IobTotal
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.objects.extensions.round
import app.aaps.core.ui.CoreUiStrings
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.max
import kotlin.math.min

/** Builds the IOB dialog: bolus and basal IOB now (as the chip) and the IOB of the next hours. */
@Inject
class IobDetailsBuilder(
    private val iobCobCalculator: IobCobCalculator,
    private val profileFunction: ProfileFunction,
    private val source: ChipDetailsSource
) {

    suspend fun build(): IobDetailsUiState {
        val rh = source.rh
        val df = source.decimalFormatter
        // The same numbers as the chip and the old text dialog
        val bolus = iobCobCalculator.calculateIobFromBolus().round().iob
        val basal = iobCobCalculator.calculateIobFromTempBasalsIncludingConvertedExtended().round().basaliob
        val total = bolus + basal
        val lines = listOf(
            DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.bolus_iob_label), source.insulinUnits(bolus))),
            DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.treatments_wizard_basaliob_label), source.insulinUnits(basal))),
            DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.iob), source.insulinUnits(total)), LineEmphasis.VALUE)
        )
        // The bar: 0 is placed so a negative basal IOB fits on the left
        val low = min(0.0, min(bolus, bolus + basal))
        val high = max(max(bolus, 0.0), bolus + basal).let { if (it <= low) low + 1.0 else it }
        val now = IobNowBar(
            zero = fraction(0.0, low, high),
            bolusEnd = fraction(bolus, low, high),
            basalEnd = fraction(bolus + basal, low, high)
        )
        return IobDetailsUiState(
            lines = lines,
            bolus = df.to2Decimal(bolus),
            basal = df.to2Decimal(basal),
            total = df.to2Decimal(total),
            totalText = source.insulinUnits(total),
            now = now,
            curve = profileFunction.getProfile()?.let { curve(iobCobCalculator.calculateIobArrayInDia(it).toList()) },
            approx = df.to2Decimal(round(bolus, 2) + round(basal, 2)) != df.to2Decimal(total)
        )
    }

    /** IOB of the next hours: one point per 5 min. Bolus part = total − basal part, as `IobTotal.combine` makes them. */
    internal fun curve(array: List<IobTotal>): IobCurve? {
        if (array.size < 2) return null
        val start = array.first().time
        val end = array.last().time
        val bolusValues = array.map { it.iob - it.basaliob }
        val totals = array.map { it.iob }
        val (range, ticks) = niceRange(min(0.0, min(totals.min(), bolusValues.min())), max(totals.max(), bolusValues.max()).coerceAtLeast(0.1), 2)
        val lo = range.start
        val hi = range.endInclusive
        return IobCurve(
            points = array.indices.map { i ->
                IobCurvePoint(
                    x = fraction(array[i].time.toDouble(), start.toDouble(), end.toDouble()),
                    bolusY = fraction(bolusValues[i], lo, hi),
                    totalY = fraction(totals[i], lo, hi)
                )
            },
            zeroY = fraction(0.0, lo, hi),
            xTicks = source.timeTicks(start, end, start, 1),
            yTicks = source.valueTicks(ticks, lo, hi) { source.decimalFormatter.to1Decimal(it) }
        )
    }
}
