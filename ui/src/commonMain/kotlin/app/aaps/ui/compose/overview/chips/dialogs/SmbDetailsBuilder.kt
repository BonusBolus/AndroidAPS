package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.model.BS
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.aps.RtDetails
import app.aaps.core.interfaces.aps.SmbIntervalGate
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.ui.CoreUiStrings
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Builds the SMB details of the SMB dialog from the newest loop run: what `DetermineBasalSMB` stored
 * ([RtDetails]) and what was really given. "SMB given" only when the pump
 * gave one in this run.
 */
@Inject
class SmbDetailsBuilder(
    private val persistenceLayer: PersistenceLayer,
    private val tbrDetailsBuilder: TbrDetailsBuilder,
    private val source: ChipDetailsSource
) {

    suspend fun build(): SmbDetailsUiState {
        val now = source.dateUtil.now()
        val smbs = persistenceLayer.getBolusesFromTime(now - T.hours(1).msecs(), true)
            .filter { it.type == BS.Type.SMB && it.isValid }
            .map { it.timestamp to it.amount }
        return build(source.loopRun(), smbs, now)
    }

    /** @param smbs the SMBs of the last hour (time, U), oldest first */
    internal fun build(run: LoopRunInfo?, smbs: List<Pair<Long, Double>>, now: Long): SmbDetailsUiState {
        val rh = source.rh
        val df = source.decimalFormatter
        val rt = run?.rt
        val d = rt?.details
        val given = run?.smbGiven
        val asked = rt?.units?.takeIf { it > 0.0 }
        val lines = buildList {
            if (run == null) add(source.noDataLine())
            else {
                add(source.runLine(run.time))
                add(
                    when {
                        given != null -> DialogLine(rh.gs(UiStrings.chip_details_smb_given, source.insulinUnits(given)), LineEmphasis.VALUE)
                        asked != null -> DialogLine(rh.gs(UiStrings.chip_details_smb_asked_not_given, source.insulinUnits(asked)))
                        else          -> DialogLine(rh.gs(UiStrings.chip_details_smb_none))
                    }
                )
            }
        }
        val notes = buildList {
            if (d?.smbEnabled == false) add(rh.gs(UiStrings.chip_details_smb_off))
            if (d?.smbBlockedByMaxDelta == true) add(rh.gs(UiStrings.chip_details_smb_max_delta))
            // With the time of the last bolus the wait is drawn instead (wait)
            if (d?.smbTooSoon == true && d.lastBolusTime == null) d.smbIntervalMinutes?.let { add(rh.gs(UiStrings.chip_details_smb_too_soon, it)) }
        }
        val wait = if (d?.smbTooSoon == true) wait(d, run.time) else null
        // The guard is checked only when the settings allowed SMB in this run; otherwise it is shown as not checked
        val guard = d?.minGuardBG?.let { g ->
            d.threshold?.let { th -> SmbGuard(source.bg(g), source.bg(th), allowed = g >= th, checked = d.smbEnabled == true) }
        }
        val smbRan = d?.maxBolus != null
        val chain = if (rt != null && smbRan) chain(rt.insulinReq, d, run.oapsProfile?.current_basal) else null
        val iob = rt?.IOB
        val maxIob = d?.maxIob
        val iobRoom = if (iob != null && maxIob != null && maxIob > 0.0) {
            val smb = given ?: 0.0
            // The insulin needed before the max IOB limit: the dashed box from the end of IOB
            val needed = (d.insulinReqUncapped ?: rt.insulinReq)?.takeIf { it > 0.0 }
            val base = max(iob, 0.0)
            val top = maxOf(maxIob, base + smb, base + (needed ?: 0.0)) * BAR_HEADROOM
            SmbIobRoom(
                iobEnd = fraction(base, 0.0, top),
                smbEnd = fraction(base + smb, 0.0, top),
                neededEnd = needed?.let { fraction(base + it, 0.0, top) },
                maxIob = fraction(maxIob, 0.0, top),
                room = rh.gs(UiStrings.chip_details_room, source.insulinUnits(maxIob - iob)),
                description = rh.gs(UiStrings.a11y_smb_iob_room, source.insulinUnits(iob), source.insulinUnits(smb), source.insulinUnits(maxIob)),
                iob = rh.gs(UiStrings.chip_details_iob_part, source.insulinUnits(iob)),
                smb = if (given != null) rh.gs(UiStrings.chip_details_smb_part, source.insulinUnits(given)) else "",
                needed = needed?.let { rh.gs(UiStrings.chip_details_needed_part, source.insulinUnits(it)) }.orEmpty(),
                max = rh.gs(UiStrings.chip_details_max, source.insulinUnits(maxIob))
            )
        } else null
        val tempRate = run?.tempRate
        val tempDuration = run?.tempDuration
        val tempLine = if (given != null && run.tempSet && tempRate != null && tempDuration != null && !run.cancel)
            rh.gs(UiStrings.chip_details_smb_temp_line, source.rateUnits(tempRate), rh.gs(CoreUiStrings.format_mins, tempDuration))
        else ""
        return SmbDetailsUiState(
            lines = lines,
            prediction = rt?.let { tbrDetailsBuilder.prediction(it, run.time) },
            guard = guard,
            guardBar = d?.let { guardBar(it) },
            mix = d?.let { mix(it) },
            lowSource = d?.let { lowSource(it) },
            notes = notes,
            wait = wait,
            needed = if (rt != null && smbRan) tbrDetailsBuilder.needed(rt) else null,
            chain = chain,
            iobRoom = iobRoom,
            timeline = timeline(smbs, now),
            tempLine = tempLine,
            reason = if (chain == null || given == null) rt?.reason?.toString().orEmpty() else ""
        )
    }

    /** `insulinReq ÷ 2`, `min( half , maxBolus )`, floor to the pump step: the micro bolus line of `DetermineBasalSMB`. */
    private fun chain(insulinReq: Double?, d: RtDetails, currentBasal: Double?): SmbChain? {
        insulinReq ?: return null
        val maxBolus = d.maxBolus ?: return null
        val limited = d.microBolusUnrounded ?: return null
        val step = d.bolusIncrement?.takeIf { it > 0.0 } ?: return null
        val smb = d.microBolus ?: return null
        val minutes = d.smbMinutes ?: return null
        val df = source.decimalFormatter
        val half = insulinReq / 2
        val steps = (smb / step).roundToInt()
        // One scale for the four bars, a little above the largest
        val top = maxOf(insulinReq, maxBolus, smb).coerceAtLeast(step) * BAR_HEADROOM
        return SmbChain(
            neededFraction = fraction(insulinReq, 0.0, top),
            halfFraction = fraction(half, 0.0, top),
            maxFraction = fraction(maxBolus, 0.0, top),
            limitedFraction = fraction(limited, 0.0, top),
            stepFraction = fraction(step, 0.0, top),
            stepCount = steps,
            needed = df.to2Decimal(insulinReq),
            half = df.to2Decimal(half),
            maxSmb = df.to2Decimal(maxBolus),
            limited = df.to2Decimal(limited),
            cut = half > maxBolus,
            steps = steps.toString(),
            step = df.to2Decimal(step),
            smb = df.to2Decimal(smb),
            minutes = minutes.toString(),
            // round(current basal × minutes ÷ 60, 1) = maxBolus. The basal is the algorithm's input: master only.
            currentBasal = currentBasal?.let { df.to2Decimal(it) }.orEmpty(),
            uamMinutes = d.smbUamMinutes == true,
            approx = df.to2Decimal(floor(round(limited, 2) / step + 1e-9) * step) != df.to2Decimal(smb)
        )
    }

    private fun timeline(smbs: List<Pair<Long, Double>>, now: Long): SmbTimeline? {
        if (smbs.isEmpty()) return null
        val start = now - T.hours(1).msecs()
        val (range, ticks) = niceRange(0.0, smbs.maxOf { it.second }, 2)
        val df = source.decimalFormatter
        // Thin columns: each SMB holds its height for a short time, 0 between them (a step line on 0)
        val columns = buildList {
            add(ChartPoint(0f, 0f))
            smbs.sortedBy { it.first }.forEach { (t, u) ->
                val x = fraction(t.toDouble(), start.toDouble(), now.toDouble())
                add(ChartPoint((x - COLUMN_WIDTH / 2).coerceAtLeast(0f), fraction(u, 0.0, range.endInclusive)))
                add(ChartPoint((x + COLUMN_WIDTH / 2).coerceAtMost(1f), 0f))
            }
            add(ChartPoint(1f, 0f))
        }.sortedBy { it.x }
        return SmbTimeline(
            points = columns,
            xTicks = source.timeTicks(start, now, now, 1),
            yTicks = source.valueTicks(ticks, 0.0, range.endInclusive) { df.to1Decimal(it) },
            description = source.rh.gs(UiStrings.a11y_smb_timeline, smbs.size)
        )
    }

    companion object {

        private const val BAR_HEADROOM = 1.1

        /** The 40 mg/dL of `min_bg − 0.5 × (min_bg − 40)` in `DetermineBasalSMB`. */
        private const val THRESHOLD_FLOOR_MGDL = 40.0

        /** Width of one SMB column of the last hour, as a share of the hour (about 1 min). */
        private const val COLUMN_WIDTH = 0.016f
    }

    /**
     * The lowest values of the predictions on one line, and what minGuardBG is made of, as `DetermineBasalSMB`
     * blends it. Null when the run did not store them.
     */
    internal fun guardBar(d: RtDetails): SmbGuardBar? {
        val guard = d.minGuardBG ?: return null
        val low = d.threshold ?: return null
        val usesCob = d.guardUsesCob ?: return null
        val usesUam = d.guardUsesUam ?: return null
        val rh = source.rh
        val points = buildList {
            d.minZTGuardBG?.let { add(GuardBarPoint(it, PredictionCurve.ZT, partOfGuard = false)) }
            d.minIOBGuardBG?.takeIf { !usesCob && !usesUam }?.let { add(GuardBarPoint(it, PredictionCurve.IOB, partOfGuard = true)) }
            d.minUAMGuardBG?.takeIf { usesUam }?.let { add(GuardBarPoint(it, PredictionCurve.UAM, partOfGuard = true)) }
            d.minCOBGuardBG?.takeIf { usesCob }?.let { add(GuardBarPoint(it, PredictionCurve.COB, partOfGuard = true)) }
        }
        val values = points.map { it.mgdl } + guard + low
        val lo = values.min()
        val hi = values.max()
        val margin = ((hi - lo) * 0.1).coerceAtLeast(5.0)
        fun at(mgdl: Double) = fraction(mgdl, lo - margin, hi + margin)
        val fractionCob = d.guardCarbsFraction
        return SmbGuardBar(
            points = points.map { GuardBarMark(at(it.mgdl), source.bg(it.mgdl), it.curve, it.partOfGuard) },
            lowFraction = at(low),
            low = source.bg(low),
            guardFraction = at(guard),
            guard = source.bg(guard),
            allowed = guard >= low,
            carbsLeft = fractionCob?.let { rh.gs(UiStrings.chip_details_carbs_left, percent(it)) }.orEmpty()
        )
    }

    private fun percent(v: Double) = source.rh.gs(CoreUiStrings.units_format_percent, (v * 100).roundToInt())

    /** What minGuardBG is made of, as `DetermineBasalSMB` blends it. Null when the run did not store it. */
    internal fun mix(d: RtDetails): SmbGuardMix? {
        val guard = d.minGuardBG ?: return null
        val usesCob = d.guardUsesCob ?: return null
        val usesUam = d.guardUsesUam ?: return null
        val cob = d.minCOBGuardBG?.takeIf { usesCob }
        val uam = d.minUAMGuardBG?.takeIf { usesUam }
        val share = d.guardCarbsFraction?.takeIf { cob != null && uam != null }
        val parts = when {
            cob != null || uam != null -> listOfNotNull(cob?.let { PredictionCurve.COB to source.bg(it) }, uam?.let { PredictionCurve.UAM to source.bg(it) })
            else                       -> listOfNotNull(d.minIOBGuardBG?.let { PredictionCurve.IOB to source.bg(it) })
        }
        if (parts.isEmpty() || (parts.size == 2 && share == null)) return null
        return SmbGuardMix(
            parts = parts,
            carbsShare = share?.let { percent(it) },
            restShare = share?.let { percent(1 - it) },
            guard = source.bg(guard),
            iobOnly = cob == null && uam == null,
            ztNote = d.minZTGuardBG != null
        )
    }

    /** `min BG − 0.5 × ( min BG − 40 )`, then the LGS setting when it is higher. Null when the run did not store it. */
    internal fun lowSource(d: RtDetails): SmbLowSource? {
        val low = d.threshold ?: return null
        val minBg = d.thresholdMinBg ?: return null
        return SmbLowSource(
            minBg = source.bg(minBg),
            floor = source.bg(THRESHOLD_FLOOR_MGDL),
            fromMinBg = source.bg(minBg - 0.5 * (minBg - THRESHOLD_FLOOR_MGDL)),
            lgs = d.lgsThreshold?.let { source.bg(it) },
            result = source.bg(low)
        )
    }

    /**
     * Too soon after the last bolus: the SMB may go from `last bolus + interval − tolerance` on
     * ([SmbIntervalGate.tooSoon]). Null without the time of the last bolus.
     */
    private fun wait(d: RtDetails, runTime: Long): SmbWait? {
        val last = d.lastBolusTime ?: return null
        val interval = d.smbIntervalMinutes ?: return null
        val from = last + T.mins(interval.toLong()).msecs() - SmbIntervalGate.TOLERANCE_MS
        if (from <= last) return null
        val rh = source.rh
        return SmbWait(
            title = rh.gs(UiStrings.chip_details_smb_too_soon, interval),
            elapsed = fraction(runTime.toDouble(), last.toDouble(), from.toDouble()),
            lastBolus = rh.gs(UiStrings.chip_details_last_bolus_at, source.dateUtil.timeString(last)),
            smbFrom = rh.gs(UiStrings.chip_details_smb_from, source.dateUtil.timeString(from))
        )
    }

    private data class GuardBarPoint(val mgdl: Double, val curve: PredictionCurve, val partOfGuard: Boolean)
}
