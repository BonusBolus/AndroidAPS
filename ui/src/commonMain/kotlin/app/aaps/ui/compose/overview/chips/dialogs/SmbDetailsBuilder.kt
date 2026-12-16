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
import kotlin.math.floor
import kotlin.math.abs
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
        // The outcome is in the state box and the time in the loop timer
        val lines = if (run == null) listOf(source.noDataLine()) else emptyList()
        val needed = rt?.let { tbrDetailsBuilder.needed(it) }
        val gave = given != null && given > 0.0
        val chain = if (rt != null && needed != null) chain(rt, d, run.oapsProfile?.current_basal, run.oapsProfile?.carb_ratio, gave, run.oapsProfile?.let { it.maxSMBBasalMinutes to it.maxUAMSMBBasalMinutes }) else null
        val iob = rt?.IOB
        val maxIob = d?.maxIob
        val iobRoom = if (iob != null && maxIob != null && maxIob > 0.0) {
            val smb = given ?: 0.0
            // The insulin needed before the max IOB limit, from the end of IOB
            val need = (d.insulinReqUncapped ?: rt.insulinReq)?.takeIf { it > 0.0 }
            // Needed below 0: that much of the IOB is too much, drawn over the end of IOB
            val excess = (d.insulinReqUncapped ?: rt.insulinReq)?.takeIf { it < 0.0 }?.let { -it }
            val base = max(iob, 0.0)
            // Max IOB lets the insulin needed go up to max IOB − IOB: a negative IOB gives that much more room
            val room = maxIob - iob
            // Bar 1: 0 at 15 %, max IOB at 80 %, the same for every run
            fun p1(u: Double) = (IOB_ZERO + (IOB_MAX_AT - IOB_ZERO) * u / maxIob).toFloat()
            // Bar 2, zoomed: 0 … (IOB + needed) × 1.15, so IOB, the SMB and the insulin needed fill the bar
            val top2 = ((base + maxOf(need ?: 0.0, smb)) * IOB_ZOOM_HEADROOM).takeIf { it > 0.0 } ?: (base + room).takeIf { it > 0.0 } ?: 1.0
            fun p2(u: Double) = (IOB_ZERO + (1 - IOB_ZERO) * u / top2).coerceIn(0.0, 1.0).toFloat()
            // The end of the room is only drawn when it is on the zoomed bar, else an arrow "max 7.7 →" at the end
            val roomInside = base + room <= top2
            SmbIobRoom(
                zero = IOB_ZERO.toFloat(),
                iobStart = p1(min(iob, 0.0)),
                iobEnd = p1(base),
                negative = iob < 0.0,
                smbEnd = p1(base + smb),
                neededEnd = need?.let { p1(base + it) },
                maxIob = IOB_MAX_AT.toFloat(),
                roomEnd = p1(base + room),
                iob2Start = p2(min(iob, 0.0)),
                iob2End = p2(base),
                smb2End = p2(base + smb),
                needed2End = need?.let { p2(base + it) },
                excessStart = excess?.let { p1(base - it) },
                excess2Start = excess?.let { p2(base - it) },
                room2End = p2(base + room),
                roomInside = roomInside,
                maxArrow = rh.gs(UiStrings.chip_details_max_arrow, source.insulinUnits(maxIob)),
                negativeRoom = if (iob < 0.0) rh.gs(UiStrings.chip_details_negative_iob_room, source.insulinUnits(-iob)) else "",
                room = rh.gs(UiStrings.chip_details_room, source.insulinUnits(room)),
                description = rh.gs(UiStrings.a11y_smb_iob_room, source.insulinUnits(iob), source.insulinUnits(smb), source.insulinUnits(maxIob)),
                iob = rh.gs(UiStrings.chip_details_iob_part, source.insulinUnits(iob)),
                smb = if (given != null) rh.gs(UiStrings.chip_details_smb_part, source.insulinUnits(given)) else "",
                needed = (need ?: excess?.let { -it })?.let { rh.gs(UiStrings.chip_details_needed_part, source.insulinUnits(it)) }.orEmpty(),
                max = rh.gs(UiStrings.chip_details_max, source.insulinUnits(maxIob)),
                roomText = rh.gs(UiStrings.chip_details_room, source.insulinUnits(room)),
                // What the algorithm did: insulinReq > max IOB − IOB
                cut = need != null && d.maxIobLimited == true,
                // `DetermineBasalSMB`: IOB > max IOB gives no SMB, IOB = max IOB leaves 0 U
                blocked = room <= 0.0,
                maxInfo = rh.gs(UiStrings.chip_details_max_iob_info, source.insulinUnits(maxIob))
            )
        } else null
        val tempRate = run?.tempRate
        val tempDuration = run?.tempDuration
        val tempLine = if (given != null && run.tempSet && tempRate != null && tempDuration != null && !run.cancel)
            rh.gs(UiStrings.chip_details_smb_temp_line, source.rateUnits(tempRate), rh.gs(CoreUiStrings.format_mins, tempDuration))
        else ""
        val box = smbStateBox(rh, d, given?.takeIf { it > 0.0 }?.let { source.insulinUnits(it) }).let { b ->
            // The SMB part ran but gave nothing: say why, with the values
            val step = d?.bolusIncrement
            val limited = d?.microBolusUnrounded
            when {
                gave || chain == null || smbState(d) != SmbState.ALLOWED -> b
                chain.negative                                          ->
                    StateBoxState(rh.gs(UiStrings.chip_details_smb_no_insulin_title), rt?.insulinReq?.let { rh.gs(UiStrings.chip_details_smb_no_insulin_reason, source.insulinUnits(it)) }.orEmpty(), StateTone.NEUTRAL)
                chain.step.isNotEmpty() && chain.stepCount == 0 && step != null && limited != null ->
                    StateBoxState(rh.gs(UiStrings.chip_details_smb_too_small_title, source.insulinUnits(limited)), rh.gs(UiStrings.chip_details_smb_too_small_reason, source.insulinUnits(step)), StateTone.NEUTRAL)
                else                                                    -> b
            }
        }
        val (at, text, tone) = if (run == null) Triple(SmbDecisionAt.TOP, "", DecisionTone.NEUTRAL) else decision(d, gave, chain, box.title)
        return SmbDetailsUiState(
            lines = lines,
            timer = run?.let { source.loopTimer(it.time, now) },
            wait = wait(d, run?.time),
            state = box,
            prediction = rt?.let { tbrDetailsBuilder.prediction(it, run.time) },
            guardBar = d?.let { tbrDetailsBuilder.guardBar(rt, it) },
            delta = d?.let { tbrDetailsBuilder.deltaCheck(rt, it, tempBasal = false) },
            mix = if (rt != null && d != null) tbrDetailsBuilder.mix(rt, d) else null,
            lowSource = d?.let { tbrDetailsBuilder.lowSource(it) },
            needed = needed,
            chain = chain,
            iobRoom = iobRoom,
            decisionAt = at,
            decision = text,
            decisionTone = tone,
            isfKind = if (rt?.runningDynamicIsf == true) IsfKind.VARIABLE else IsfKind.PROFILE,
            isfStep = isfStep(d?.sens, run?.oapsProfile?.sens),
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
    private fun chain(rt: RT, d: RtDetails?, currentBasal: Double?, carbRatio: Double?, given: Boolean, settingMinutes: Pair<Int, Int>?): SmbChain? {
        val state = smbState(d)
        // The SMB is made from insulinReq after the max IOB limit
        val needed = (if (state == SmbState.ALLOWED) rt.insulinReq else null) ?: tbrDetailsBuilder.neededUnits(rt) ?: return null
        val df = source.decimalFormatter
        // With needed above 0 the sum is worked out: from the run when the SMB part ran, else as it would be (only
        // when max SMB is known: without it the SMB would look larger than the loop could give)
        val ran = needed > 0.0
        val stored = state == SmbState.ALLOWED
        val maxBolus = d?.maxBolus
        val step = d?.bolusIncrement?.takeIf { it > 0.0 }
        val half = needed / 2
        val limited = (if (stored) d?.microBolusUnrounded else null) ?: (if (ran && maxBolus != null) min(half, maxBolus) else null)
        val smb = (if (stored) d?.microBolus else null) ?: if (ran && limited != null) (step?.let { floor(limited / it + 1e-9) * it } ?: limited) else null
        // One scale for all bars, so they keep their ratios: 0 at 12 %, the largest of needed and max SMB fills the bar
        val unit = maxOf(abs(needed), maxBolus ?: 0.0).takeIf { it > 0.0 } ?: 1.0
        fun at(u: Double) = (SMB_ZERO + (1 - SMB_ZERO) * u / unit).coerceIn(0.0, 1.0).toFloat()
        val rounded = if (ran && limited != null && smb != null && limited - smb > 1e-6) limited - smb else 0.0
        // Which max SMB minutes: the UAM minutes when IOB > COB ÷ IC (and IOB > 0). Shown only when these values
        // give the same answer as the run, as COB here can differ a bit from the meal COB the run used.
        val iob = rt.IOB
        val cob = rt.COB
        val uamFlag = d?.smbUamMinutes
        // IOB, COB, IC and COB ÷ IC as text, or null
        val uamCheck = if (iob != null && cob != null && carbRatio != null && carbRatio > 0.0 && uamFlag != null && (iob > cob / carbRatio && iob > 0.0) == uamFlag)
            listOf(df.to2Decimal(iob), df.to0Decimal(cob), df.to1Decimal(carbRatio), df.to2Decimal(cob / carbRatio))
        else null
        // IOB and COB ÷ IC as two bars on their own scale, 0 at the start unless IOB is below 0
        val mealInsulin = if (uamCheck != null && cob != null && carbRatio != null) cob / carbRatio else null
        val checkLo = minOf(0.0, iob ?: 0.0)
        val checkHi = maxOf(0.0, iob ?: 0.0, mealInsulin ?: 0.0) * MAX_SMB_HEADROOM
        // round( basal × minutes ÷ 60 , 1 ) = maxBolus: the sum before the rounding, on its own 0..1 scale
        val exactMax = d?.smbMinutes?.let { m -> currentBasal?.let { it * m / 60 } }
        val maxScale = maxOf(exactMax ?: 0.0, maxBolus ?: 0.0).takeIf { it > 0.0 }?.times(MAX_SMB_HEADROOM) ?: 1.0
        fun maxSmbAt(u: Double) = (u / maxScale).coerceIn(0.0, 1.0).toFloat()
        return SmbChain(
            needed = df.to2Decimal(needed),
            negative = needed <= 0.0,
            given = given,
            half = if (ran || needed < 0.0) df.to2Decimal(half) else "",
            maxSmb = maxBolus?.let { df.to2Decimal(it) }.orEmpty(),
            limited = if (ran && limited != null) df.to2Decimal(limited) else "",
            cut = ran && maxBolus != null && half > maxBolus,
            // Only when an SMB was worked out: with needed ≤ 0 the stored micro bolus is negative
            steps = if (ran && smb != null && step != null) (smb / step).roundToInt().toString() else "",
            step = step?.let { df.to2Decimal(it) }.orEmpty(),
            smb = if (ran && smb != null) df.to2Decimal(smb) else "",
            roundedDown = if (rounded > 0.0) df.to2Decimal(rounded) else "",
            minutes = d?.smbMinutes?.toString().orEmpty(),
            // Both settings, to show which one was used: the minutes of the run are one of them
            smbMinutes = settingMinutes?.first?.toString().orEmpty(),
            uamMinutesSetting = settingMinutes?.second?.toString().orEmpty(),
            // round(current basal × minutes ÷ 60, 1) = maxBolus. The basal is the algorithm's input: master only.
            currentBasal = currentBasal?.let { df.to2Decimal(it) }.orEmpty(),
            uamMinutes = uamFlag == true,
            iob = uamCheck?.get(0).orEmpty(),
            cob = uamCheck?.get(1).orEmpty(),
            ic = uamCheck?.get(2).orEmpty(),
            mealInsulin = uamCheck?.get(3).orEmpty(),
            checkZero = fraction(0.0, checkLo, checkHi),
            iobFraction = if (uamCheck != null && iob != null) fraction(iob, checkLo, checkHi) else 0f,
            mealInsulinFraction = mealInsulin?.let { fraction(it, checkLo, checkHi) } ?: 0f,
            approx = limited != null && step != null && smb != null && df.to2Decimal(floor(round(limited, 2) / step + 1e-9) * step) != df.to2Decimal(smb),
            zero = SMB_ZERO.toFloat(),
            neededFraction = at(needed),
            halfFraction = if (ran || needed < 0.0) at(half) else at(0.0),
            maxFraction = maxBolus?.let { at(it) },
            limitedFraction = if (ran && limited != null) at(limited) else at(0.0),
            smbFraction = if (ran && smb != null) at(smb) else at(0.0),
            stepCount = if (ran && smb != null && step != null) (smb / step).roundToInt() else 0,
            maxSmbExact = exactMax?.let { df.to3Decimal(it) }.orEmpty(),
            maxSmbExactFraction = exactMax?.let { maxSmbAt(it) } ?: 0f,
            maxSmbRoundedFraction = maxBolus?.let { maxSmbAt(it) } ?: 0f,
            maxSmbSteps = maxBolus?.let { (it / MAX_SMB_STEP).roundToInt() } ?: 0
        )
    }

    /**
     * After which part of the dialog the run decided, in the order of `DetermineBasalSMB`: the title of the box in the
     * decision line and the tone of the line. [title] is the title of the state box, used where it says it best.
     */
    internal fun decision(d: RtDetails?, given: Boolean, chain: SmbChain?, title: String): Triple<SmbDecisionAt, String, DecisionTone> {
        val rh = source.rh
        val state = smbState(d)
        return when {
            d == null                                -> Triple(SmbDecisionAt.TOP, title, DecisionTone.NEUTRAL)
            // The loop mode or the limits: decided before the run
            state == SmbState.OFF && d.microBolusAllowed == false -> Triple(SmbDecisionAt.BEFORE_RUN, title, DecisionTone.STOP)
            // The conditions of the run (temp target, COB): decided before the predictions
            state == SmbState.OFF                    -> Triple(SmbDecisionAt.TOP, title, DecisionTone.STOP)
            // The guard is checked before max delta
            state == SmbState.BLOCKED                -> Triple(if (d.smbBlockedByGuard == true) SmbDecisionAt.GUARD else SmbDecisionAt.DELTA, title, DecisionTone.STOP)
            state == SmbState.NOT_REACHED            -> Triple(
                when {
                    d.lowGuardZeroTemp == true || d.cancelBeforeHour == true -> SmbDecisionAt.GUARD
                    // Eventual BG below min BG: the low path, before the delta checks; the lane of the guard block shows it
                    d.lowTempInsulinReq != null || d.basalRising == true || d.naiveBelow40 == true -> SmbDecisionAt.GUARD
                    d.basalIobAboveMax == true                              -> SmbDecisionAt.IOB
                    else                                                    -> SmbDecisionAt.DELTA
                },
                title,
                DecisionTone.STOP
            )
            chain?.negative == true                  -> Triple(SmbDecisionAt.SMB, title, DecisionTone.STOP)
            chain != null && chain.step.isNotEmpty() && chain.stepCount == 0 -> Triple(SmbDecisionAt.SMB, title, DecisionTone.STOP)
            d.smbTooSoon == true                     -> Triple(SmbDecisionAt.END, rh.gs(UiStrings.chip_details_decision_wait), DecisionTone.STOP)
            given                                    -> Triple(SmbDecisionAt.END, title, DecisionTone.GO)
            else                                     -> Triple(SmbDecisionAt.END, title, DecisionTone.NEUTRAL)
        }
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

        /** The needed → SMB bars: 0 at 12 % of the width. */
        private const val SMB_ZERO = 0.12

        /** Max SMB is rounded to 0.1 U: `round( … , 1 )` in `DetermineBasalSMB`. */
        private const val MAX_SMB_STEP = 0.1

        /** Room after the larger of the exact and the rounded max SMB on their bars. */
        private const val MAX_SMB_HEADROOM = 1.25

        /** The max IOB bars: 0 at 15 % of the width, max IOB (bar 1) or the insulin needed (bar 2) at 80 %. */
        private const val IOB_ZERO = 0.15
        private const val IOB_MAX_AT = 0.8

        /** The zoomed max IOB bar ends 15 % past IOB + the insulin needed. */
        private const val IOB_ZOOM_HEADROOM = 1.15

        /** Width of one SMB column of the last hour, as a share of the hour (about 1 min). */
        private const val COLUMN_WIDTH = 0.016f

        /** The top of the SMB chart in U when there was no SMB. */
        private const val EMPTY_TOP_U = 1.0
    }

    /**
     * The SMB interval: too soon after the last bolus, the SMB may go from `last bolus + interval − tolerance` on
     * ([SmbIntervalGate.tooSoon]). Always there: when it does not hold the SMB back it says so.
     */
    private fun wait(d: RtDetails?, runTime: Long?): SmbWait {
        val rh = source.rh
        val relevant = d?.smbTooSoon == true
        val interval = d?.smbIntervalMinutes
        val title = interval?.takeIf { relevant }?.let { rh.gs(UiStrings.chip_details_smb_too_soon, it) } ?: rh.gs(UiStrings.chip_details_smb_wait_not_relevant)
        // The interval and the last bolus are stored only when the run came to the interval check
        val last = d?.lastBolusTime ?: return SmbWait(title, relevant = relevant)
        val from = last + T.mins((interval ?: 0).toLong()).msecs() - SmbIntervalGate.TOLERANCE_MS
        if (from <= last || runTime == null) return SmbWait(title, relevant = relevant)
        return SmbWait(
            relevant = relevant,
            title = title,
            elapsed = fraction(runTime.toDouble(), last.toDouble(), from.toDouble()),
            lastBolus = rh.gs(UiStrings.chip_details_last_bolus_at, source.dateUtil.timeString(last)),
            smbFrom = rh.gs(UiStrings.chip_details_smb_from, source.dateUtil.timeString(from))
        )
    }
}
