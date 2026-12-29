package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.time.T
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.KeepRule
import app.aaps.core.interfaces.aps.OapsProfile
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.aps.RtDetails
import app.aaps.core.interfaces.aps.TempBasalPath
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.overview.graph.BasalGraphData
import app.aaps.core.interfaces.overview.graph.GraphDataPoint
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.UnitDoubleKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.extensions.toStringFull
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Builds the temp basal dialog from the newest loop result. The sums are shown only for the path
 * `DetermineBasalSMB` really took ([TempBasalPath]): the high temp, or the SMB low temp. Any other
 * path shows the bars and the algorithm's reason.
 */
@Inject
class TbrDetailsBuilder(
    private val persistenceLayer: PersistenceLayer,
    private val profileFunction: ProfileFunction,
    private val preferences: Preferences,
    private val dateUtil: DateUtil,
    private val source: ChipDetailsSource,
    private val autosensDetailsBuilder: AutosensDetailsBuilder
) {

    suspend fun build(basalGraph: BasalGraphData?): TbrDetailsUiState {
        val now = dateUtil.now()
        val profile = profileFunction.getProfile()
        val runningText = persistenceLayer.getTemporaryBasalActiveAt(now)?.let { tb -> profile?.let { tb.toStringFull(it, dateUtil, source.rh) } }
        return build(source.loopRun(), profile?.getBasal(), runningText, basalGraph, autosensDetailsBuilder.currentRatioSource())
    }

    /**
     * @param run the newest loop run, null when there is none
     * @param profileBasal the current profile basal in U/h, null without a profile
     * @param runningTempText the temp basal running now, as the old text dialog showed it
     * @param ratioSource where the ratio of the run comes from (autosens, TDD, temp target), null when not known
     */
    internal fun build(
        run: LoopRunInfo?,
        profileBasal: Double?,
        runningTempText: String?,
        basalGraph: BasalGraphData?,
        ratioSource: AutosensDetailsBuilder.RatioSource? = null
    ): TbrDetailsUiState {
        val rh = source.rh
        val df = source.decimalFormatter
        val rt = run?.rt
        val d = rt?.details
        // The basal the algorithm used: on the master its input, on a client the current profile basal
        val basal = run?.oapsProfile?.current_basal ?: profileBasal
        val maxSafe = d?.maxSafeBasal
        val requested = d?.requestedRate
        val path = d?.tempBasalPath
        val cancelled = run?.cancel == true
        // The temp after the constraints, as the loop sent it (or would have sent it). A cancel has no bar.
        val rate = run?.tempRate?.takeIf { !cancelled }
        val duration = run?.tempDuration
        val tempSet = run?.tempSet == true
        val smbGiven = run?.smbGiven
        val runTime = run?.time
        val lines = buildList {
            basal?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.base_basal_rate_label), source.rateUnits(it)))) }
            d?.algorithmBasal?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(UiStrings.chip_details_basal_in_algorithm), source.rateUnits(it)))) }
            runningTempText?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.temp_basal), it), LineEmphasis.VALUE)) }
            if (isEmpty()) add(source.noDataLine())
        }
        val algorithmBasal = d?.algorithmBasal
        val smbActive = d?.maxBolus != null
        val noSmb = noSmbRate(rt, rate, requested, maxSafe)
        val noSmbValue = noSmb?.rate
        // The temp that runs after this run when it kept the running one (an old run did not store it: the temp running now, master only)
        val keptRate = if (rt?.rate == null && !cancelled) d?.keepTempRate ?: run?.currentTemp?.rate else null
        val keptMinutes = if (keptRate != null) d?.keepTempMinutes ?: run?.currentTemp?.duration else null
        val top = listOfNotNull(basal, algorithmBasal, rate, keptRate, requested, maxSafe).maxOrNull()?.coerceAtLeast(0.1)?.times(BAR_HEADROOM) ?: 1.0
        fun bar(r: Double) = BarValue(df.to2Decimal(r), fraction(r, 0.0, top))
        // A bar with the minutes of its temp, e.g. "0.00 · 30m"
        fun withMinutes(b: BarValue, minutes: Int?) = if (minutes == null || minutes <= 0) b else b.copy(text = rh.gs(UiStrings.chip_details_rate_minutes, b.text, minutes))
        // A client knows the master's result, but not its inputs: the basal here is the client's own profile basal
        val basalApprox = source.isClient
        val capped = requested != null && maxSafe != null && requested > maxSafe
        val target = rt?.targetBG
        val ratio = rt?.sensitivityRatio
        val ratioLabel = rh.gs(
            when (ratioSource) {
                AutosensDetailsBuilder.RatioSource.AUTOSENS    -> UiStrings.chip_details_autosens
                AutosensDetailsBuilder.RatioSource.TDD         -> UiStrings.chip_details_algorithm_autosens_tdd
                AutosensDetailsBuilder.RatioSource.TEMP_TARGET -> CoreUiStrings.temporary_target
                else                                           -> UiStrings.chip_details_ratio_label
            }
        )
        // basal = round_basal(profile basal × sensitivityRatio), DetermineBasalSMB
        val basalSum = if (basal != null && ratio != null && algorithmBasal != null)
            TbrBasalSum(
                profile = df.to2Decimal(basal),
                ratio = df.to2Decimal(ratio),
                ratioLabel = ratioLabel,
                algorithm = df.to2Decimal(algorithmBasal),
                approx = basalApprox || df.to2Decimal(round(basal, 2) * round(ratio, 2)) != df.to2Decimal(algorithmBasal)
            ) else null
        // The SMB average line: avg( naive , IOB ↓ ) against the target, only when the SMB part ran
        val smbLowTemp = if (smbActive) {
            val naive = d.naiveEventualBG
            val minIob = d.minIOBPredBG
            if (naive != null && minIob != null && target != null) {
                // (naive + min IOB) ÷ 2 against target: how much basal the SMB path holds back
                val avg = (naive + minIob) / 2
                val values = listOf(naive, minIob, avg, target)
                val margin = ((values.max() - values.min()) * 0.1).coerceAtLeast(5.0)
                fun at(mgdl: Double) = fraction(mgdl, values.min() - margin, values.max() + margin)
                // The sign comes from the numbers; what happened comes from the path
                val below = avg < target
                val lowTempSet = path == TempBasalPath.SMB_LOW_TEMP
                // Below target but no low temp: the SMB was under one pump step, or the time rounded to 0 min
                val micro = d.microBolus
                val step = d.bolusIncrement
                val req = rt.insulinReq
                val note = when {
                    !below || lowTempSet                                                                   -> ""
                    req != null && req > 0.0 && micro != null && step != null && micro < step              -> rh.gs(UiStrings.chip_details_smb_below_step)
                    else                                                                                   -> rh.gs(UiStrings.chip_details_smb_hold_zero)
                }
                val (avgText, targetText) = source.bgPair(avg, target)
                TbrSmbLowTemp(
                    naive = source.bg(naive),
                    minIob = source.bg(minIob),
                    target = targetText,
                    average = avgText,
                    naiveFraction = at(naive),
                    minIobFraction = at(minIob),
                    averageFraction = at(avg),
                    targetFraction = at(target),
                    belowTarget = below,
                    lowTempSet = lowTempSet,
                    note = note
                )
            } else null
        } else null
        // "Not given" only when the high temp asked for more than max basal (the SMB low temp also stores the
        // rate asked for, but does not use it), and no SMB went out in this run: an SMB gives that insulin anyway
        val notGiven = if (capped && path == TempBasalPath.HIGH_TEMP && smbGiven == null) TbrNotGiven(fraction(requested, 0.0, top), source.insulinUnits((requested - maxSafe) * 0.5)) else null
        val route = if (d != null && rt.bg != null) route(rt, d) else null
        val isf = if (rt != null && d != null) isfSource(rt, d, run?.oapsProfile, ratioLabel) else null
        val found = if (d != null && rt.bg != null) situation(rt, d) else null
        val calc = if (found != null && run != null && d != null) calc(found.first, run, d, basal, basalApprox, maxSafe, isf) else null
        val state = tbrState(run)
        return TbrDetailsUiState(
            lines = lines,
            timer = runTime?.let { source.loopTimer(it, dateUtil.now()) },
            profileBasal = basal?.let { bar(it) },
            algorithmBasal = algorithmBasal?.let { bar(it) },
            tempBar = when {
                rate != null     -> withMinutes(bar(rate), duration)
                keptRate != null -> withMinutes(bar(keptRate), keptMinutes)
                else             -> null
            },
            tempSet = tempSet,
            cancelled = cancelled,
            maxBasalFraction = maxSafe?.let { fraction(it, 0.0, top) },
            maxBasal = maxSafe?.let { source.rateUnits(it) }.orEmpty(),
            basalSum = basalSum,
            prediction = rt?.let { prediction(it, runTime ?: 0L) },
            state = state,
            decisionAt = found?.second ?: TbrDecisionAt.TOP,
            guardBar = d?.let { guardBar(rt, it) },
            // Min delta is always shown; grey when this run did not use it, with why it is used or not
            delta = d?.let { deltaCheck(rt, it, tempBasal = true) }?.let { check ->
                val (used, note) = minDeltaUse(route, d)
                check.copy(minUsed = used, minNote = note)
            },
            mix = if (rt != null && d != null) mix(rt, d) else null,
            lowGuardSkip = if (rt != null && d != null) lowGuardSkip(rt, d, basal) else null,
            iobBar = if (rt != null && d != null) iobBar(rt, d) else null,
            smbLowTemp = smbLowTemp,
            calc = calc,
            isf = isf,
            rateBars = if (found != null && d != null) rateBars(found.first, rt, d, basal, maxSafe) else null,
            basal = if (runTime == null || basal == null) null
            else basalChart(basalGraph, basal, if (tempSet) rate else null, duration, if (smbActive) noSmbValue else null, noSmb?.approx == true, runTime),
            // The algorithm's own words, where no calculation explains the result
            reason = rt?.reason?.toString().orEmpty().takeIf { calc == null }.orEmpty(),
            notGiven = notGiven,
            maxBasalSource = run?.oapsProfile?.let { maxBasalSource(it, maxSafe) },
            decisionTone = decisionTone(run, keptRate, keptMinutes),
            isfKind = if (rt?.runningDynamicIsf == true) IsfKind.VARIABLE else IsfKind.PROFILE,
            isfStep = isfStep(d?.sens, run?.oapsProfile?.sens)
        )
    }

    /** Red for a zero temp (set or kept), blue for any other rate or a cancel (the basal runs), grey without a run with data. */
    private fun decisionTone(run: LoopRunInfo?, keptRate: Double?, keptMinutes: Int?): DecisionTone {
        val rt = run?.rt
        val set = rt?.rate
        return when {
            rt?.details == null || rt.bg == null -> DecisionTone.NEUTRAL
            run.cancel                           -> DecisionTone.BASAL
            set != null                          -> if (set <= 0.0) DecisionTone.STOP else DecisionTone.BASAL
            keptRate != null && keptRate <= 0.0 && (keptMinutes ?: 0) > 0 -> DecisionTone.STOP
            else                                 -> DecisionTone.BASAL
        }
    }

    /**
     * The situation of this run, in the order `DetermineBasalSMB` checks them, and the part after which it decided.
     * Null when the run did not reach the temp basal part (CGM error, aborted run) or did not store it.
     */
    internal fun situation(rt: RT, d: RtDetails): Pair<TbrSituation, TbrDecisionAt>? {
        val smb = d.maxBolus != null
        return when {
            d.lowGuardZeroTemp == true                         -> TbrSituation.LOW_GUARD to TbrDecisionAt.GUARD
            d.cancelBeforeHour == true                         -> TbrSituation.CANCEL_HOUR to TbrDecisionAt.GUARD
            d.naiveBelow40 == true                             -> TbrSituation.NAIVE_40 to TbrDecisionAt.DELTA
            d.basalRising == true                              -> TbrSituation.RISING to TbrDecisionAt.DELTA
            // A zero temp of the low path stores its minutes; a rate of 0 or less for 30 min does not
            d.lowTempInsulinReq != null                        ->
                (if (d.zeroTempMinutes != null && d.worstCaseInsulinReq != null) TbrSituation.LOW_ZERO else TbrSituation.LOW_TEMP) to TbrDecisionAt.DELTA
            d.basalDeltaBelowExpected == true                  -> TbrSituation.DELTA_BELOW to TbrDecisionAt.DELTA
            d.basalInRange == true                             -> TbrSituation.IN_RANGE to TbrDecisionAt.IN_RANGE
            d.basalIobAboveMax == true                         -> TbrSituation.IOB_MAX to TbrDecisionAt.IOB
            d.tempBasalPath == TempBasalPath.SMB_LOW_TEMP      ->
                (if ((d.smbHoldBackMinutes ?: 0) >= SMB_LOW_TEMP_MINUTES) TbrSituation.SMB_ZERO else TbrSituation.SMB_LOW) to TbrDecisionAt.SMB
            d.tempBasalPath == TempBasalPath.HIGH_TEMP         -> {
                val needed = highNeeded(rt, d)
                val situation = when {
                    needed != null && needed < 0.0 -> TbrSituation.HIGH_NEGATIVE
                    smb                            -> TbrSituation.HIGH_WITH_SMB
                    else                           -> TbrSituation.HIGH_NO_SMB
                }
                situation to if (smb) TbrDecisionAt.SMB else TbrDecisionAt.IOB
            }
            else                                               -> null
        }
    }

    /** The insulin needed the high temp is made from: after the max IOB limit when it cut it. */
    private fun highNeeded(rt: RT, d: RtDetails): Double? = if (d.maxIobLimited == true) rt.insulinReq else d.insulinReqUncapped

    /** The calculation of [situation]: the checks, the needed insulin, the rate and the minutes, as the run made them. */
    private fun calc(situation: TbrSituation, run: LoopRunInfo, d: RtDetails, profileBasal: Double?, basalApprox: Boolean, maxSafe: Double?, isf: TbrIsfSource?): TbrCalc {
        val rt = run.rt
        val algorithmBasal = d.algorithmBasal
        // The rate the loop sent, in the pump's steps; not for a kept or cancelled temp
        val pump = run.tempRate?.takeIf { !run.cancel && rt.rate != null }
        fun steps(needed: Double?, raw: Double?) = if (algorithmBasal != null && raw != null) rateSteps(algorithmBasal, needed, raw, maxSafe, pump) else null
        val basalRate = steps(null, algorithmBasal)
        val needed = needed(rt)?.copy(isfSource = isf)
        val keep = keep(d, run.time)
        // The rate is the profile basal and skip neutral temps is on: the running temp is cancelled
        val notes = if (run.cancel && d.cancelBeforeHour != true) listOf(source.rh.gs(UiStrings.chip_details_calc_neutral_cancel)) else emptyList()
        fun minutes(insulin: Double?, kind: MinutesKind, stored: Int?) = insulin?.let { minutesSteps(it, profileBasal, kind, stored, basalApprox) }
        return when (situation) {
            TbrSituation.LOW_GUARD     -> TbrCalc(situation, lowGuard = lowGuard(rt), minutes = minutes(d.worstCaseInsulinReq, MinutesKind.LOW_GUARD, d.zeroTempMinutes), notes = notes, keep = keep)
            TbrSituation.CANCEL_HOUR   -> TbrCalc(situation)
            TbrSituation.NAIVE_40      -> TbrCalc(situation, checks = listOfNotNull(deltaKindCheck(d, TbrCheckKind.RISING), naiveCheck(d)), fixedMinutes = true, notes = notes, keep = keep)
            TbrSituation.RISING        -> TbrCalc(situation, checks = listOfNotNull(deltaKindCheck(d, TbrCheckKind.RISING)), rate = basalRate, fixedMinutes = true, notes = notes, keep = keep)
            TbrSituation.DELTA_BELOW   -> TbrCalc(situation, checks = listOfNotNull(deltaKindCheck(d, TbrCheckKind.DELTA_BELOW)), rate = basalRate, fixedMinutes = true, notes = notes, keep = keep)
            TbrSituation.IN_RANGE      -> TbrCalc(situation, checks = listOfNotNull(inRangeCheck(rt, d)), rate = basalRate, fixedMinutes = true, notes = notes, keep = keep)
            TbrSituation.IOB_MAX       -> TbrCalc(situation, checks = listOfNotNull(iobCheck(rt, d)), rate = basalRate, fixedMinutes = true, notes = notes, keep = keep)
            TbrSituation.LOW_TEMP      -> TbrCalc(situation, needed = needed, rate = steps(d.lowTempInsulinReq, d.requestedRate), fixedMinutes = true, notes = notes, keep = keep)
            TbrSituation.LOW_ZERO      -> TbrCalc(
                situation,
                needed = needed,
                rate = steps(d.lowTempInsulinReq, d.requestedRate),
                naive = naiveNeed(rt, d),
                minutes = minutes(d.worstCaseInsulinReq, MinutesKind.LOW_TEMP, d.zeroTempMinutes),
                notes = notes,
                keep = keep
            )
            TbrSituation.SMB_ZERO      -> TbrCalc(situation, hold = holdBack(rt, d, low = false), minutes = minutes(d.smbHoldBackInsulin, MinutesKind.SMB, rt.duration), notes = notes)
            TbrSituation.SMB_LOW       -> TbrCalc(situation, hold = holdBack(rt, d, low = true), minutes = minutes(d.smbHoldBackInsulin, MinutesKind.SMB, d.smbHoldBackMinutes), fixedMinutes = true, notes = notes)
            TbrSituation.HIGH_NO_SMB, TbrSituation.HIGH_WITH_SMB, TbrSituation.HIGH_NEGATIVE ->
                // Without the needed insulin there is no sum to show (an old run did not store the limited one)
                TbrCalc(situation, needed = needed, rate = highNeeded(rt, d)?.let { steps(it, d.requestedRate) }, fixedMinutes = true, notes = notes, keep = keep)
        }
    }

    /** How long a zero temp is on each path: the shortest and longest temp and the end of the rounding picture. */
    internal enum class MinutesKind(val lo: Int, val hi: Int) {

        /** Low glucose suspend: 30 to 120 min. */
        LOW_GUARD(30, 120),

        /** The zero temp of the low path: 0 to 120 min, and below 0 min becomes 0. */
        LOW_TEMP(0, 120),

        /** The SMB hold back: from 30 min 0 to 60 min; under 30 min a lower rate (no steps of 30). */
        SMB(0, 60)
    }

    /**
     * The minutes as `DetermineBasalSMB` works them out: `round( 60 × U ÷ profile basal )`, then by [kind]. [stored]
     * is what the run stored; when the numbers here do not give it (a client: other basal) the result is "≈".
     * Null when the basal is not known.
     */
    internal fun minutesSteps(insulin: Double, profileBasal: Double?, kind: MinutesKind, stored: Int?, basalApprox: Boolean): TbrMinutesSteps? {
        val b = profileBasal?.takeIf { it > 0.0 } ?: return null
        val df = source.decimalFormatter
        val raw = 60 * insulin / b
        val whole = raw.roundToInt()
        val base = TbrMinutesSteps(
            insulin = df.to2Decimal(insulin),
            basal = approxText(df.to2Decimal(b), basalApprox),
            // Float noise (85.000…1) is not a rounding: compare at the 1 decimal the old row showed
            rounded = round(raw, 1) != whole.toDouble(),
            whole = whole,
            final = whole,
            axis = kind.hi,
            info = source.rh.gs(
                when (kind) {
                    MinutesKind.LOW_GUARD -> UiStrings.chip_details_calc_steps_low_guard
                    MinutesKind.LOW_TEMP  -> UiStrings.chip_details_calc_steps_low_temp
                    MinutesKind.SMB       -> UiStrings.chip_details_calc_steps_smb
                }
            )
        )
        val steps = when {
            kind == MinutesKind.LOW_TEMP && whole < 0              -> base.copy(final = 0, belowZero = true)
            kind == MinutesKind.SMB && whole < SMB_LOW_TEMP_MINUTES -> base.copy(final = max(whole, 0))
            else                                                   -> {
                val stepped = (whole / STEP_MINUTES.toDouble()).roundToInt() * STEP_MINUTES
                base.copy(stepped = stepped, lo = kind.lo, hi = kind.hi, final = min(kind.hi, max(kind.lo, stepped)))
            }
        }
        return steps.copy(approx = basalApprox || (stored != null && stored != steps.final))
    }

    /**
     * The rate: `basal + 2 × needed = raw` ([needed] null: the rate is the basal), then `setTempBasal`: not below 0,
     * not above max basal. [pump] is the rate the loop sent.
     */
    private fun rateSteps(basal: Double, needed: Double?, raw: Double, maxSafe: Double?, pump: Double?): TbrRateSteps {
        val df = source.decimalFormatter
        val clamped = when {
            raw < 0.0                          -> 0.0
            maxSafe != null && raw > maxSafe   -> maxSafe
            else                               -> raw
        }
        return TbrRateSteps(
            basal = df.to2Decimal(basal),
            needed = needed?.let { df.to2Decimal(it) },
            raw = df.to2Decimal(raw),
            rawApprox = needed != null && df.to2Decimal(round(basal, 2) + 2 * round(needed, 2)) != df.to2Decimal(raw),
            maxBasal = maxSafe?.let { df.to2Decimal(it) },
            clamped = df.to2Decimal(clamped),
            cut = maxSafe != null && raw > maxSafe,
            raised = raw < 0.0,
            pump = pump?.let { df.to2Decimal(it) }
        )
    }

    /** The low path zero temp: `( target − naive ) ÷ ISF = U to make up`. Null when a value is not stored. */
    private fun naiveNeed(rt: RT, d: RtDetails): TbrNaiveNeed? {
        val target = rt.targetBG ?: return null
        val naive = d.naiveEventualBG ?: return null
        val sens = d.sens ?: return null
        val insulin = d.worstCaseInsulinReq ?: return null
        return TbrNaiveNeed(source.bg(target), source.bg(naive), source.bg(sens), source.decimalFormatter.to2Decimal(insulin))
    }

    /**
     * The SMB hold back: `( target − avg( naive , IOB ↓ ) ) ÷ ISF = held back`, and with [low] the lower rate
     * `basal × ( 30 − minutes ) ÷ 30`, rounded to 0.01 U/h. Null when a value is not stored.
     */
    private fun holdBack(rt: RT, d: RtDetails, low: Boolean): TbrHoldBack? {
        val target = rt.targetBG ?: return null
        val naive = d.naiveEventualBG ?: return null
        val minIob = d.minIOBPredBG ?: return null
        val sens = d.sens ?: return null
        val insulin = d.smbHoldBackInsulin ?: return null
        val df = source.decimalFormatter
        val lowRate = if (!low) null else {
            val basal = d.algorithmBasal
            val minutes = d.smbHoldBackMinutes
            val rate = d.smbLowTempRate
            if (basal != null && minutes != null && rate != null)
                TbrLowRate(df.to2Decimal(basal), minutes.toString(), df.to2Decimal(rate), rounded = basal * (SMB_LOW_TEMP_MINUTES - minutes) / SMB_LOW_TEMP_MINUTES != rate)
            else null
        }
        return TbrHoldBack(source.bg(target), source.bg((naive + minIob) / 2), source.bg(sens), df.to2Decimal(insulin), lowRate)
    }

    /** The temp as asked and as the pump got it, for [situation]. Null when a value is not stored. */
    private fun rateBars(situation: TbrSituation, rt: RT, d: RtDetails, profileBasal: Double?, maxSafe: Double?): TbrRateBars? {
        val algorithmBasal = d.algorithmBasal
        val requested = d.requestedRate
        return when (situation) {
            TbrSituation.LOW_GUARD, TbrSituation.LOW_ZERO -> d.worstCaseInsulinReq?.let { u -> d.zeroTempMinutes?.takeIf { it > 0 }?.let { zeroBars(u, profileBasal, it) } }
            TbrSituation.SMB_ZERO, TbrSituation.SMB_LOW   -> holdBars(d, profileBasal, lowTempSet = true, rt.rate, rt.duration)
            TbrSituation.CANCEL_HOUR                      -> null
            TbrSituation.NAIVE_40                         -> algorithmBasal?.let { noSmbBars(it, 0.0, maxSafe) }
            TbrSituation.RISING, TbrSituation.DELTA_BELOW, TbrSituation.IN_RANGE, TbrSituation.IOB_MAX -> algorithmBasal?.let { noSmbBars(it, it, maxSafe) }
            TbrSituation.LOW_TEMP                         -> if (algorithmBasal != null && requested != null) noSmbBars(algorithmBasal, requested, maxSafe)?.copy(
                askedInfo = source.rh.gs(UiStrings.chip_details_low_asked_info, source.rh.gs(CoreUiStrings.pump_base_basal_rate, requested.coerceAtLeast(0.0)))
            ) else null
            TbrSituation.HIGH_NO_SMB, TbrSituation.HIGH_WITH_SMB, TbrSituation.HIGH_NEGATIVE ->
                if (algorithmBasal != null && requested != null) noSmbBars(algorithmBasal, requested, maxSafe) else null
        }
    }

    /** How the ISF of this run is made. Null when the run did not store it. */
    private fun isfSource(rt: RT, d: RtDetails, profile: OapsProfile?, ratioLabel: String): TbrIsfSource? {
        val sens = d.sens ?: return null
        val dynamic = rt.runningDynamicIsf
        val ratio = rt.sensitivityRatio
        // Without dynamic ISF: round( profile ISF ÷ ratio , 1 ), DetermineBasalSMB
        val profileSens = profile?.sens?.takeIf { !dynamic }
        return TbrIsfSource(
            isf = source.bg(sens),
            profile = profileSens?.let { source.bg(it) },
            ratio = ratio?.let { source.decimalFormatter.to2Decimal(it) },
            ratioLabel = ratioLabel,
            approx = profileSens != null && ratio != null && ratio > 0.0 && source.bg(profileSens / ratio) != source.bg(sens),
            dynamic = dynamic,
            // With dynamic ISF the needed sums divide by the future ISF
            future = listOfNotNull(d.insulinReqSens, d.lowTempSens).firstOrNull { dynamic && it != sens }?.let { source.bg(it) }
        )
    }

    /** BG below the low limit, but no zero temp: IOB below −basal × 20 ÷ 60 and BG rises. Null otherwise. */
    private fun lowGuardSkip(rt: RT, d: RtDetails, profileBasal: Double?): TbrLowGuardSkip? {
        if (d.lowGuardSkipped != true) return null
        val b = profileBasal ?: return null
        val iob = rt.IOB ?: return null
        val minDelta = d.minDelta ?: return null
        val expected = d.expectedDelta ?: return null
        val df = source.decimalFormatter
        return TbrLowGuardSkip(df.to2Decimal(b), df.to2Decimal(-b * LOW_GUARD_SKIP_MINUTES / 60), df.to2Decimal(iob), source.deviation(minDelta), source.deviation(expected))
    }

    /**
     * The rate without SMB ([rate] null when not known). [fromSum] is false when it is the basal (not
     * basal + 2 × needed); [approx] when the temp running at the run could change it, which is not stored.
     */
    private data class NoSmbRate(val rate: Double?, val fromSum: Boolean, val approx: Boolean)

    /**
     * The rate without SMB. Without an SMB part in the run it is the rate that was set. With one, it is what
     * `DetermineBasalSMB` would have set with SMB off: the basal (up to max basal) when BG is lower than
     * expected (min delta < expected delta) or in range (min(eventual, minPredBG) < max BG), else
     * basal + 2 × needed. When the SMB part set no low temp, the run went on to that same high temp: then it is
     * the rate that was set. Otherwise basal + 2 × needed up to max basal, not below 0, "≈": `setTempBasal`
     * may keep the running temp, which is not stored.
     */
    private fun noSmbRate(rt: RT?, rate: Double?, requested: Double?, maxSafe: Double?): NoSmbRate? {
        val d = rt?.details ?: return null
        if (d.maxBolus == null) return NoSmbRate(rate, fromSum = true, approx = false)
        val minDelta = d.minDelta
        val expected = d.expectedDelta
        val maxBg = d.maxBg
        val eventual = rt.eventualBG
        val minPred = d.minPredBG
        val basalBranch = (minDelta != null && expected != null && minDelta < expected) ||
            (eventual != null && minPred != null && maxBg != null && min(eventual, minPred) < maxBg)
        return when {
            basalBranch                                 -> NoSmbRate(d.algorithmBasal?.let { b -> min(b, maxSafe ?: b) }, fromSum = false, approx = true)
            d.tempBasalPath == TempBasalPath.HIGH_TEMP -> NoSmbRate(rate, fromSum = true, approx = false)
            else                                        -> NoSmbRate(requested?.let { min(it, maxSafe ?: it).coerceAtLeast(0.0) }, fromSum = true, approx = true)
        }
    }

    /** "≈ text" when [approx]. */
    private fun approxText(text: String, approx: Boolean) = if (approx) source.rh.gs(UiStrings.chip_details_approx_value, text) else text

    /** What the temp basal of this run is, and why: the state box. */
    private fun tbrState(run: LoopRunInfo?): StateBoxState {
        val rh = source.rh
        val rt = run?.rt
        val d = rt?.details
        // The title says what is set: "Zero temp · 0.00 U/h · 60 min"
        val set = rt?.rate?.takeIf { !run.cancel }?.let { rateTime(it, rt.duration ?: 0) }
        fun box(title: TextRef, reason: TextRef?, tone: StateTone) =
            StateBoxState(set?.let { rh.gs(UiStrings.chip_details_state_with_rate, rh.gs(title), it) } ?: rh.gs(title), reason?.let { rh.gs(it) }.orEmpty(), tone)
        val basal = d?.algorithmBasal
        val rate = rt?.rate
        val reason = when {
            d == null                                   -> null
            d.lowGuardZeroTemp == true                  -> UiStrings.chip_details_state_lgs
            d.naiveBelow40 == true                      -> UiStrings.chip_details_state_naive_40
            d.basalRising == true                       -> UiStrings.chip_details_state_rising
            d.lowTempInsulinReq != null                 -> UiStrings.chip_details_state_low_temp
            d.basalDeltaBelowExpected == true           -> UiStrings.chip_details_state_delta
            d.basalInRange == true                      -> UiStrings.chip_details_state_in_range
            d.basalIobAboveMax == true                  -> UiStrings.chip_details_state_iob_max
            d.tempBasalPath == TempBasalPath.SMB_LOW_TEMP -> UiStrings.chip_details_state_smb_low
            d.tempBasalPath == TempBasalPath.HIGH_TEMP  -> if (basal != null && rate != null && rate < basal) UiStrings.chip_details_state_needed_negative else UiStrings.chip_details_state_high
            else                                        -> null
        }
        return when {
            d == null || rt.bg == null -> box(UiStrings.chip_details_state_no_bg_title, UiStrings.chip_details_no_bg_run, StateTone.NEUTRAL)
            run.cancel                 -> box(UiStrings.chip_details_state_cancel_title, reason, StateTone.NEUTRAL)
            rate == null               -> {
                // The rate that keeps running, after the reason (master only)
                val why = rh.gs(reason ?: UiStrings.chip_details_state_keep_reason)
                // The temp as the run saw it; an older run did not store it: the temp running now (master only)
                val tempRate = d.keepTempRate ?: run.currentTemp?.rate
                val tempMinutes = d.keepTempMinutes ?: run.currentTemp?.duration
                val running = if (tempRate != null && tempMinutes != null && tempMinutes > 0) rateTime(tempRate, tempMinutes) else null
                val text = when {
                    running != null                       -> rh.gs(UiStrings.chip_details_keep_running, why, running)
                    tempMinutes != null || tempRate != null -> rh.gs(UiStrings.chip_details_keep_no_temp, why)
                    else                                  -> why
                }
                val title = rh.gs(UiStrings.chip_details_state_keep_title)
                StateBoxState(running?.let { rh.gs(UiStrings.chip_details_state_with_rate, title, it) } ?: title, text, StateTone.NEUTRAL)
            }
            d.lowGuardZeroTemp == true -> box(UiStrings.chip_details_state_zero_title, reason, StateTone.BAD)
            rate <= 0.0                -> box(UiStrings.chip_details_state_zero_title, reason, StateTone.ACTIVE)
            basal != null && rate < basal -> box(UiStrings.chip_details_state_low_title, reason, StateTone.ACTIVE)
            basal != null && rate > basal -> box(UiStrings.chip_details_state_high_title, reason, StateTone.ACTIVE)
            else                       -> box(UiStrings.chip_details_state_basal_title, reason, StateTone.NEUTRAL)
        }
    }

    /**
     * The insulin needed, as the path of this run made it. The low path: `2 × min(0, (eventual − target) ÷ ISF)`
     * (× the delta factor). Every other path: `( min(Pred ↓, eventual) − target ) ÷ ISF`, then `→ max IOB` when
     * max IOB cut it. A path that returned before this sum gets it worked out here ([TbrNeeded.used] false), with
     * the formula of the state the run was in (the low one when eventual BG is below min BG) and the ISF of the
     * run; with dynamic ISF that ISF is "≈", because the algorithm would use future_sens. Null when the run has no
     * details.
     */
    internal fun needed(rt: RT): TbrNeeded? {
        val d = rt.details ?: return null
        val target = rt.targetBG ?: return null
        val eventual = rt.eventualBG ?: return null
        val df = source.decimalFormatter
        notUsedLow(rt)?.let { req ->
            val sens = d.sens ?: return null
            val factor = lowDeltaFactor(d)
            return TbrNeeded(
                lowest = source.bg(eventual),
                target = source.bg(target),
                isf = approxText(source.bg(sens), rt.runningDynamicIsf),
                insulinReq = df.to2Decimal(req),
                insulinReqText = source.insulinUnits(req),
                approx = true,
                lowPath = true,
                deltaFactor = factor?.let { df.to2Decimal(it) },
                deltaFactorSum = factor?.let { deltaFactorSum(rt, d, it) },
                deltaFactorBars = factor?.let { deltaFactorBars(rt, d) },
                lowestIsEventual = true,
                eventualSum = eventualSum(rt, d)
            )
        }
        d.lowTempInsulinReq?.let { req ->
            val sens = d.lowTempSens?.takeIf { it > 0.0 } ?: return null
            val factor = d.lowTempDeltaFactor
            val shown = 2 * min(0.0, (source.bgRounded(eventual) - source.bgRounded(target)) / source.bgRounded(sens)) * (factor?.let { round(it, 2) } ?: 1.0)
            return TbrNeeded(
                lowest = source.bg(eventual),
                target = source.bg(target),
                isf = source.bg(sens),
                insulinReq = df.to2Decimal(req),
                insulinReqText = source.insulinUnits(req),
                approx = df.to2Decimal(shown) != df.to2Decimal(req),
                lowPath = true,
                deltaFactor = factor?.let { df.to2Decimal(it) },
                deltaFactorSum = factor?.let { deltaFactorSum(rt, d, it) },
                deltaFactorBars = factor?.let { deltaFactorBars(rt, d) },
                lowestIsEventual = true,
                eventualSum = eventualSum(rt, d)
            )
        }
        val minPred = d.minPredBG ?: return null
        val lowest = min(minPred, eventual)
        val isf = (d.insulinReqSens ?: d.sens)?.takeIf { it > 0.0 } ?: return null
        val computed = d.insulinReqUncapped
        val insulinReq = computed ?: round((lowest - target) / isf, 2)
        // insulinReq after the max IOB limit: max_iob − IOB. Without it the sum would not show what was used.
        val capped = if (d.maxIobLimited == true) rt.insulinReq ?: return null else null
        val shown = (source.bgRounded(lowest) - source.bgRounded(target)) / source.bgRounded(isf)
        return TbrNeeded(
            lowest = source.bg(lowest),
            target = source.bg(target),
            // Worked out here with dynamic ISF: the algorithm would divide by future_sens, which is not stored
            isf = approxText(source.bg(isf), computed == null && d.insulinReqSens == null && rt.runningDynamicIsf),
            insulinReq = df.to2Decimal(insulinReq),
            insulinReqText = source.insulinUnits(capped ?: insulinReq),
            approx = computed == null || df.to2Decimal(shown) != df.to2Decimal(insulinReq),
            maxIobCap = capped?.let { df.to2Decimal(it) },
            lowestIsEventual = eventual < minPred,
            predLow = predLow(d, rt)
        )
    }

    /**
     * The insulin needed in U that the next step uses: the low path value, else insulinReq after the max IOB
     * limit, else the sum of [needed] for a path that returned before it. Null when not known.
     */
    internal fun neededUnits(rt: RT): Double? {
        val d = rt.details ?: return null
        d.lowTempInsulinReq?.let { return it }
        if (d.maxIobLimited == true) rt.insulinReq?.let { return it }
        d.insulinReqUncapped?.let { return it }
        notUsedLow(rt)?.let { return it }
        val target = rt.targetBG ?: return null
        val eventual = rt.eventualBG ?: return null
        val minPred = d.minPredBG ?: return null
        val isf = (d.insulinReqSens ?: d.sens)?.takeIf { it > 0.0 } ?: return null
        return round((min(minPred, eventual) - target) / isf, 2)
    }

    /**
     * The needed of the low formula, for a run that returned before any needed sum while eventual BG was below
     * min BG (rising faster than expected, naive below 40, or low glucose suspend):
     * `2 × min(0, (eventual − target) ÷ ISF)`, × the delta factor where it applies, each rounded to 0.01 like
     * `DetermineBasalSMB`. Null in every other state, or when an input is missing.
     */
    private fun notUsedLow(rt: RT): Double? {
        val d = rt.details ?: return null
        if (d.lowTempInsulinReq != null || d.insulinReqUncapped != null) return null
        val minBg = d.thresholdMinBg ?: return null
        val eventual = rt.eventualBG ?: return null
        if (eventual >= minBg) return null
        val target = rt.targetBG ?: return null
        val sens = d.sens?.takeIf { it > 0.0 } ?: return null
        val req = round(2 * min(0.0, (eventual - target) / sens), 2)
        return lowDeltaFactor(d)?.let { round(req * it, 2) } ?: req
    }

    /** minDelta ÷ expectedDelta when BG falls only a little (expected < minDelta < 0), as the low temp uses it. */
    private fun lowDeltaFactor(d: RtDetails): Double? {
        val minDelta = d.minDelta ?: return null
        val expected = d.expectedDelta ?: return null
        return if (minDelta < 0 && minDelta > expected) minDelta / expected else null
    }

    /** How Pred ↓ (minPredBG) is made, in the branch `DetermineBasalSMB` took. Null when the run did not store it. */
    internal fun predLow(d: RtDetails, rt: RT): PredLowSource? {
        val minPred = d.minPredBG ?: return null
        val mix = d.minPredBGMix ?: return null
        val avg = d.avgPredBG ?: return null
        val iob = d.minIOBPredBG ?: return null
        val eventual = rt.eventualBG ?: return null
        val uam = d.guardUsesUam ?: return null
        val cob = d.minCOBPredBG
        val ztUam = d.minZTUAMPredBG
        val branch = when {
            d.carbsEntered == true && !uam && cob != null -> PredLowBranch.IOB_COB
            d.carbsEntered == true && cob != null         -> PredLowBranch.IOB_COB_BLEND
            d.carbsEntered == true && uam                 -> PredLowBranch.ZT_UAM
            d.carbsEntered == true                        -> PredLowBranch.GUARD
            uam                                           -> PredLowBranch.IOB_ZT_UAM
            else                                          -> PredLowBranch.IOB
        }
        val share = d.carbsFraction
        val afterAvg = min(mix, avg)
        val maxCob = d.maxCOBPredBG
        val lowest = min(minPred, eventual)
        // How avgPredBG is made: the same tests as `DetermineBasalSMB` (a stored lowest value means the line was made)
        val hasCob = d.minCOBPredBG != null
        val hasUam = d.minUAMPredBG != null
        // Raised to the lowest ZT value when that was higher
        val lifted = d.minZTGuardBG?.takeIf { it == avg }
        val ends = lineEndAverage(rt, d, hasCob, hasUam)
        // All steps on one BG scale, a bit below the lowest value so its bar still shows
        val values = listOfNotNull(iob, cob, ztUam, d.blendedMinPredBG, d.minGuardBG, mix, avg, maxCob, minPred, eventual, ends?.second?.takeIf { lifted != null })
        val (lo, hi) = barScale(values)
        val zero = if (lo < 0.0) fraction(0.0, lo, hi) else 0f
        fun bar(term: PredLowTerm, mgdl: Double, result: Double) = PredLowBar(term, source.bg(mgdl), fraction(mgdl, lo, hi), used = source.bg(mgdl) == source.bg(result))
        fun step(max: Boolean, result: Double, vararg terms: Pair<PredLowTerm, Double?>) =
            PredLowStep(max, terms.mapNotNull { (term, v) -> v?.let { bar(term, it, result) } }, source.bg(result), fraction(result, lo, hi), zero = zero)
        val branchStep = when (branch) {
            PredLowBranch.IOB           -> step(true, mix, PredLowTerm.IOB to iob)
            PredLowBranch.GUARD         -> step(true, mix, PredLowTerm.GUARD to d.minGuardBG)
            PredLowBranch.ZT_UAM        -> step(true, mix, PredLowTerm.ZT_UAM to ztUam)
            PredLowBranch.IOB_COB       -> step(true, mix, PredLowTerm.IOB to iob, PredLowTerm.COB to cob)
            PredLowBranch.IOB_COB_BLEND -> step(true, mix, PredLowTerm.IOB to iob, PredLowTerm.COB to cob, PredLowTerm.BLEND to d.blendedMinPredBG)
            PredLowBranch.IOB_ZT_UAM    -> step(true, mix, PredLowTerm.IOB to iob, PredLowTerm.ZT_UAM to ztUam)
        }
        // Each Pred ↓ bar takes the colour of the value that set it in the step before
        fun PredLowStep.from(origin: PredLowTerm?) = copy(bars = bars.map { if (it.term == PredLowTerm.PRED_LOW) it.copy(origin = origin) else it })
        val branchNamed = branchStep.copy(resultTerm = PredLowTerm.PRED_LOW)
        val avgStep = step(false, afterAvg, PredLowTerm.PRED_LOW to mix, PredLowTerm.AVERAGE to avg).from(branchNamed.origin).copy(resultTerm = PredLowTerm.PRED_LOW)
        val cobStep = maxCob?.let { step(false, minPred, PredLowTerm.PRED_LOW to afterAvg, PredLowTerm.COB_MAX to it).from(avgStep.origin).copy(resultTerm = PredLowTerm.PRED_LOW, final = true) }
        val eventualTerm = when (eventualFrom(rt)) {
            PredictionCurve.IOB -> PredLowTerm.IOB
            PredictionCurve.COB -> PredLowTerm.COB
            PredictionCurve.UAM -> PredLowTerm.ZT_UAM
            PredictionCurve.ZT  -> PredLowTerm.ZT
            null                -> null
        }
        val lowestStep = step(false, lowest, PredLowTerm.PRED_LOW to minPred, PredLowTerm.EVENTUAL to eventual)
            .from((cobStep ?: avgStep).origin)
            .let { s -> s.copy(bars = s.bars.map { if (it.term == PredLowTerm.EVENTUAL) it.copy(origin = eventualTerm) else it }, final = true) }
        return PredLowSource(
            branch = branch,
            cob = cob?.let { source.bg(it) },
            ztUam = ztUam?.let { source.bg(it) },
            blend = d.blendedMinPredBG?.let { source.bg(it) },
            carbsShare = share?.let { percent(it) },
            restShare = share?.let { percent(1 - it) },
            minPred = source.bg(minPred),
            branchStep = branchNamed,
            ztUamCalc = if (ztUam != null) ztUamCalc(rt, d, ztUam) else null,
            average = ends?.let { (parts, value) ->
                predAverage(parts, value, d, avg, hasCob && hasUam, raise = lifted?.let { step(true, avg, PredLowTerm.AVERAGE to value, PredLowTerm.ZT to it) })
            },
            avgStep = if (cobStep == null) avgStep.copy(final = true) else avgStep,
            cobStep = cobStep,
            eventualSum = eventualSum(rt, d),
            lowestStep = lowestStep
        )
    }

    /**
     * The average of the line ends (the values at 4 h), as `DetermineBasalSMB` makes avgPredBG before the raise to ZT ↓:
     * COB and UAM mixed by the carbs left, else ( IOB + COB ) ÷ 2, ( IOB + UAM ) ÷ 2 or IOB alone. The lines and the
     * average. Null when a line end is not stored.
     */
    private fun lineEndAverage(rt: RT, d: RtDetails, hasCob: Boolean, hasUam: Boolean): Pair<List<Pair<PredictionCurve, Double>>, Double>? {
        fun end(line: List<Int>?) = line?.lastOrNull()?.toDouble()
        val iobEnd = end(rt.predBGs?.IOB)
        val cobEnd = end(rt.predBGs?.COB)
        val uamEnd = end(rt.predBGs?.UAM)
        val share = d.carbsFraction
        return when {
            hasCob && hasUam -> {
                if (cobEnd == null || uamEnd == null || share == null) return null
                listOf(PredictionCurve.COB to cobEnd, PredictionCurve.UAM to uamEnd) to (1 - share) * uamEnd + share * cobEnd
            }
            hasCob           -> {
                if (iobEnd == null || cobEnd == null) return null
                listOf(PredictionCurve.IOB to iobEnd, PredictionCurve.COB to cobEnd) to (iobEnd + cobEnd) / 2
            }
            hasUam           -> {
                if (iobEnd == null || uamEnd == null) return null
                listOf(PredictionCurve.IOB to iobEnd, PredictionCurve.UAM to uamEnd) to (iobEnd + uamEnd) / 2
            }
            else             -> {
                if (iobEnd == null) return null
                listOf(PredictionCurve.IOB to iobEnd) to iobEnd
            }
        }
    }

    /**
     * How avgPredBG is made from the line ends ([parts], average [value]); [mixed]: COB and UAM by the carbs left. Then
     * raised to ZT ↓ ([raise], as bars). The stored lines are rounded and cut, so "≈" when their ends do not give the
     * stored [avg].
     */
    private fun predAverage(parts: List<Pair<PredictionCurve, Double>>, value: Double, d: RtDetails, avg: Double, mixed: Boolean, raise: PredLowStep?): PredLowAverage {
        val share = d.carbsFraction
        return PredLowAverage(
            parts = parts.map { (curve, v) -> curve to source.bg(v) },
            carbsShare = share?.takeIf { mixed }?.let { percent(it) },
            restShare = share?.takeIf { mixed }?.let { percent(1 - it) },
            half = parts.size == 2 && !mixed,
            value = source.bg(value),
            approx = raise == null && source.bg(value) != source.bg(avg),
            raise = raise
        )
    }

    /**
     * How ZT·UAM ↓ (minZTUAMPredBG) is made from UAM ↓ and ZT ↓, in the case `DetermineBasalSMB` took: ZT ↓ below the
     * low limit, between the low limit and the target (blended), above UAM ↓, or UAM ↓ alone. "≈" when the shown result
     * is not the stored [stored]. Null when a value is not stored.
     */
    internal fun ztUamCalc(rt: RT, d: RtDetails, stored: Double): ZtUamCalc? {
        val uam = d.minUAMPredBG ?: return null
        val zt = d.minZTGuardBG ?: return null
        val low = d.threshold ?: return null
        val target = rt.targetBG ?: return null
        var pct: Double? = null
        var blended: Double? = null
        val (case, value) = when {
            zt < low    -> ZtUamCase.BELOW_LOW to (uam + zt) / 2
            zt < target -> {
                val p = (zt - low) / (target - low)
                val b = uam * p + zt * (1 - p)
                pct = p
                blended = b
                ZtUamCase.BLEND to (uam + b) / 2
            }
            zt > uam    -> ZtUamCase.ABOVE_UAM to (uam + zt) / 2
            else        -> ZtUamCase.UAM to uam
        }
        val result = round(value, 0)
        return ZtUamCalc(
            case = case,
            uam = source.bg(uam),
            zt = source.bg(zt),
            low = source.bg(low),
            target = source.bg(target),
            pct = pct?.let { percent(it) }.orEmpty(),
            rest = pct?.let { percent(1 - it) }.orEmpty(),
            blended = blended?.let { source.bg(it) }.orEmpty(),
            result = source.bg(stored),
            approx = source.bg(result) != source.bg(stored)
        )
    }

    private fun percent(v: Double) = source.rh.gs(CoreUiStrings.units_format_percent, (v * 100).roundToInt())

    /**
     * The BG checks on one line: the lowest values of the predictions, the guard (minGuardBG, as
     * `DetermineBasalSMB` blends it), the low limit, min BG and eventual BG. Eventual BG far above the rest is put
     * at the end after a break mark, so it does not squeeze the other values. Null when the run did not store them.
     */
    internal fun guardBar(rt: RT, d: RtDetails): SmbGuardBar? {
        val guard = d.minGuardBG ?: return null
        val low = d.threshold ?: return null
        val usesCob = d.guardUsesCob ?: return null
        val usesUam = d.guardUsesUam ?: return null
        val rh = source.rh
        val points = buildList {
            d.minIOBGuardBG?.takeIf { !usesCob && !usesUam }?.let { add(GuardBarPoint(it, PredictionCurve.IOB)) }
            d.minUAMGuardBG?.takeIf { usesUam }?.let { add(GuardBarPoint(it, PredictionCurve.UAM)) }
            d.minCOBGuardBG?.takeIf { usesCob }?.let { add(GuardBarPoint(it, PredictionCurve.COB)) }
        }
        val minBg = d.thresholdMinBg
        val eventual = rt.eventualBG
        val base = points.map { it.mgdl } + listOfNotNull(guard, low, minBg)
        val span = (base.max() - base.min()).coerceAtLeast(EVENTUAL_OFF_SPAN_MGDL)
        // Far above the other values: drawn at the end of the line
        val eventualOff = eventual != null && eventual > base.max() + span
        val values = base + listOfNotNull(eventual?.takeIf { !eventualOff })
        val lo = values.min()
        val hi = values.max()
        val margin = ((hi - lo) * 0.1).coerceAtLeast(5.0)
        fun at(mgdl: Double) = fraction(mgdl, lo - margin, hi + margin)
        val fractionCob = d.guardCarbsFraction
        // The guard is always one of four mixes: COB and UAM blended, COB alone, UAM alone, or IOB alone
        val shares = when {
            usesCob && usesUam && fractionCob != null -> listOf(
                GuardShare(PredictionCurve.COB, fractionCob.toFloat().coerceIn(0f, 1f), rh.gs(UiStrings.chip_details_carbs_left, percent(fractionCob))),
                GuardShare(PredictionCurve.UAM, (1 - fractionCob).toFloat().coerceIn(0f, 1f), rh.gs(UiStrings.chip_details_uam_share, percent(1 - fractionCob)))
            )
            usesCob && !usesUam                       -> listOf(GuardShare(PredictionCurve.COB, 1f, rh.gs(UiStrings.chip_details_carbs_left, percent(1.0))))
            usesUam && !usesCob                       -> listOf(GuardShare(PredictionCurve.UAM, 1f, rh.gs(UiStrings.chip_details_uam_share, percent(1.0))))
            !usesCob && !usesUam                      -> listOf(GuardShare(PredictionCurve.IOB, 1f, rh.gs(UiStrings.chip_details_iob_share, percent(1.0))))
            else                                      -> emptyList()
        }
        return SmbGuardBar(
            points = points.map { GuardBarMark(at(it.mgdl), source.bg(it.mgdl), it.curve, partOfGuard = true) },
            lowFraction = at(low),
            low = source.bg(low),
            guardFraction = at(guard),
            guard = source.bg(guard),
            allowed = guard >= low,
            shares = shares,
            guardFrom = points.map { it.curve }.sortedBy { it != PredictionCurve.COB },
            minBgFraction = minBg?.let { at(it) },
            minBg = minBg?.let { source.bg(it) }.orEmpty(),
            eventualFraction = eventual?.let { if (eventualOff) 1f else at(it) },
            eventual = eventual?.let { source.bg(it) }.orEmpty(),
            eventualOff = eventualOff,
            eventualFrom = eventualFrom(rt),
            eventualOk = eventual == null || minBg == null || eventual >= minBg,
            bgBelowLow = rt.bg?.let { it < low } == true
        )
    }

    /**
     * The line end that set eventual BG, or null when `naive + dev` set it. `DetermineBasalSMB` starts from
     * `naive_eventualBG + deviation` and raises it to the rounded end of the COB and the UAM line. The stored
     * lines end at that rounded value, so an equal end means that line set it.
     */
    internal fun eventualFrom(rt: RT): PredictionCurve? {
        val eventual = rt.eventualBG ?: return null
        fun ends(line: List<Int>?) = line?.lastOrNull()?.let { abs(it - eventual) < SAME_BG_MGDL } == true
        return when {
            ends(rt.predBGs?.COB) -> PredictionCurve.COB
            ends(rt.predBGs?.UAM) -> PredictionCurve.UAM
            else                  -> null
        }
    }

    /**
     * `eventual = max( naive + dev , COB → , UAM → )`. A line end is only in the sum when it is not above eventual
     * BG: else the run did not raise eventual BG to it. dev is known only when `naive + dev` set eventual BG.
     */
    internal fun eventualSum(rt: RT, d: RtDetails): SmbEventual? {
        val eventual = rt.eventualBG ?: return null
        val naive = d.naiveEventualBG ?: return null
        fun end(line: List<Int>?) = line?.lastOrNull()?.toDouble()?.takeIf { it <= eventual + SAME_BG_MGDL }
        val from = eventualFrom(rt)
        // Stored since round 11; an older run has dev only when naive + dev set eventual BG
        val stored = d.deviation
        val dev = stored ?: if (from == null) eventual - naive else null
        val delta = if (stored != null) d.deviationDelta else d.minDelta
        val bgi = d.bgi.takeIf { stored != null }
            // dev = 6 × ( min delta − BGI ), so BGI = min delta − dev ÷ 6; only when min delta itself was used (dev ≥ 0)
            ?: if (dev != null && delta != null && dev >= 0.0) delta - dev / 6 else null
        val cob = end(rt.predBGs?.COB)
        val uam = end(rt.predBGs?.UAM)
        val naiveDev = dev?.let { naive + it }
        // All bars on one BG scale, a bit below the lowest value so its bar still shows; a value below 0 gets a 0 line
        val bars = naiveDev?.let { nd ->
            val values = listOfNotNull(naive, nd, cob, uam, eventual)
            val (lo, hi) = barScale(values)
            fun at(mgdl: Double) = fraction(mgdl, lo, hi)
            EventualBars(at(naive), at(nd), cob?.let { at(it) }, uam?.let { at(it) }, at(eventual), zero = if (lo < 0.0) at(0.0) else 0f)
        }
        return SmbEventual(
            naive = source.bg(naive),
            dev = dev?.let { source.deviation(it) }.orEmpty(),
            naiveDev = naiveDev?.let { source.bg(it) }.orEmpty(),
            bars = bars,
            cob = cob?.let { source.bg(it) },
            uam = uam?.let { source.bg(it) },
            eventual = source.bg(eventual),
            from = from,
            minDelta = delta?.let { source.deviation(it) }.orEmpty(),
            bgi = bgi?.let { source.deviation(it) }.orEmpty(),
            deltaFrom = if (stored != null) d.deviationDeltaFrom ?: 0 else 0,
            exact = stored != null,
            bgiSum = bgiSum(d),
            deltas = if (stored == null) null else when (d.deviationDeltaFrom) {
                0    -> minDeltaPick(d)
                1    -> deltaPick(listOf(d.shortAvgDelta to DeltaKind.SHORT_AVG, d.longAvgDelta to DeltaKind.LONG_AVG))
                else -> null
            },
            cases = stored?.let { devCases(d, it) }
        )
    }

    /**
     * Each delta `DetermineBasalSMB` tried for dev, as it does: `6 × ( min( Δ last , Δ short avg ) − BGI )`, when below 0
     * `min( Δ short avg , Δ long avg )`, when still below 0 `Δ long avg`. The kept dev is the stored [dev]; the tried
     * ones are worked out again (rounded to whole mg/dL as the algorithm does). Null when a delta or BGI is not stored.
     */
    private fun devCases(d: RtDetails, dev: Double): DevCases? {
        val last = d.delta ?: return null
        val short = d.shortAvgDelta ?: return null
        val long = d.longAvgDelta ?: return null
        val bgi = d.bgi ?: return null
        val from = d.deviationDeltaFrom ?: return null
        val deltas = listOf(min(last, short), min(short, long), long)
        val cases = (0..from.coerceIn(0, 2)).map { i ->
            DevCase(i, source.deviation(deltas[i]), source.deviation(if (i == from) dev else round(6 * (deltas[i] - bgi), 0)), used = i == from)
        }
        // The first one wins a tie, as min() does
        val (usedKinds, loser) = when (from) {
            0    -> listOf(DeltaKind.LAST, DeltaKind.SHORT_AVG) to (if (last <= short) DeltaKind.SHORT_AVG else DeltaKind.LAST)
            1    -> listOf(DeltaKind.SHORT_AVG, DeltaKind.LONG_AVG) to (if (short <= long) DeltaKind.LONG_AVG else DeltaKind.SHORT_AVG)
            else -> listOf(DeltaKind.LONG_AVG) to null
        }
        val values = listOf(last, short, long)
        val lo = minOf(0.0, values.min())
        val hi = maxOf(0.0, values.max())
        val margin = ((hi - lo) * DELTA_MARGIN).coerceAtLeast(1.0)
        val picked = deltas[cases.last().from]
        return DevCases(
            cases = cases,
            terms = listOf(DeltaKind.LAST, DeltaKind.SHORT_AVG, DeltaKind.LONG_AVG).mapIndexed { i, kind -> DeltaTerm(source.deviation(values[i]), kind) },
            scale = deltaScale(picked, picked, lo - margin, hi + margin, terms = values),
            usedKinds = usedKinds,
            loser = loser,
            mins = deltas.take(2).map { deltaScaleAt(it, lo - margin, hi + margin) },
            minValues = deltas.take(2).map { source.deviation(it) },
            // The first one wins a tie, as min() does
            minLosers = listOf(if (last <= short) DeltaKind.SHORT_AVG else DeltaKind.LAST, if (short <= long) DeltaKind.LONG_AVG else DeltaKind.SHORT_AVG)
        )
    }

    /**
     * The scale of BG bars: a bit below the lowest value so its bar still shows. With a value below 0 the scale holds
     * 0 too, and the bars start at that 0 line (as the delta bars).
     */
    private fun barScale(values: List<Double>): Pair<Double, Double> {
        val margin = ((values.max() - values.min()) * 0.1).coerceAtLeast(5.0)
        val lo = if (values.min() < 0.0) values.min() - margin else values.min() - 2 * margin
        return lo to maxOf(values.max(), 0.0) + margin
    }

    /** `− activity × sens × 5 = BGI`, as `DetermineBasalSMB` makes BGI (then rounded to 2 decimals in mg/dL). Null when not stored. */
    private fun bgiSum(d: RtDetails): BgiSum? {
        val activity = d.activity ?: return null
        val sens = d.sens ?: return null
        val bgi = d.bgi ?: return null
        val df = source.decimalFormatter
        // The sum of the shown numbers, in the BG unit, against the stored BGI
        val shown = -round(activity, 3) * source.bgRounded(sens) * 5
        val shownText = if (source.isMmol) df.to2Decimal(shown) else df.to1Decimal(shown)
        val bgiText = source.deviation(bgi)
        return BgiSum(df.to3Decimal(activity), source.bg(sens), bgiText, approx = shownText != bgiText)
    }

    /** `min( Δ last , Δ short avg ) = Δ min`, as `DetermineBasalSMB` makes min delta. Null when not stored. */
    private fun minDeltaPick(d: RtDetails): DeltaPick? = deltaPick(listOf(d.delta to DeltaKind.LAST, d.shortAvgDelta to DeltaKind.SHORT_AVG))

    /** `max( Δ last , Δ short avg , Δ long avg ) = Δ max`, as `DetermineBasalSMB` makes max delta. Null when not stored. */
    internal fun maxDeltaPick(d: RtDetails): DeltaPick? =
        deltaPick(listOf(d.delta to DeltaKind.LAST, d.shortAvgDelta to DeltaKind.SHORT_AVG, d.longAvgDelta to DeltaKind.LONG_AVG), max = true)

    /** The lowest (or with [max] the highest) of [terms]; the first one wins a tie. Null when a value is not stored. */
    private fun deltaPick(terms: List<Pair<Double?, DeltaKind>>, max: Boolean = false): DeltaPick? {
        val values = terms.map { it.first ?: return null }
        val pick = if (max) values.max() else values.min()
        // Always a small part below and above 0, so it shows on which side of 0 a delta is
        val lo = minOf(0.0, values.min())
        val hi = maxOf(0.0, values.max())
        val margin = ((hi - lo) * DELTA_MARGIN).coerceAtLeast(1.0)
        return DeltaPick(
            terms = terms.mapIndexed { i, (_, kind) -> DeltaTerm(source.deviation(values[i]), kind) },
            used = values.indexOf(pick),
            result = source.deviation(pick),
            max = max,
            scale = deltaScale(pick, pick, lo - margin, hi + margin, terms = values)
        )
    }

    /**
     * How the delta factor is made: `BGI + ( target − ( naive + dev ) ) ÷ 24 = expected Δ`, `min( Δ last , Δ short avg )
     * = Δ min`, `Δ min ÷ expected Δ = factor`. The first two rows only when their values are stored. Null without
     * min delta or expected delta.
     */
    private fun deltaFactorSum(rt: RT, d: RtDetails, factor: Double): DeltaFactorSum? {
        val minDelta = d.minDelta ?: return null
        val expected = d.expectedDelta?.takeIf { it != 0.0 } ?: return null
        val bgi = d.bgi
        val target = rt.targetBG
        // calculate_expected_delta gets eventual BG before the COB and UAM lines: naive + dev
        val eventual = d.naiveEventualBG?.let { naive -> d.deviation?.let { naive + it } }
        val decimals = if (source.isMmol) 2 else 1
        val df = source.decimalFormatter
        // ( target − ( naive + dev ) ) ÷ 24, from the shown numbers, as the first row shows it
        val toTargetRaw = if (target != null && eventual != null) (source.bgRounded(target) - source.bgRounded(eventual)) / EXPECTED_STEPS else null
        val toTarget = toTargetRaw?.let { round(it, decimals) }
        val expectedShown = if (bgi != null && toTarget != null) round(source.deviationRounded(bgi) + toTarget, decimals) else null
        val factorShown = source.deviationRounded(minDelta) / source.deviationRounded(expected)
        return DeltaFactorSum(
            bgi = bgi?.let { source.deviation(it) },
            target = target?.let { source.bg(it) },
            eventual = eventual?.let { source.bg(it) },
            toTarget = toTarget?.let { if (source.isMmol) df.to2Decimal(it) else df.to1Decimal(it) },
            toTargetApprox = toTarget != null && toTarget != toTargetRaw,
            expected = source.deviation(expected),
            expectedApprox = expectedShown != null && expectedShown != source.deviationRounded(expected),
            deltas = minDeltaPick(d),
            minDelta = source.deviation(minDelta),
            factor = df.to2Decimal(factor),
            approx = df.to2Decimal(factorShown) != df.to2Decimal(factor)
        )
    }

    /** The bars of the delta factor: the min delta popup. Null when the deltas are not stored. */
    private fun deltaFactorBars(rt: RT, d: RtDetails): DeltaPopup? {
        return minDeltaPopup(rt, d, d.minDelta ?: return null, d.expectedDelta ?: return null)
    }

    /** What minGuardBG is made of, as `DetermineBasalSMB` blends it. Null when the run did not store it. */
    internal fun mix(rt: RT, d: RtDetails): SmbGuardMix? {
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
            ztNote = d.minZTGuardBG != null,
            eventual = eventualSum(rt, d)
        )
    }

    /**
     * The delta row of a dialog: in the SMB dialog max delta against 20 % of BG (`maxDelta > 0.20 × bg` switches SMB
     * off), in the temp basal dialog ([tempBasal]) min delta against the expected delta (below it the run keeps the
     * basal when SMB is off), with the SMB state above it. Null when not stored.
     */
    internal fun deltaCheck(rt: RT, d: RtDetails, tempBasal: Boolean): DeltaCheck? {
        val bg = rt.bg
        val max = d.maxDelta?.takeIf { bg != null && !tempBasal }?.let { delta ->
            val limit = MAX_DELTA_SHARE * bg!!
            deltaRow(delta, limit, bad = delta > limit).copy(popup = maxDeltaPopup(d, delta, limit, bg))
        }
        val minDelta = d.minDelta
        val expected = d.expectedDelta
        val min = if (tempBasal && minDelta != null && expected != null)
            deltaRow(minDelta, expected, bad = minDelta < expected).copy(popup = minDeltaPopup(rt, d, minDelta, expected)) else null
        if (max == null && min == null) return null
        return DeltaCheck(
            maxDelta = max,
            minDelta = min,
            // Temp basal: min delta kept the basal (above target) or said BG rises (below target)
            passed = if (tempBasal) d.basalDeltaBelowExpected != true && d.basalRising != true else max?.bad != true,
            smbLine = if (tempBasal) smbLine(d) else ""
        )
    }

    /** SMB on or off in this run, with the first reason in the order `DetermineBasalSMB` checks them. */
    private fun smbLine(d: RtDetails): String = source.rh.gs(
        when {
            smbOn(d)                       -> UiStrings.chip_details_smb_line_on
            d.microBolusAllowed == false   -> UiStrings.chip_details_smb_line_not_allowed
            d.smbEnabled != true           -> UiStrings.chip_details_smb_line_no_rule
            d.smbBlockedByGuard == true    -> UiStrings.chip_details_smb_line_guard
            else                           -> UiStrings.chip_details_smb_line_max_delta
        }
    )

    /** [u] as a position on the scale [lo]..[hi] of [deltaScale], in mg/dL. */
    private fun deltaScaleAt(u: Double, lo: Double, hi: Double): Float = deltaScale(u, u, lo, hi).result

    /** [result], [limit] and [bg] as positions on the scale [lo]..[hi], all in mg/dL. */
    private fun deltaScale(result: Double, limit: Double, lo: Double, hi: Double, bg: Double? = null, terms: List<Double> = emptyList()): DeltaScale {
        val span = (hi - lo).takeIf { it > 0.0 } ?: 1.0
        fun at(u: Double) = ((u - lo) / span).toFloat()
        return DeltaScale(at(0.0), terms.map { at(it).coerceIn(0f, 1f) }, at(result).coerceIn(0f, 1f), at(limit).coerceIn(0f, 1f), bg?.let { at(it) })
    }

    /**
     * `max( Δ last , Δ short avg , Δ long avg )` as bars on their own scale with a small part below and above 0,
     * then BG with its 20 % part as the limit of Δ max: zoomed to the delta and the limit, and on the full BG scale.
     * Null when the three deltas are not stored.
     */
    private fun maxDeltaPopup(d: RtDetails, maxDelta: Double, limit: Double, bg: Double): DeltaPopup? {
        val pick = maxDeltaPick(d) ?: return null
        val values = listOfNotNull(d.delta, d.shortAvgDelta, d.longAvgDelta)
        val lowest = minOf(0.0, values.min())
        // A small part below 0 on both scales, also when no delta is below 0
        fun lo(hi: Double) = lowest - ((hi - lowest) * DELTA_MARGIN).coerceAtLeast(1.0)
        val zoomHi = maxOf(limit, maxDelta, 0.0) * DELTA_HEADROOM
        val fullHi = maxOf(bg, maxDelta) * FULL_HEADROOM
        // 20 % × BG from the shown BG, against the shown limit
        val shownLimit = round(source.bgRounded(bg) * MAX_DELTA_SHARE, if (source.isMmol) 2 else 1)
        return DeltaPopup(
            pick = pick,
            limit = source.deviation(limit),
            bad = maxDelta > limit,
            bg = source.bg(bg),
            share = percent(MAX_DELTA_SHARE),
            shareApprox = shownLimit != source.deviationRounded(limit),
            zoom = deltaScale(maxDelta, limit, lo(zoomHi), zoomHi, bg),
            full = deltaScale(maxDelta, limit, lo(fullHi), fullHi, bg)
        )
    }

    /**
     * `min( Δ last , Δ short avg )` as bars on their own scale, how naive + dev and Δ expected are made, then Δ min
     * against Δ expected. Null when the deltas are not stored.
     */
    private fun minDeltaPopup(rt: RT, d: RtDetails, minDelta: Double, expected: Double): DeltaPopup? {
        val pick = minDeltaPick(d) ?: return null
        val lo = minOf(0.0, minDelta, expected)
        val hi = maxOf(0.0, minDelta, expected)
        val margin = ((hi - lo) * DELTA_MARGIN).coerceAtLeast(1.0)
        return DeltaPopup(
            pick = pick,
            limit = source.deviation(expected),
            bad = minDelta < expected,
            // Only how Δ expected is made is shown here; the factor is not used
            expected = deltaFactorSum(rt, d, 1.0)?.takeIf { it.bgi != null && it.toTarget != null },
            // dev and naive + dev, as Δ expected uses them; only with the stored dev
            eventual = eventualSum(rt, d)?.takeIf { it.exact },
            zoom = deltaScale(minDelta, expected, lo - margin, hi + margin)
        )
    }

    /**
     * The route of this run, as `DetermineBasalSMB` checks them: the zero temp guard (BG or the guard below the low
     * limit), eventual BG below min BG, else above it (with or without the SMB part). Null without a BG run.
     */
    internal fun route(rt: RT, d: RtDetails): TbrRouteState? {
        val eventual = rt.eventualBG
        val minBg = d.thresholdMinBg
        val route = when {
            d.lowGuardZeroTemp == true                                                     -> TbrRoute.ZERO_TEMP
            eventual != null && minBg != null && eventual < minBg                          -> TbrRoute.BELOW_TARGET
            d.lowTempInsulinReq != null || d.basalRising == true || d.naiveBelow40 == true -> TbrRoute.BELOW_TARGET
            eventual != null                                                               -> TbrRoute.ABOVE_TARGET
            else                                                                           -> return null
        }
        return TbrRouteState(route, withSmb = smbOn(d))
    }

    /**
     * Whether this run used min delta, and why: below target it says BG rises (keep the basal) and scales the needed
     * insulin; above target only with SMB off, where below Δ expected it keeps the basal. The zero temp guard ends the
     * run before it.
     */
    internal fun minDeltaUse(route: TbrRouteState?, d: RtDetails): Pair<Boolean, String> {
        val rh = source.rh
        return when (route?.route) {
            null                 -> true to ""
            // The decision line above already says that the zero temp ended the run
            TbrRoute.ZERO_TEMP    -> false to ""
            TbrRoute.BELOW_TARGET -> true to rh.gs(UiStrings.chip_details_min_delta_below_target)
            // SMB on: the line above the row says so
            TbrRoute.ABOVE_TARGET -> if (!smbOn(d)) true to rh.gs(UiStrings.chip_details_min_delta_smb_off) else false to ""
        }
    }

    /**
     * A zero temp as two bars of 0..120 min: asked = [insulin] U to make up at [basal] (exact minutes), pump = the
     * [minutes] the run set (steps of 30, from 30 to 120 min). Null when the basal is not known.
     */
    internal fun zeroBars(insulin: Double, basal: Double?, minutes: Int): TbrRateBars? {
        val b = basal?.takeIf { it > 0.0 } ?: return null
        val rh = source.rh
        val asked = (insulin.coerceAtLeast(0.0) * 60 / b).roundToInt()
        fun mins(m: Int) = rh.gs(CoreUiStrings.format_mins, m)
        fun held(u: Double, m: Int) = rh.gs(UiStrings.chip_details_hold_value, source.insulinUnits(-u), mins(m))
        return TbrRateBars(
            askedFraction = asked.coerceAtMost(ZERO_BAR_MINUTES) / ZERO_BAR_MINUTES.toFloat(),
            askedMinutes = asked,
            asked = held(insulin.coerceAtLeast(0.0), asked),
            askedOff = if (asked > ZERO_BAR_MINUTES) rh.gs(UiStrings.chip_details_more_arrow, mins(asked)) else null,
            pumpFraction = minutes.coerceAtMost(ZERO_BAR_MINUTES) / ZERO_BAR_MINUTES.toFloat(),
            pumpRateFraction = 0f,
            pump = held(b * minutes / 60, minutes),
            askedInfo = rh.gs(UiStrings.chip_details_zero_asked_info, source.insulinUnits(insulin.coerceAtLeast(0.0)), mins(asked), source.rateUnits(b)),
            pumpInfo = rh.gs(UiStrings.chip_details_zero_pump_info, mins(minutes)),
            hold = true,
            axisMinutes = ZERO_BAR_MINUTES,
            rateAxis = rateAxis(b, null)
        )
    }

    /** The U/h axis of the rate charts: 0, the basal (100 %) and max basal when it is above the basal. */
    private fun rateAxis(basal: Double, maxSafe: Double?): List<Pair<Float, String>> {
        val df = source.decimalFormatter
        return listOfNotNull(
            0f to df.to2Decimal(0.0),
            1f to df.to2Decimal(basal),
            maxSafe?.takeIf { it > basal }?.let { (it / basal).toFloat() to df.to2Decimal(it) }
        )
    }

    /** One delta on its own scale: 0 at 12 % and the limit at 80 % when the limit is above 0, else around both. */
    private fun deltaRow(value: Double, limit: Double, bad: Boolean): DeltaRow {
        val (zero, raw: (Double) -> Double) = if (limit > 0.0) {
            DELTA_ZERO to { u: Double -> DELTA_ZERO + (DELTA_LIMIT_AT - DELTA_ZERO) * u / limit }
        } else {
            val lo = minOf(0.0, value, limit)
            val hi = maxOf(0.0, value, limit)
            val margin = ((hi - lo) * 0.1).coerceAtLeast(1.0)
            val at = { u: Double -> (u - (lo - margin)) / (hi - lo + 2 * margin) }
            at(0.0) to at
        }
        return DeltaRow(
            value = source.deviation(value),
            limit = source.deviation(limit),
            zero = zero.toFloat(),
            valueFraction = raw(value).coerceIn(0.0, 1.0).toFloat(),
            limitFraction = raw(limit).coerceIn(0.0, 1.0).toFloat(),
            broken = raw(value) > 1.0,
            bad = bad
        )
    }

    private data class GuardBarPoint(val mgdl: Double, val curve: PredictionCurve)

    /** `min BG − 0.5 × ( min BG − 40 )`, then the LGS setting when it is higher. Null when the run did not store it. */
    internal fun lowSource(d: RtDetails): SmbLowSource? {
        val low = d.threshold ?: return null
        val minBg = d.thresholdMinBg ?: return null
        val fromMinBg = minBg - 0.5 * (minBg - THRESHOLD_FLOOR_MGDL)
        val lgs = d.lgsThreshold
        // One BG scale for the bars of max( x , LGS ), from 0 so their lengths compare
        val top = listOfNotNull(fromMinBg, lgs, low).max() * BAR_HEADROOM
        return SmbLowSource(
            minBg = source.bg(minBg),
            floor = source.bg(THRESHOLD_FLOOR_MGDL),
            fromMinBg = source.bg(fromMinBg),
            lgs = lgs?.let { source.bg(it) },
            result = source.bg(low),
            fromMinBgFraction = fraction(fromMinBg, 0.0, top),
            lgsFraction = lgs?.let { fraction(it, 0.0, top) } ?: 0f,
            resultFraction = fraction(low, 0.0, top)
        )
    }

    /**
     * The zero temp of low glucose suspend: BG or minGuardBG below the low limit. `( target − guard ) ÷ ISF`
     * is the insulin to make up, and the zero temp lasts that long at the current basal (30 to 120 min).
     */
    internal fun lowGuard(rt: RT): TbrLowGuard? {
        val d = rt.details ?: return null
        val guard = d.minGuardBG ?: return null
        val low = d.threshold ?: return null
        val target = rt.targetBG ?: return null
        val sens = d.sens ?: return null
        val worst = d.worstCaseInsulinReq ?: return null
        val bg = rt.bg
        val df = source.decimalFormatter
        // BG itself below the low limit: then that is the reason, also when the guard is above it
        val bgBelow = bg != null && bg < low && guard >= low
        val (value, lowText) = source.bgPair(if (bgBelow) bg else guard, low)
        return TbrLowGuard(
            value = value,
            isBg = bgBelow,
            low = lowText,
            target = source.bg(target),
            guard = source.bg(guard),
            isf = source.bg(sens),
            worstCase = df.to2Decimal(worst)
        )
    }

    /** A rate and its minutes, e.g. "0.00 U/h · 30 min". */
    private fun rateTime(rate: Double, minutes: Int) = source.rh.gs(UiStrings.chip_details_rate_time, source.rateUnits(rate), source.rh.gs(CoreUiStrings.format_mins, minutes))

    /** `naive < 40 mg/dL`: the zero temp of the low path when BG rises. Null when not stored. */
    private fun naiveCheck(d: RtDetails): TbrCheck? =
        d.naiveEventualBG?.let { TbrCheck(TbrCheckKind.NAIVE_40, source.bg(it), right = source.bg(NAIVE_FLOOR_MGDL), holds = it < NAIVE_FLOOR_MGDL) }

    /** `Δ min > Δ expected` ([TbrCheckKind.RISING]) or `Δ min < Δ expected` ([TbrCheckKind.DELTA_BELOW]), with how Δ min is made. */
    private fun deltaKindCheck(d: RtDetails, kind: TbrCheckKind): TbrCheck? {
        val minDelta = d.minDelta ?: return null
        val expected = d.expectedDelta ?: return null
        val holds = if (kind == TbrCheckKind.RISING) minDelta > expected else minDelta < expected
        return TbrCheck(kind, source.deviation(minDelta), right = source.deviation(expected), pick = minDeltaPick(d), holds = holds)
    }

    /**
     * `min( eventual , Pred ↓ ) < max BG`: in range, the basal. `DetermineBasalSMB` only checks it with SMB off, so it
     * is null when SMB is on. Null when a value is not stored.
     */
    internal fun inRangeCheck(rt: RT, d: RtDetails): TbrCheck? {
        val eventual = rt.eventualBG ?: return null
        val minPred = d.minPredBG ?: return null
        val maxBg = d.maxBg ?: return null
        if (smbOn(d)) return null
        val rh = source.rh
        return TbrCheck(
            kind = TbrCheckKind.IN_RANGE,
            left = source.bg(eventual),
            left2 = source.bg(minPred),
            right = source.bg(maxBg),
            leftUsed = if (eventual == minPred) null else eventual < minPred,
            holds = min(eventual, minPred) < maxBg,
            rightInfo = rh.gs(UiStrings.chip_details_max_bg_info, source.bg(maxBg))
        )
    }

    /** IOB against max IOB as a bar, on 0 (or IOB below 0) .. the higher of the two, with some room. Null when not stored. */
    internal fun iobBar(rt: RT, d: RtDetails): TbrIobBar? {
        val iob = rt.IOB ?: return null
        val maxIob = d.maxIob?.takeIf { it > 0.0 } ?: return null
        val lo = min(0.0, iob)
        val hi = max(iob, maxIob) * BAR_HEADROOM
        return TbrIobBar(
            iob = source.insulinUnits(iob),
            max = source.rh.gs(UiStrings.chip_details_max, source.insulinUnits(maxIob)),
            zero = fraction(0.0, lo, hi),
            iobFraction = fraction(iob, lo, hi),
            maxFraction = fraction(maxIob, lo, hi),
            above = iob > maxIob,
            maxInfo = source.rh.gs(UiStrings.chip_details_max_iob_info, source.insulinUnits(maxIob))
        )
    }

    /** `IOB > max IOB`: no more insulin, the basal. Null when a value is not stored. */
    internal fun iobCheck(rt: RT, d: RtDetails): TbrCheck? {
        val iob = rt.IOB ?: return null
        val maxIob = d.maxIob ?: return null
        val df = source.decimalFormatter
        return TbrCheck(TbrCheckKind.IOB_MAX, df.to2Decimal(iob), right = df.to2Decimal(maxIob), holds = iob > maxIob)
    }

    /** Why the run kept the running temp: what it asked for, what ran at the run and the rule. Null when it set a temp. */
    internal fun keep(d: RtDetails, runTime: Long): TbrKeep? {
        val rule = d.keepRule ?: return null
        val rh = source.rh
        val askedMinutes = d.keepAskedMinutes
        val asked = d.keepAskedRate?.let { rateTime(it, askedMinutes ?: 0) }.orEmpty()
        val tempMinutes = d.keepTempMinutes ?: 0
        val tempRate = d.keepTempRate
        val running = if (tempRate != null && tempMinutes > 0) rh.gs(UiStrings.chip_details_rate_time_left, source.rateUnits(tempRate), rh.gs(CoreUiStrings.format_mins, tempMinutes))
        else rh.gs(UiStrings.chip_details_keep_no_temp_short)
        val text = when (rule) {
            KeepRule.CLOSE_TO_ASKED  -> rh.gs(UiStrings.chip_details_keep_rule_close, rh.gs(CoreUiStrings.format_mins, ((askedMinutes ?: 0) - KEEP_MINUTES_MARGIN).coerceAtLeast(0)))
            KeepRule.NEUTRAL_NO_TEMP -> rh.gs(UiStrings.chip_details_keep_rule_neutral)
            KeepRule.SAME_AS_BASAL   -> rh.gs(UiStrings.chip_details_keep_rule_basal)
            KeepRule.LOW_CLOSE       -> rh.gs(UiStrings.chip_details_keep_rule_low)
            KeepRule.HIGH_ENOUGH     -> rh.gs(UiStrings.chip_details_keep_rule_high)
            KeepRule.ABORTED         -> rh.gs(UiStrings.chip_details_keep_rule_aborted)
        }
        return TbrKeep(asked = asked, running = running, runAt = dateUtil.timeString(runTime), rule = text)
    }

    /**
     * The rate without SMB as asked (basal + 2 × needed, not below 0) and as the pump gets it (up to max basal), as a
     * 30 min temp on the rate charts. Null when the basal is not known.
     */
    internal fun noSmbBars(basal: Double, requested: Double, maxSafe: Double?): TbrRateBars? {
        if (basal <= 0.0) return null
        val rh = source.rh
        val asked = requested.coerceAtLeast(0.0)
        val given = maxSafe?.let { min(asked, it) } ?: asked
        val minutes = rh.gs(CoreUiStrings.format_mins, HIGH_TEMP_MINUTES)
        fun text(rate: Double) = rh.gs(UiStrings.chip_details_hold_value, rh.gs(CoreUiStrings.pump_base_basal_rate, rate), minutes)
        val capped = maxSafe != null && asked > maxSafe
        val until = HIGH_TEMP_MINUTES / HOLD_BAR_MINUTES.toFloat()
        return TbrRateBars(
            askedFraction = until,
            askedMinutes = HIGH_TEMP_MINUTES,
            asked = text(asked),
            askedRateFraction = (asked / basal).toFloat(),
            pumpFraction = until,
            pumpRateFraction = (given / basal).toFloat(),
            pump = text(given),
            maxRateFraction = maxSafe?.let { (it / basal).toFloat() },
            showTick = false,
            rateAxis = rateAxis(basal, maxSafe),
            askedInfo = rh.gs(UiStrings.chip_details_asked_rate_info, rh.gs(CoreUiStrings.pump_base_basal_rate, asked), minutes),
            pumpInfo = rh.gs(
                if (capped) UiStrings.chip_details_pump_rate_capped_info else UiStrings.chip_details_pump_rate_info,
                rh.gs(CoreUiStrings.pump_base_basal_rate, given),
                minutes
            )
        )
    }

    /**
     * The SMB hold back as two bars of 0..60 min: what was asked (`smbHoldBackInsulin`, `smbHoldBackMinutes`) and
     * what the pump got (the low temp of this run, only when the SMB path set it). Null when a value is not stored.
     */
    internal fun holdBars(d: RtDetails, profileBasal: Double?, lowTempSet: Boolean, rate: Double?, duration: Int?): TbrRateBars? {
        val askedInsulin = d.smbHoldBackInsulin?.coerceAtLeast(0.0) ?: return null
        val askedMinutes = d.smbHoldBackMinutes?.coerceAtLeast(0) ?: return null
        // The low temp rate is made from the basal in the algorithm, the minutes from the profile basal
        val basal = (d.algorithmBasal ?: profileBasal)?.takeIf { it > 0.0 } ?: return null
        val rh = source.rh
        val pumpMinutes = if (lowTempSet) duration ?: 0 else 0
        val pumpRate = if (pumpMinutes > 0) rate ?: basal else basal
        val pumpInsulin = (basal - pumpRate).coerceAtLeast(0.0) * pumpMinutes / 60
        fun minutes(m: Int) = rh.gs(CoreUiStrings.format_mins, m)
        // Held back is shown below 0: insulin that does not go in
        fun held(u: Double) = rh.gs(UiStrings.chip_details_hold_value, source.insulinUnits(-u), minutes(max(askedMinutes, 0)))
        val difference = askedInsulin - pumpInsulin
        val pumpInfo = when {
            pumpMinutes <= 0 -> rh.gs(UiStrings.chip_details_pump_hold_none)
            // 30 min or more is a zero temp of 30 or 60 min: the pump holds back more or less than asked
            askedMinutes >= HIGH_TEMP_MINUTES && pumpMinutes != askedMinutes -> rh.gs(
                if (difference >= 0) UiStrings.chip_details_pump_hold_steps_less else UiStrings.chip_details_pump_hold_steps_more,
                source.insulinUnits(pumpInsulin), rh.gs(CoreUiStrings.pump_base_basal_rate, pumpRate), minutes(pumpMinutes),
                minutes(askedMinutes), source.insulinUnits(abs(difference))
            )
            else -> rh.gs(UiStrings.chip_details_pump_hold_info, source.insulinUnits(pumpInsulin), rh.gs(CoreUiStrings.pump_base_basal_rate, pumpRate), minutes(pumpMinutes))
        }
        return TbrRateBars(
            askedFraction = askedMinutes.coerceAtMost(HOLD_BAR_MINUTES) / HOLD_BAR_MINUTES.toFloat(),
            askedMinutes = askedMinutes,
            asked = if (askedMinutes > 0) held(askedInsulin) else source.insulinUnits(0.0),
            askedOff = if (askedMinutes > HOLD_BAR_MINUTES) rh.gs(UiStrings.chip_details_more_arrow, rh.gs(CoreUiStrings.format_mins, askedMinutes)) else null,
            // Asked but not set: the SMB is under one pump step, so no hold back
            askedDropped = askedMinutes > 0 && !lowTempSet,
            pumpFraction = pumpMinutes.coerceAtMost(HOLD_BAR_MINUTES) / HOLD_BAR_MINUTES.toFloat(),
            pumpRateFraction = (pumpRate / basal).coerceIn(0.0, 1.0).toFloat(),
            pump = if (pumpMinutes > 0) rh.gs(UiStrings.chip_details_hold_value, source.insulinUnits(-pumpInsulin), minutes(pumpMinutes)) else source.insulinUnits(0.0),
            askedInfo = if (askedMinutes > 0)
                rh.gs(UiStrings.chip_details_asked_hold_info, source.insulinUnits(askedInsulin), minutes(askedMinutes), source.rateUnits(profileBasal ?: basal))
            else rh.gs(UiStrings.chip_details_asked_hold_none),
            pumpInfo = pumpInfo,
            hold = true,
            rateAxis = rateAxis(basal, null)
        )
    }

    /** `min(max basal allowed, 3 × max daily basal, 4 × current basal)`, as `DetermineBasalSMB.getMaxSafeBasal`. max_basal is `getMaxBasalAllowed`. */
    internal fun maxBasalSource(p: OapsProfile, maxSafe: Double?): MaxBasalSource? {
        maxSafe ?: return null
        val df = source.decimalFormatter
        val fromDaily = p.max_daily_safety_multiplier * p.max_daily_basal
        val fromCurrent = p.current_basal_safety_multiplier * p.current_basal
        val candidates = listOf(p.max_basal, fromDaily, fromCurrent)
        return MaxBasalSource(
            allowed = df.to2Decimal(p.max_basal),
            dailyFactor = df.to0Decimal(p.max_daily_safety_multiplier),
            maxDaily = df.to2Decimal(p.max_daily_basal),
            fromDaily = df.to2Decimal(fromDaily),
            currentFactor = df.to0Decimal(p.current_basal_safety_multiplier),
            current = df.to2Decimal(p.current_basal),
            fromCurrent = df.to2Decimal(fromCurrent),
            result = df.to2Decimal(maxSafe),
            used = candidates.indexOf(candidates.min())
        )
    }

    /**
     * The predictions of [rt], starting at the time of the loop run. Each line gets its eventual value (dot,
     * "→"), its lowest value of the whole line (ring, "↓", the guard is made of these) and, for IOB, COB and
     * UAM, its lowest value after the start time (triangle, Pred ↓ is made of these). Two lines with the same
     * marker at the same point share one marker in both colours.
     *
     * The normal view has a floor at [PRED_FLOOR_MGDL]: marks below it sit in a striped strip under it. With
     * [full] there is no floor and the lines are the ones before the clamp to 39..401 (display-only copies of
     * the algorithm, where it stored them). The normal view carries the full one when it differs.
     */
    internal fun prediction(rt: RT, runTime: Long, full: Boolean = false): PredictionChart? {
        val pred = rt.predBGs ?: return null
        val d = rt.details
        fun pick(stored: List<Int>?, raw: List<Double>?): List<Int> = if (full && raw != null) raw.map { it.roundToInt() } else stored.orEmpty()
        val curves = mapOf(
            PredictionCurve.IOB to pick(pred.IOB, d?.predIobRaw),
            PredictionCurve.ZT to pick(pred.ZT, d?.predZtRaw),
            PredictionCurve.COB to pick(pred.COB, d?.predCobRaw),
            PredictionCurve.UAM to pick(pred.UAM, d?.predUamRaw)
        )
        val length = curves.values.maxOf { it.size }
        if (length < 2) return null
        val target = rt.targetBG ?: return null
        val rh = source.rh
        val df = source.decimalFormatter
        val pu = source.profileUtil
        val lowMark = pu.convertToMgdlDetect(preferences.get(UnitDoubleKey.OverviewLowMark))
        val highMark = pu.convertToMgdlDetect(preferences.get(UnitDoubleKey.OverviewHighMark))
        // The low limit is a line in the chart. The guard (minGuardBG) is not: it is often far below the
        // curves and would squash the scale; it is shown in the guard row and the guard bar instead.
        val low = d?.threshold
        fun x(i: Int) = i / (length - 1f)
        val predFrom = d?.predLowFromMinutes
        val uamFrom = d?.uamLowFromMinutes
        // The values the algorithm used, where it stored them: the drawn lines are cut at 4 h
        fun guardValue(c: PredictionCurve) = when (c) {
            PredictionCurve.IOB -> d?.minIOBGuardBG
            PredictionCurve.ZT  -> d?.minZTGuardBG
            PredictionCurve.COB -> d?.minCOBGuardBG
            PredictionCurve.UAM -> d?.minUAMGuardBG
        }
        fun predValue(c: PredictionCurve) = when (c) {
            PredictionCurve.IOB -> d?.minIOBPredBG
            PredictionCurve.COB -> d?.minCOBPredBG
            PredictionCurve.UAM -> d?.minUAMPredBG
            PredictionCurve.ZT  -> null
        }
        fun fromIndex(c: PredictionCurve): Int? = when (c) {
            PredictionCurve.IOB, PredictionCurve.COB -> predFrom?.let { it / MINUTES_PER_POINT }
            PredictionCurve.UAM                      -> uamFrom?.let { it / MINUTES_PER_POINT }
            PredictionCurve.ZT                       -> null
        }
        /**
         * A marked point: [index] on the drawn line, null when no line has the value (drawn at the end). [at] is its
         * real point (also past the drawn line), for its time; [pastEnd] when it is later than the drawn line.
         */
        data class Raw(val index: Int?, val mgdl: Double, val kind: MarkerKind, val curve: PredictionCurve, val at: Int? = index, val pastEnd: Boolean = false)
        val rawLines = mapOf(
            PredictionCurve.IOB to d?.predIobRaw,
            PredictionCurve.ZT to d?.predZtRaw,
            PredictionCurve.COB to d?.predCobRaw,
            PredictionCurve.UAM to d?.predUamRaw
        )
        /**
         * The point of the stored [value] on the line from [from] on. The algorithm may take it from a point that
         * is not drawn (the step at 4 h, a value cut at 39 or 401, a cut flat end): then no point, never a point
         * with another value. Without a stored value, the lowest point there.
         */
        fun marker(line: List<Int>, from: Int, value: Double?, kind: MarkerKind, curve: PredictionCurve): Raw? {
            if (value == null) {
                if (from > line.lastIndex) return null
                val i = (from..line.lastIndex).minBy { line[it] }
                return Raw(i, line[i].toDouble(), kind, curve)
            }
            val i = (from..line.lastIndex).firstOrNull { line[it].toDouble() == round(value, 0) }
            if (i != null) return Raw(i, value, kind, curve)
            // Not on the drawn line (cut at 39, or past its end): the uncut copy has it at its real time
            val uncut = rawLines[curve] ?: return Raw(null, value, kind, curve)
            val r = (from..uncut.lastIndex).firstOrNull { uncut[it].roundToInt().toDouble() == round(value, 0) } ?: return Raw(null, value, kind, curve)
            return Raw(min(r, length - 1), value, kind, curve, at = r, pastEnd = r > length - 1)
        }
        val raw = buildList {
            curves.forEach { (curve, line) ->
                if (line.isEmpty()) return@forEach
                add(Raw(line.lastIndex, line.last().toDouble(), MarkerKind.EVENTUAL, curve))
                marker(line, 0, guardValue(curve), MarkerKind.LOWEST, curve)?.let { add(it) }
                fromIndex(curve)?.let { from -> marker(line, from, predValue(curve), MarkerKind.LOWEST_AFTER_START, curve)?.let { add(it) } }
            }
        }
        // The scale fits the curves, the lines and the marks that are not on a line; the in-range shade is cut where it is outside.
        // The normal view does not go below the floor: lower marks go into a strip under it.
        val values = curves.values.flatten().map { it.toDouble() } + target + listOfNotNull(low, d?.naiveEventualBG) + raw.filter { it.index == null }.map { it.mgdl }
        val bottom = if (full) values.min() else max(values.min(), PRED_FLOOR_MGDL)
        val (range, ticks) = niceRange(source.bgValue(bottom), source.bgValue(values.max()), 4)
        val below = !full && values.any { source.bgValue(it) < range.start }
        // The strip takes the lowest part of the plot
        val plotLow = if (below) range.start - (range.endInclusive - range.start) * STRIP_SHARE else range.start
        val floorY = if (below) fraction(range.start, plotLow, range.endInclusive) else null
        fun isBelow(mgdl: Double) = floorY != null && source.bgValue(mgdl) < range.start
        fun y(mgdl: Double) = if (isBelow(mgdl)) floorY!! / 2 else fraction(source.bgValue(mgdl), plotLow, range.endInclusive)
        // One marker for two lines with the same marker at the same point
        val markers = raw.groupBy { Triple(it.index, source.bg(it.mgdl), it.kind) }.values.map { same ->
            val first = same.first()
            val names = same.take(2).map { rh.gs(curveName(it.curve)) }
            val name = if (names.size > 1) rh.gs(UiStrings.chip_details_two_names, names[0], names[1]) else names[0]
            PredictionMarker(
                point = ChartPoint(first.index?.let { x(it) } ?: 1f, y(first.mgdl)),
                value = source.bg(first.mgdl),
                kind = first.kind,
                curve = first.curve,
                second = same.getOrNull(1)?.curve,
                offLine = first.index == null || first.pastEnd,
                time = first.at?.let { dateUtil.timeString((rt.timestamp ?: runTime) + it * T.mins(MINUTES_PER_POINT.toLong()).msecs()) }.orEmpty(),
                belowFloor = isBelow(first.mgdl),
                // The end and the lowest after the start are stored clamped: never below 39
                storedClamped = first.kind != MarkerKind.LOWEST && first.mgdl <= CLAMP_MGDL,
                name = rh.gs(
                    when (first.kind) {
                        MarkerKind.EVENTUAL           -> UiStrings.chip_details_mark_eventual
                        MarkerKind.LOWEST             -> UiStrings.chip_details_mark_lowest
                        MarkerKind.LOWEST_AFTER_START -> UiStrings.chip_details_mark_lowest_after
                    },
                    name,
                    ((fromIndex(first.curve) ?: 0) * MINUTES_PER_POINT)
                )
            )
        }
        // The start lines of the lowest values of Pred ↓: IOB and COB, and UAM
        val starts = buildList {
            val iobCob = listOf(PredictionCurve.IOB, PredictionCurve.COB).filter { curves.getValue(it).size > (predFrom ?: Int.MAX_VALUE) / MINUTES_PER_POINT }
            if (predFrom != null && iobCob.isNotEmpty()) {
                val names = iobCob.map { rh.gs(curveName(it)) }
                val name = if (names.size > 1) rh.gs(UiStrings.chip_details_two_names, names[0], names[1]) else names[0]
                add(PredictionStart(x(predFrom / MINUTES_PER_POINT), rh.gs(UiStrings.chip_details_marker_lowest_after_name, name), rh.gs(UiStrings.chip_details_start_info, predFrom, name)))
            }
            if (uamFrom != null && curves.getValue(PredictionCurve.UAM).size > uamFrom / MINUTES_PER_POINT) {
                val name = rh.gs(curveName(PredictionCurve.UAM))
                add(PredictionStart(x(uamFrom / MINUTES_PER_POINT), rh.gs(UiStrings.chip_details_marker_lowest_after_name, name), rh.gs(UiStrings.chip_details_start_info, uamFrom, name), uam = true))
            }
        }
        val naive = d?.naiveEventualBG?.let { value ->
            val bg = rt.bg
            val iob = rt.IOB
            val sens = d.naiveSens // the ISF the naive line really used
            if (bg != null && iob != null && sens != null) NaiveEventual(ChartPoint(1f, y(value)), source.bg(bg), df.to2Decimal(iob), source.bg(sens), source.bg(value), belowFloor = isBelow(value)) else null
        }
        val minBg = d?.thresholdMinBg
        val maxBg = d?.maxBg
        val now = rt.timestamp ?: runTime
        // A line stays on the floor (it is stored from 39 on, a little below a floor of 45)
        fun line(c: PredictionCurve) = curves.getValue(c).mapIndexed { i, v -> ChartPoint(x(i), if (isBelow(v.toDouble())) floorY!! else y(v.toDouble())) }
        val hasRaw = listOf(d?.predIobRaw, d?.predZtRaw, d?.predCobRaw, d?.predUamRaw).any { it != null }
        return PredictionChart(
            iob = line(PredictionCurve.IOB),
            zt = line(PredictionCurve.ZT),
            cob = line(PredictionCurve.COB),
            uam = line(PredictionCurve.UAM),
            floorY = floorY,
            fullRange = full,
            // The full range view, when it shows more than this one
            full = if (!full && (below || hasRaw)) prediction(rt, runTime, full = true) else null,
            targetY = y(target),
            rangeLowY = y(lowMark),
            rangeHighY = y(highMark),
            markers = markers,
            starts = starts,
            xTicks = source.timeTicks(now, now + (length - 1) * T.mins(5).msecs(), now, 1),
            yTicks = source.valueTicks(ticks, plotLow, range.endInclusive) { df.to0Decimal(it) }.filter { it.fraction >= (floorY ?: 0f) },
            target = source.bg(target),
            targetInfo = targetInfo(target, minBg, maxBg),
            lowest = d?.minPredBG?.let { source.bg(it) }.orEmpty(),
            eventual = rt.eventualBG?.let { source.bg(it) }.orEmpty(),
            naive = naive,
            lowY = low?.let { y(it) },
            low = low?.let { source.bg(it) }.orEmpty(),
            lowSource = d?.let { lowSource(it) }
        )
    }

    /**
     * The popup of the target. It is the middle of min BG and max BG (each rounded to whole mg/dL, so up to 1 off),
     * unless the lowest target (80 mg/dL) held it up, or the loop moved it on its own (e.g. for a high BG).
     */
    internal fun targetInfo(target: Double, minBg: Double?, maxBg: Double?): String {
        val rh = source.rh
        if (minBg == null || maxBg == null) return rh.gs(UiStrings.chip_details_target_line, source.bg(target))
        val middle = (minBg + maxBg) / 2
        val text = when {
            abs(target - middle) <= 1.0                                                       -> UiStrings.chip_details_target_info
            target <= TargetDetailsBuilder.FLOOR_MGDL && middle < TargetDetailsBuilder.FLOOR_MGDL -> UiStrings.chip_details_target_info_floor
            else                                                                              -> UiStrings.chip_details_target_info_other
        }
        return rh.gs(text, source.bg(target), source.bg(minBg), source.bg(maxBg))
    }

    /** The short name of a prediction line, e.g. "COB". */
    private fun curveName(curve: PredictionCurve): TextRef = when (curve) {
        PredictionCurve.IOB -> CoreUiStrings.iob
        PredictionCurve.ZT  -> UiStrings.chip_details_zt_prediction
        PredictionCurve.COB -> CoreUiStrings.cob
        PredictionCurve.UAM -> UiStrings.chip_details_uam_prediction
    }

    /** The basal of the overview graph, the last 3 h up to the loop run [now], and the new temp when one was set. */
    private fun basalChart(graph: BasalGraphData?, profileRate: Double, rate: Double?, duration: Int?, noSmb: Double?, noSmbApprox: Boolean, now: Long): BasalChart? {
        if (graph == null) return null
        val newTemp = rate?.takeIf { duration != null && duration > 0 }
        val start = now - T.hours(3).msecs()
        val end = now + T.hours(2).msecs()
        val newTempEnd = now + T.mins(duration?.toLong() ?: 0L).msecs()
        fun window(points: List<GraphDataPoint>, until: Long): List<GraphDataPoint> {
            // The step before the window holds its value into the window
            val before = points.lastOrNull { it.timestamp <= start }?.let { GraphDataPoint(start, it.value) }
            val inside = listOfNotNull(before) + points.filter { it.timestamp in (start + 1)..<until }
            // A step line ends at its last point: hold the last value to the end of the window
            val endValue = inside.lastOrNull()?.value ?: return inside
            return inside + GraphDataPoint(until, endValue)
        }
        val profile = window(graph.profileBasal, end)
        val delivered = window(graph.actualBasal, now)
        if (delivered.isEmpty()) return null
        val top = (listOf(newTemp ?: 0.0, profileRate, noSmb ?: 0.0) + profile.map { it.value } + delivered.map { it.value }).max().coerceAtLeast(0.1)
        val (range, ticks) = niceRange(0.0, top, 2)
        val df = source.decimalFormatter
        fun points(list: List<GraphDataPoint>) = list.map { ChartPoint(fraction(it.timestamp.toDouble(), start.toDouble(), end.toDouble()), fraction(it.value, 0.0, range.endInclusive)) }
        return BasalChart(
            profile = points(profile),
            delivered = points(delivered),
            nowX = fraction(now.toDouble(), start.toDouble(), end.toDouble()),
            newTempEndX = fraction(newTempEnd.toDouble(), start.toDouble(), end.toDouble()),
            newTempY = newTemp?.let { fraction(it, 0.0, range.endInclusive) },
            newTempRate = newTemp?.let { source.rateUnits(it) }.orEmpty(),
            newTempDuration = if (newTemp != null && duration != null) source.rh.gs(CoreUiStrings.format_mins, duration) else "",
            noSmbY = noSmb?.let { fraction(it, 0.0, range.endInclusive) },
            noSmbRate = noSmb?.let { approxText(df.to2Decimal(it), noSmbApprox) }.orEmpty(),
            xTicks = source.timeTicks(start, end, now, 1),
            yTicks = source.valueTicks(ticks, 0.0, range.endInclusive) { df.to1Decimal(it) }
        )
    }

    companion object {

        /** The bars end a little above the largest rate. */
        private const val BAR_HEADROOM = 1.15

        /** `naive_eventualBG < 40` sets a 30 min zero temp, in mg/dL. */
        private const val NAIVE_FLOOR_MGDL = 40.0

        /** `setTempBasal` keeps a temp with more than (asked minutes − 10) left. */
        private const val KEEP_MINUTES_MARGIN = 10

        /** The SMB hold back: under 30 min a lower rate for 30 min, else a zero temp. */
        private const val SMB_LOW_TEMP_MINUTES = 30

        /** The step the zero temp minutes are rounded to. */
        private const val STEP_MINUTES = 30

        /** The 20 min of basal in `IOB < −basal × 20 ÷ 60`, the low glucose suspend skip. */
        private const val LOW_GUARD_SKIP_MINUTES = 20

        /** The SMB low temp is at most 60 min: the length of the hold back bars. */
        private const val HOLD_BAR_MINUTES = 60

        /** calculate_expected_delta: the 2 h to reach the target, in 5-min steps. */
        private const val EXPECTED_STEPS = 24.0

        /** The high temp of the rate sum runs 30 min. */
        private const val HIGH_TEMP_MINUTES = 30

        /** The 40 mg/dL of `min_bg − 0.5 × (min_bg − 40)` in `DetermineBasalSMB`. */
        private const val THRESHOLD_FLOOR_MGDL = 40.0

        /** The predictions are 5 min a point. */
        private const val MINUTES_PER_POINT = 5

        /** The floor of the prediction chart: 2.5 mmol/L. Marks below it sit in a strip under it. */
        internal const val PRED_FLOOR_MGDL = 45.0

        /** The strip under the floor takes this share of the scale above it. */
        private const val STRIP_SHARE = 0.12

        /** SMB is off when the max delta is more than 20 % of BG (`maxDelta > 0.20 * bg`). */
        private const val MAX_DELTA_SHARE = 0.2

        /** The zoomed delta popup: room above the highest delta or limit. */
        private const val DELTA_HEADROOM = 1.25

        /** The full range delta popup: room above BG. */
        private const val FULL_HEADROOM = 1.05

        /** Margin around the min delta popup scale, as a share of its range. */
        private const val DELTA_MARGIN = 0.1

        /** The zero temp bars run to 120 min, the longest zero temp. */
        private const val ZERO_BAR_MINUTES = 120

        /** A delta row: 0 at 12 % of the width, the limit at 80 %. */
        private const val DELTA_ZERO = 0.12
        private const val DELTA_LIMIT_AT = 0.8

        /** Eventual BG more than this (or the spread of the other values, if larger) above them is off the guard line. */
        private const val EVENTUAL_OFF_SPAN_MGDL = 36.0

        /** Two BG values in mg/dL closer than this are the same rounded value. */
        private const val SAME_BG_MGDL = 0.5

        /** determine_basal stores the predictions from 39 mg/dL on. */
        private const val CLAMP_MGDL = 39.0
    }
}

