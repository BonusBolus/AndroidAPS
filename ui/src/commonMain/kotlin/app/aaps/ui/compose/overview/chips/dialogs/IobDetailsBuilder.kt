package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.IobTotal
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.objects.extensions.round
import app.aaps.core.ui.CoreUiStrings
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.ceil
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
        val run = source.loopRun()
        val lines = buildList {
            add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.bolus_iob_label), source.insulinUnits(bolus))))
            add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.treatments_wizard_basaliob_label), source.insulinUnits(basal))))
            add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.iob), source.insulinUnits(total)), LineEmphasis.VALUE))
            // The loop counts basal IOB against the profile basal × the sensitivity ratio, so its IOB can differ from the one above
            run?.rt?.IOB?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(UiStrings.chip_details_iob_in_loop), source.insulinUnits(it)))) }
            run?.let { add(source.runLine(it.time)) }
            if (source.isClient) add(DialogLine(rh.gs(UiStrings.chip_details_client_iob)))
        }
        val now = nowBar(bolus, basal)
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

    /**
     * The bars of now on one scale, as steps: bolus from 0, basal from where the bolus ends (to the left when it is
     * negative), and the total from 0. So the bars show the sum, also when basal IOB is negative.
     */
    internal fun nowBar(bolus: Double, basal: Double): IobNowBar {
        val total = bolus + basal
        val values = listOf(0.0, bolus, basal, total)
        val span = (values.max() - values.min()).let { if (it <= 0.0) 1.0 else it }
        val low = values.min() - span * MARGIN
        val high = values.max() + span * MARGIN
        return IobNowBar(
            zero = fraction(0.0, low, high),
            bolusEnd = fraction(bolus, low, high),
            // Basal IOB on its own bar from 0: a negative basal IOB goes to the left of 0
            basalEnd = fraction(basal, low, high),
            total = fraction(total, low, high)
        )
    }

    /** IOB of the next hours: one point per 5 min. Bolus part = total − basal part, as `IobTotal.combine` makes them. */
    internal fun curve(array: List<IobTotal>): IobCurve? {
        if (array.size < 2) return null
        val start = array.first().time
        val end = array.last().time
        val bolusValues = array.map { it.iob - it.basaliob }
        val basalValues = array.map { it.basaliob }
        val totals = array.map { it.iob }
        // Positive parts stacked above 0, negative parts below 0
        val tops = array.indices.map { max(bolusValues[it], 0.0) + max(basalValues[it], 0.0) }
        val bottoms = array.indices.map { min(bolusValues[it], 0.0) + min(basalValues[it], 0.0) }
        val (range, ticks) = niceRange(min(0.0, bottoms.min()), max(tops.max(), 0.1), 3)
        val lo = range.start
        val hi = range.endInclusive
        return IobCurve(
            points = array.indices.map { i ->
                IobCurvePoint(
                    x = fraction(array[i].time.toDouble(), start.toDouble(), end.toDouble()),
                    bolusY = fraction(max(bolusValues[i], 0.0), lo, hi),
                    totalY = fraction(totals[i], lo, hi),
                    negativeBasalY = fraction(bottoms[i], lo, hi),
                    positiveTopY = fraction(tops[i], lo, hi)
                )
            },
            zeroY = fraction(0.0, lo, hi),
            // At most about 4 time labels, more do not fit next to each other
            xTicks = source.timeTicks(start, end, start, ceil((end - start) / HOUR_MS / MAX_TIME_TICKS).toInt().coerceAtLeast(1)),
            yTicks = source.valueTicks(ticks, lo, hi) { source.decimalFormatter.to1Decimal(it) }
        )
    }

    companion object {

        /** Room at both ends of the bars, as a share of their span. */
        private const val MARGIN = 0.08

        private const val HOUR_MS = 3_600_000.0

        /** The time axis gets about this many labels at most. */
        private const val MAX_TIME_TICKS = 4.0
    }
}
