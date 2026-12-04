package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.model.BS
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.aps.RtDetails
import app.aaps.core.interfaces.aps.SmbIntervalGate
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.ui.CoreUiStrings
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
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
                        // Blue: insulin given; red: none
                        given != null -> DialogLine(rh.gs(UiStrings.chip_details_smb_given, source.insulinUnits(given)), LineEmphasis.VALUE, tone = StateTone.ACTIVE)
                        asked != null -> DialogLine(rh.gs(UiStrings.chip_details_smb_asked_not_given, source.insulinUnits(asked)), tone = StateTone.BAD)
                        else          -> DialogLine(rh.gs(UiStrings.chip_details_smb_none), tone = StateTone.BAD)
                    }
                )
            }
        }
        // The guard is checked only when the settings allowed SMB in this run; otherwise it is shown as not checked
        val guard = d?.minGuardBG?.let { g ->
            d.threshold?.let { th ->
                val (guardText, lowText) = source.bgPair(g, th)
                SmbGuard(guardText, lowText, allowed = g >= th, checked = d.smbEnabled == true)
            }
        }
        val needed = rt?.let { tbrDetailsBuilder.needed(it) }
        val chain = if (rt != null && needed != null) chain(rt, d, run.oapsProfile?.current_basal, given = given != null && given > 0.0) else null
        val iob = rt?.IOB
        val maxIob = d?.maxIob
        val iobRoom = if (iob != null && maxIob != null && maxIob > 0.0) {
            val smb = given ?: 0.0
            // The insulin needed before the max IOB limit, from the end of IOB
            val need = (d.insulinReqUncapped ?: rt.insulinReq)?.takeIf { it > 0.0 }
            // Bar 1: IOB and the room up to max IOB, from min(0, IOB)
            val lo = min(iob, 0.0)
            val top1 = max(maxIob, iob) * BAR_HEADROOM
            // Bar 2, zoomed in on the room: from IOB on, what the SMB and the insulin needed add. Max IOB lets the
            // insulin needed go up to max IOB − IOB: a negative IOB gives that much more room.
            val room = maxIob - iob
            val top2 = maxOf(room, smb, need ?: 0.0).coerceAtLeast(0.01) * BAR_HEADROOM
            SmbIobRoom(
                zero = fraction(0.0, lo, top1),
                iobEnd = fraction(iob, lo, top1),
                maxIob = fraction(maxIob, lo, top1),
                smbEnd = fraction(smb, 0.0, top2),
                neededEnd = need?.let { fraction(it, 0.0, top2) },
                roomEnd = fraction(room, 0.0, top2),
                given = given != null && given > 0.0,
                negativeRoom = if (iob < 0.0) rh.gs(UiStrings.chip_details_negative_iob_room, source.insulinUnits(-iob)) else "",
                room = rh.gs(UiStrings.chip_details_room, source.insulinUnits(maxIob - iob)),
                description = rh.gs(UiStrings.a11y_smb_iob_room, source.insulinUnits(iob), source.insulinUnits(smb), source.insulinUnits(maxIob)),
                iob = rh.gs(UiStrings.chip_details_iob_part, source.insulinUnits(iob)),
                smb = if (given != null) rh.gs(UiStrings.chip_details_smb_part, source.insulinUnits(given)) else "",
                needed = need?.let { rh.gs(UiStrings.chip_details_needed_part, source.insulinUnits(it)) }.orEmpty(),
                max = rh.gs(UiStrings.chip_details_max, source.insulinUnits(maxIob)),
                // What the algorithm did: insulinReq > max IOB − IOB
                cut = need != null && d.maxIobLimited == true
            )
        } else null
        val tempRate = run?.tempRate
        val tempDuration = run?.tempDuration
        val tempLine = if (given != null && run.tempSet && tempRate != null && tempDuration != null && !run.cancel)
            rh.gs(UiStrings.chip_details_smb_temp_line, source.rateUnits(tempRate), rh.gs(CoreUiStrings.format_mins, tempDuration))
        else ""
        return SmbDetailsUiState(
            lines = lines,
            wait = wait(d, run?.time),
            state = smbStateBox(rh, d, given?.takeIf { it > 0.0 }?.let { source.insulinUnits(it) }),
            prediction = rt?.let { tbrDetailsBuilder.prediction(it, run.time) },
            guard = guard,
            guardBar = d?.let { guardBar(it) },
            mix = d?.let { mix(it) },
            lowSource = d?.let { tbrDetailsBuilder.lowSource(it) },
            needed = needed,
            chain = chain,
            iobRoom = iobRoom,
            timeline = timeline(smbs, now),
            tempLine = tempLine,
            reason = if (d == null) rt?.reason?.toString().orEmpty() else ""
        )
    }

    /**
     * From the insulin needed to the SMB: `needed ÷ 2`, `min( half , maxBolus )`, floor to the pump step, as the
     * micro bolus line of `DetermineBasalSMB`. The needed bar is always the full width. Without an SMB part in
     * the run only the needed bar is filled.
     */
    private fun chain(rt: RT, d: RtDetails?, currentBasal: Double?, given: Boolean): SmbChain? {
        val state = smbState(d)
        // The SMB is made from insulinReq after the max IOB limit
        val needed = (if (state == SmbState.ALLOWED) rt.insulinReq else null) ?: tbrDetailsBuilder.neededUnits(rt) ?: return null
        val df = source.decimalFormatter
        val ran = state == SmbState.ALLOWED && needed > 0.0
        val maxBolus = d?.maxBolus
        val limited = d?.microBolusUnrounded
        val step = d?.bolusIncrement?.takeIf { it > 0.0 }
        val smb = d?.microBolus
        val half = needed / 2
        // The scale fits the bars, with 0 always on it and a little room below 0; max SMB is drawn only when it is
        // inside this scale
        val shown = listOfNotNull(needed, half.takeIf { ran }, limited.takeIf { ran }, smb.takeIf { ran })
        val hi = shown.max().coerceAtLeast(0.0).let { if (it > 0.0) it * BAR_HEADROOM else abs(needed).coerceAtLeast(0.1) * BELOW_ZERO_ROOM }
        val lo = if (needed < 0.0) needed * BAR_HEADROOM else -hi * BELOW_ZERO_ROOM
        fun at(u: Double) = fraction(u, lo, hi)
        return SmbChain(
            state = state,
            needed = df.to2Decimal(needed),
            negative = needed <= 0.0,
            half = if (ran) df.to2Decimal(half) else "",
            maxSmb = maxBolus?.let { df.to2Decimal(it) }.orEmpty(),
            limited = if (ran && limited != null) df.to2Decimal(limited) else "",
            cut = ran && maxBolus != null && half > maxBolus,
            // Only when an SMB was worked out: with needed ≤ 0 the stored micro bolus is negative
            steps = if (ran && smb != null && step != null) (smb / step).roundToInt().toString() else "",
            step = step?.let { df.to2Decimal(it) }.orEmpty(),
            smb = if (ran && smb != null) df.to2Decimal(smb) else "",
            minutes = d?.smbMinutes?.toString().orEmpty(),
            // round(current basal × minutes ÷ 60, 1) = maxBolus. The basal is the algorithm's input: master only.
            currentBasal = currentBasal?.let { df.to2Decimal(it) }.orEmpty(),
            uamMinutes = d?.smbUamMinutes == true,
            approx = limited != null && step != null && smb != null && df.to2Decimal(floor(round(limited, 2) / step + 1e-9) * step) != df.to2Decimal(smb),
            given = given,
            zeroFraction = at(0.0),
            neededFraction = at(needed),
            halfFraction = if (ran) at(half) else at(0.0),
            maxFraction = if (ran) maxBolus?.takeIf { it in lo..hi }?.let { at(it) } else null,
            limitedFraction = if (ran && limited != null) at(limited) else at(0.0),
            smbFraction = if (ran && smb != null) at(smb) else at(0.0)
        )
    }

    private fun timeline(smbs: List<Pair<Long, Double>>, now: Long): SmbTimeline {
        val start = now - T.hours(1).msecs()
        val (range, ticks) = niceRange(0.0, smbs.maxOfOrNull { it.second } ?: EMPTY_TOP_U, 2)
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
            description = source.rh.gs(UiStrings.a11y_smb_timeline, smbs.size),
            empty = smbs.isEmpty()
        )
    }

    companion object {

        private const val BAR_HEADROOM = 1.1

        /** Room below 0 on the scale of the bars from the insulin needed to the SMB, as a share of the top. */
        private const val BELOW_ZERO_ROOM = 0.08

        /** Width of one SMB column of the last hour, as a share of the hour (about 1 min). */
        private const val COLUMN_WIDTH = 0.016f

        /** The top of the SMB chart in U when there was no SMB. */
        private const val EMPTY_TOP_U = 1.0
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
            carbsLeft = fractionCob?.let { rh.gs(UiStrings.chip_details_carbs_left, percent(it)) }.orEmpty(),
            rest = fractionCob?.let { rh.gs(UiStrings.chip_details_uam_share, percent(1 - it)) }.orEmpty(),
            carbsFraction = fractionCob?.toFloat()?.coerceIn(0f, 1f)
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
            uamOnly = cob == null && uam != null,
            ztNote = d.minZTGuardBG != null
        )
    }

    /**
     * The SMB interval: too soon after the last bolus, the SMB may go from `last bolus + interval − tolerance` on
     * ([SmbIntervalGate.tooSoon]). Always there: when it does not hold the SMB back it says so.
     */
    private fun wait(d: RtDetails?, runTime: Long?): SmbWait {
        val rh = source.rh
        val interval = d?.smbIntervalMinutes
        val title = interval?.let { rh.gs(UiStrings.chip_details_smb_wait_title_min, it) } ?: rh.gs(UiStrings.chip_details_smb_wait_title)
        if (d?.smbTooSoon != true) return SmbWait(title = title, relevant = false, now = rh.gs(UiStrings.chip_details_smb_wait_not_relevant_info))
        val now = interval?.let { rh.gs(UiStrings.chip_details_smb_too_soon, it) }.orEmpty()
        val last = d.lastBolusTime ?: return SmbWait(title, now = now)
        val from = last + T.mins((interval ?: 0).toLong()).msecs() - SmbIntervalGate.TOLERANCE_MS
        if (from <= last || runTime == null) return SmbWait(title, now = now)
        return SmbWait(
            title = title,
            elapsed = fraction(runTime.toDouble(), last.toDouble(), from.toDouble()),
            lastBolus = rh.gs(UiStrings.chip_details_last_bolus_at, source.dateUtil.timeString(last)),
            smbFrom = rh.gs(UiStrings.chip_details_smb_from, source.dateUtil.timeString(from)),
            now = now
        )
    }

    private data class GuardBarPoint(val mgdl: Double, val curve: PredictionCurve, val partOfGuard: Boolean)
}