/** The four states of SMB in a loop run. */
enum class SmbState {

    /** The SMB part ran: an SMB could be given. */
    ALLOWED,

    /** The guard or max delta switched SMB off. */
    BLOCKED,

    /** SMB is off by the settings or the conditions (e.g. a high temp target). */
    OFF,

    /** SMB was on, but the run ended before the SMB part (low BG, IOB above max IOB, no BG). */
    NOT_REACHED
}

/**
 * True when SMB stayed on to the end of the checks: `smbEnabled` is stored before the guard and max delta can switch
 * it off, so those two count too.
 */
internal fun smbOn(d: RtDetails): Boolean = d.smbEnabled == true && d.smbBlockedByGuard != true && d.smbBlockedByMaxDelta != true

/** The SMB state of [d], as `DetermineBasalSMB` stored it. */
internal fun smbState(d: RtDetails?): SmbState = when {
    d == null                                                     -> SmbState.NOT_REACHED
    d.smbEnabled == false                                         -> SmbState.OFF
    d.smbBlockedByGuard == true || d.smbBlockedByMaxDelta == true -> SmbState.BLOCKED
    d.maxBolus != null                                            -> SmbState.ALLOWED
    else                                                          -> SmbState.NOT_REACHED
}

/** The SMB state box: title, reason and tone. The same in the SMB and the temp basal dialog. */
internal fun smbStateBox(rh: TextResolver, d: RtDetails?, given: String? = null): StateBoxState {
    val state = smbState(d)
    // "Given" only when an SMB really went out: "allowed" alone is not green, it is not a dose
    val gave = state == SmbState.ALLOWED && given != null
    val title = if (gave) rh.gs(UiStrings.chip_details_smb_given_title, given) else rh.gs(
        when (state) {
            SmbState.ALLOWED     -> UiStrings.chip_details_smb_allowed
            SmbState.BLOCKED     -> UiStrings.chip_details_smb_blocked
            SmbState.OFF         -> UiStrings.chip_details_smb_state_off
            SmbState.NOT_REACHED -> UiStrings.chip_details_smb_state_not_reached
        }
    )
    val reason = when (state) {
        SmbState.ALLOWED     -> if (d?.smbTooSoon == true) d.smbIntervalMinutes?.let { rh.gs(UiStrings.chip_details_smb_too_soon, it) }.orEmpty() else ""
        SmbState.BLOCKED     -> rh.gs(if (d?.smbBlockedByGuard == true) UiStrings.chip_details_smb_blocked_guard else UiStrings.chip_details_smb_max_delta)
        SmbState.OFF         -> rh.gs(UiStrings.chip_details_smb_off)
        SmbState.NOT_REACHED -> rh.gs(
            when {
                d == null                                         -> UiStrings.chip_details_no_bg_run
                d.lowTempInsulinReq != null || d.basalRising == true -> UiStrings.chip_details_not_reached_low
                d.basalIobAboveMax == true                        -> UiStrings.chip_details_not_reached_iob
                else                                              -> UiStrings.chip_details_not_reached
            }
        )
    }
    val tone = when {
        gave                       -> StateTone.GOOD
        state == SmbState.BLOCKED  -> StateTone.BAD
        else                       -> StateTone.NEUTRAL
    }
    return StateBoxState(title, reason, tone)
}
