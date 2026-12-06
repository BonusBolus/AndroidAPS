package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.time.T
import app.aaps.core.interfaces.InterfacesStrings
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
            runTime?.let { add(source.runLine(it)) }
            basal?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.base_basal_rate_label), source.rateUnits(it)))) }
            d?.algorithmBasal?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(UiStrings.chip_details_basal_in_algorithm), source.rateUnits(it)))) }
            runningTempText?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.temp_basal), it), LineEmphasis.VALUE)) }
            if (isEmpty()) add(source.noDataLine())
        }
        val algorithmBasal = d?.algorithmBasal
        val smbActive = d?.maxBolus != null
        val noSmb = noSmbRate(rt, rate, requested, maxSafe)
        val noSmbValue = noSmb?.rate
        val top = listOfNotNull(basal, algorithmBasal, rate, requested, maxSafe, noSmbValue).maxOrNull()?.coerceAtLeast(0.1)?.times(BAR_HEADROOM) ?: 1.0
        fun bar(r: Double, approx: Boolean = false) = BarValue(approxText(df.to2Decimal(r), approx), fraction(r, 0.0, top))
        // A client knows the master's result, but not its inputs: the basal here is the client's own profile basal
        val basalApprox = source.isClient
        val capped = requested != null && maxSafe != null && requested > maxSafe
        val target = rt?.targetBG
        // The rate is made from insulinReq after the max IOB limit
        val insulinReq = if (d?.maxIobLimited == true) rt.insulinReq else d?.insulinReqUncapped
        val needed = rt?.let { needed(it) }
        val ratio = rt?.sensitivityRatio
        // basal = round_basal(profile basal × sensitivityRatio), DetermineBasalSMB
        val basalSum = if (basal != null && ratio != null && algorithmBasal != null)
            TbrBasalSum(
                profile = df.to2Decimal(basal),
                ratio = df.to2Decimal(ratio),
                ratioLabel = rh.gs(
                    when (ratioSource) {
                        AutosensDetailsBuilder.RatioSource.AUTOSENS    -> UiStrings.chip_details_autosens
                        AutosensDetailsBuilder.RatioSource.TDD         -> UiStrings.chip_details_tdd_ratio
                        AutosensDetailsBuilder.RatioSource.TEMP_TARGET -> CoreUiStrings.temporary_target
                        else                                           -> UiStrings.chip_details_ratio_label
                    }
                ),
                algorithm = df.to2Decimal(algorithmBasal),
                approx = basalApprox || df.to2Decimal(round(basal, 2) * round(ratio, 2)) != df.to2Decimal(algorithmBasal)
            ) else null
        // The "No SMB" panel: basal + 2 × needed, up to max basal, not below 0. Only where the algorithm made that
        // sum and the rate without SMB comes from it (with SMB off the run may have set the basal before it).
        val rateSum = if (needed != null && !needed.lowPath && algorithmBasal != null && requested != null && insulinReq != null && noSmb?.fromSum == true)
            TbrRate(
                basal = df.to2Decimal(algorithmBasal),
                insulinReq = df.to2Decimal(insulinReq),
                rate = df.to2Decimal(requested),
                cappedAt = if (capped) df.to2Decimal(maxSafe) else null,
                approx = df.to2Decimal(round(algorithmBasal, 2) + 2 * round(insulinReq, 2)) != df.to2Decimal(requested),
                twiceNeeded = df.to2Decimal(2 * insulinReq),
                basalFraction = fraction(algorithmBasal, 0.0, top),
                rateFraction = fraction(requested.coerceAtLeast(0.0), 0.0, top)
            ) else null
        val algorithmRate = rt?.rate
        val algorithmDuration = rt?.duration
        // The "With SMB" panel: avg( naive , IOB ↓ ) against the target, only when the SMB part ran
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
                    rate = algorithmRate?.let { df.to2Decimal(it) }.orEmpty(),
                    duration = algorithmDuration?.let { rh.gs(CoreUiStrings.format_mins, it) }.orEmpty(),
                    average = avgText,
                    naiveFraction = at(naive),
                    minIobFraction = at(minIob),
                    averageFraction = at(avg),
                    targetFraction = at(target),
                    belowTarget = below,
                    lowTempSet = lowTempSet,
                    // The run went on to the same high temp as without SMB: only then is it the same
                    sameAsNoSmb = !lowTempSet && noSmb?.fromSum == true,
                    note = note,
                    // Stored before the "too small for an SMB" rule: only a low temp that was set really holds it back
                    heldBack = if (!lowTempSet) "" else d.smbHoldBackInsulin?.let { u ->
                        d.smbHoldBackMinutes?.let { m -> rh.gs(UiStrings.chip_details_tbr_held_back, source.insulinUnits(u), rh.gs(CoreUiStrings.format_mins, m)) }
                    }.orEmpty(),
                    lowTempRate = d.smbLowTempRate?.let { rh.gs(UiStrings.chip_details_tbr_low_temp_rate, source.rateUnits(it)) }.orEmpty()
                )
            } else null
        } else null
        val guard = d?.minGuardBG?.let { g -> d.threshold?.let { th -> guardRow(g, th, zeroTemp = d.lowGuardZeroTemp == true) } }
        val lowGuard = if (d?.lowGuardZeroTemp == true && rt.rate != null) lowGuard(rt, basal, basalApprox) else null
        val lowTemp = if (d?.lowTempInsulinReq != null && lowGuard == null) lowTemp(rt, basal) else null
        // "Not given" only when the high temp asked for more than max basal (the SMB low temp also stores the
        // rate asked for, but does not use it), and no SMB went out in this run: an SMB gives that insulin anyway
        val notGiven = if (capped && path == TempBasalPath.HIGH_TEMP && smbGiven == null) TbrNotGiven(fraction(requested, 0.0, top), source.insulinUnits((requested - maxSafe) * 0.5)) else null
        val smbBox = smbStateBox(rh, d, smbGiven?.takeIf { it > 0.0 }?.let { source.insulinUnits(it) })
        val state = tbrState(run)
        // The new temp over the next 2 h: its height is the rate, the dashed line the basal in the algorithm
        val stripBasal = algorithmBasal ?: basal
        val result = if (rate != null && duration != null && duration > 0) {
            val scale = max(rate, stripBasal ?: 0.0).coerceAtLeast(0.1) * BAR_HEADROOM
            TbrResult(
                rateFraction = fraction(rate, 0.0, scale),
                basalFraction = stripBasal?.let { fraction(it, 0.0, scale) },
                durationFraction = fraction(duration.toDouble(), 0.0, RESULT_MINUTES),
                text = rh.gs(UiStrings.chip_details_tbr_result_value, source.rateUnits(rate), rh.gs(CoreUiStrings.format_mins, duration))
            )
        } else null
        return TbrDetailsUiState(
            lines = lines,
            profileBasal = basal?.let { bar(it) },
            algorithmBasal = algorithmBasal?.let { bar(it) },
            tempSet = tempSet,
            cancelled = cancelled,
            smbLine = smbBox.title,
            smbTone = smbBox.tone,
            noSmb = TbrOption(
                bar = noSmbValue?.let { bar(it, noSmb.approx) },
                active = !smbActive,
                info = noSmbInfo(rt, smbActive)
            ),
            withSmb = TbrOption(
                bar = if (smbActive) rate?.let { bar(it) } else null,
                active = smbActive,
                info = if (smbActive) listOfNotNull(
                    smbGiven?.let { rh.gs(UiStrings.chip_details_with_smb_line, source.insulinUnits(it)) },
                    // Only the SMB low temp holds basal back; otherwise the run went on to the high temp
                    rh.gs(UiStrings.chip_details_smb_holds_basal).takeIf { path == TempBasalPath.SMB_LOW_TEMP }
                ) else listOf(smbBox.title, smbBox.reason).filter { it.isNotEmpty() }
            ),
            maxBasalFraction = maxSafe?.let { fraction(it, 0.0, top) },
            maxBasal = maxSafe?.let { source.rateUnits(it) }.orEmpty(),
            basalSum = basalSum,
            prediction = rt?.let { prediction(it, runTime ?: 0L) },
            state = state,
            needed = needed,
            rate = rateSum,
            noSmbNote = if (rateSum == null) noSmbInfo(rt, smbActive).firstOrNull().orEmpty() else "",
            smbLowTemp = smbLowTemp,
            withSmbNote = if (smbLowTemp == null) smbBox.reason.ifEmpty { smbBox.title } else "",
            guard = guard,
            lowGuard = lowGuard,
            lowTemp = lowTemp,
            basal = if (runTime == null || basal == null) null
            else basalChart(basalGraph, basal, if (tempSet) rate else null, duration, if (smbActive) noSmbValue else null, noSmb?.approx == true, runTime),
            // The algorithm's own words, where no block explains the result
            reason = rt?.reason?.toString().orEmpty().takeIf { d == null || cancelled || algorithmRate == null || state.reason.isEmpty() }.orEmpty(),
            notGiven = notGiven,
            smbGiven = smbGiven?.let { source.insulinUnits(it) }.orEmpty(),
            maxBasalSource = run?.oapsProfile?.let { maxBasalSource(it, maxSafe) },
            runningTemp = d?.keptRunningTemp?.let { rh.gs(if (it) UiStrings.chip_details_tbr_running_kept else UiStrings.chip_details_tbr_running_replaced) }.orEmpty(),
            result = result,
            // Red: the low BG guard stopped the basal; green: a new temp; grey: nothing changes
            decisionTone = when {
                state.tone == StateTone.BAD    -> DecisionTone.STOP
                state.tone == StateTone.ACTIVE -> DecisionTone.GO
                else                           -> DecisionTone.NEUTRAL
            }
        )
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

    /**
     * The low BG guard row. The sign comes from the numbers; the result from what the run did: [zeroTemp] is the
     * zero temp of low glucose suspend, also when BG and not the guard was below the low limit. With the guard
     * below the limit and no zero temp, the run skipped it (IOB very low and BG rising faster than expected).
     */
    internal fun guardRow(guard: Double, low: Double, zeroTemp: Boolean): TbrGuard {
        val below = guard < low
        val (guardText, lowText) = source.bgPair(guard, low)
        val result = when {
            zeroTemp && below -> UiStrings.chip_details_zero_temp
            zeroTemp          -> UiStrings.chip_details_zero_temp_bg_low
            below             -> UiStrings.chip_details_no_zero_temp_rising
            else              -> UiStrings.chip_details_no_low_stop
        }
        return TbrGuard(guardText, lowText, allowed = !zeroTemp, below = below, result = source.rh.gs(result))
    }

    /** Why the "No SMB" rate is what it is, one line. */
    private fun noSmbInfo(rt: RT?, smbActive: Boolean): List<String> {
        val rh = source.rh
        val d = rt?.details ?: return listOf(rh.gs(UiStrings.chip_details_no_bg_run))
        val minDelta = d.minDelta
        val expected = d.expectedDelta
        val maxBg = d.maxBg
        val eventual = rt.eventualBG
        val minPred = d.minPredBG
        val text = when {
            d.lowGuardZeroTemp == true                                                         -> UiStrings.chip_details_state_lgs
            d.naiveBelow40 == true                                                             -> UiStrings.chip_details_state_naive_40
            d.basalRising == true                                                              -> UiStrings.chip_details_state_rising
            d.lowTempInsulinReq != null                                                        -> UiStrings.chip_details_state_low_temp
            (!smbActive && d.basalDeltaBelowExpected == true) ||
                (smbActive && minDelta != null && expected != null && minDelta < expected)      -> UiStrings.chip_details_state_delta
            (!smbActive && d.basalInRange == true) ||
                (smbActive && eventual != null && minPred != null && maxBg != null && min(eventual, minPred) < maxBg) -> UiStrings.chip_details_state_in_range
            d.basalIobAboveMax == true                                                         -> UiStrings.chip_details_state_iob_max
            else                                                                               -> UiStrings.chip_details_no_smb_sum
        }
        return listOf(rh.gs(text))
    }

    /** What the temp basal of this run is, and why: the state box. */
    private fun tbrState(run: LoopRunInfo?): StateBoxState {
        val rh = source.rh
        val rt = run?.rt
        val d = rt?.details
        fun box(title: TextRef, reason: TextRef?, tone: StateTone) = StateBoxState(rh.gs(title), reason?.let { rh.gs(it) }.orEmpty(), tone)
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
            rate == null               -> box(UiStrings.chip_details_state_keep_title, reason ?: UiStrings.chip_details_state_keep_reason, StateTone.NEUTRAL)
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
                lowestIsEventual = true,
                used = false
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
                lowestIsEventual = true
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
            used = computed != null,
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
        // How avgPredBG is made: the same tests as `DetermineBasalSMB` (a stored lowest value means the line was made)
        val avgNote = when {
            d.minCOBPredBG != null && d.minUAMPredBG != null -> UiStrings.chip_details_avg_note_cob_uam
            d.minCOBPredBG != null                           -> UiStrings.chip_details_avg_note_cob
            d.minUAMPredBG != null                           -> UiStrings.chip_details_avg_note_uam
            else                                             -> UiStrings.chip_details_avg_note_iob
        }
        // Raised to the lowest ZT value when that was higher
        val lifted = d.minZTGuardBG?.takeIf { it == avg }
        return PredLowSource(
            avgNotes = listOfNotNull(source.rh.gs(avgNote), lifted?.let { source.rh.gs(UiStrings.chip_details_avg_note_zt, source.bg(it)) }),
            branch = branch,
            iob = source.bg(iob),
            cob = cob?.let { source.bg(it) },
            ztUam = ztUam?.let { source.bg(it) },
            blend = d.blendedMinPredBG?.let { source.bg(it) },
            carbsShare = share?.let { percent(it) },
            restShare = share?.let { percent(1 - it) },
            guard = d.minGuardBG?.let { source.bg(it) },
            mix = source.bg(mix),
            avg = source.bg(avg),
            afterAvg = source.bg(afterAvg),
            maxCob = d.maxCOBPredBG?.let { source.bg(it) },
            minPred = source.bg(minPred),
            eventual = source.bg(eventual),
            lowest = source.bg(min(minPred, eventual))
        )
    }

    private fun percent(v: Double) = source.rh.gs(CoreUiStrings.units_format_percent, (v * 100).roundToInt())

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
     * The zero temp of low glucose suspend: BG or minGuardBG below the low limit. `( target − guard ) ÷ ISF`
     * is the insulin to make up, and the zero temp lasts that long at the current basal (30 to 120 min).
     */
    internal fun lowGuard(rt: RT, currentBasal: Double?, basalApprox: Boolean = false): TbrLowGuard? {
        val d = rt.details ?: return null
        val guard = d.minGuardBG ?: return null
        val low = d.threshold ?: return null
        val target = rt.targetBG ?: return null
        val sens = d.sens ?: return null
        val worst = d.worstCaseInsulinReq ?: return null
        val minutes = d.zeroTempMinutes ?: return null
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
            worstCase = df.to2Decimal(worst),
            // On a client the master's current basal is not known: the client's profile basal, "≈"
            basal = currentBasal?.let { approxText(df.to2Decimal(it), basalApprox) }.orEmpty(),
            duration = source.rh.gs(CoreUiStrings.format_mins, minutes)
        )
    }

    /**
     * The low temp when eventual BG is below min BG: `2 × ( eventual − target ) ÷ ISF = needed` (negative), then
     * `basal + 2 × needed = rate`. A rate of 0 or less is a zero temp.
     */
    internal fun lowTemp(rt: RT, algorithmBasal: Double?): TbrLowTemp? {
        val d = rt.details ?: return null
        val eventual = rt.eventualBG ?: return null
        val target = rt.targetBG ?: return null
        val sens = d.lowTempSens?.takeIf { it > 0.0 } ?: return null
        val insulinReq = d.lowTempInsulinReq ?: return null
        val requested = d.requestedRate ?: return null
        val basal = d.algorithmBasal ?: algorithmBasal ?: return null
        val result = rt.rate ?: return null
        val df = source.decimalFormatter
        val factor = d.lowTempDeltaFactor
        val shown = 2 * minOf(0.0, (source.bgRounded(eventual) - source.bgRounded(target)) / source.bgRounded(sens)) * (factor?.let { round(it, 2) } ?: 1.0)
        return TbrLowTemp(
            eventual = source.bg(eventual),
            target = source.bg(target),
            isf = source.bg(sens),
            deltaFactor = factor?.let { df.to2Decimal(it) },
            insulinReq = df.to2Decimal(insulinReq),
            approx = df.to2Decimal(shown) != df.to2Decimal(insulinReq),
            basal = df.to2Decimal(basal),
            rate = df.to2Decimal(requested),
            rateApprox = df.to2Decimal(round(basal, 2) + 2 * round(insulinReq, 2)) != df.to2Decimal(requested),
            result = df.to2Decimal(result),
            duration = rt.duration?.let { source.rh.gs(CoreUiStrings.format_mins, it) }.orEmpty(),
            zeroTemp = requested <= 0.0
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
        /** A marked point: [index] on the drawn line, null when the line does not have the value (drawn at the end). */
        data class Raw(val index: Int?, val mgdl: Double, val kind: MarkerKind, val curve: PredictionCurve)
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
            return Raw(i, value, kind, curve)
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
                offLine = first.index == null,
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
                add(PredictionStart(x(predFrom / MINUTES_PER_POINT), rh.gs(UiStrings.chip_details_marker_lowest_name, name), rh.gs(UiStrings.chip_details_start_info, predFrom, name)))
            }
            if (uamFrom != null && curves.getValue(PredictionCurve.UAM).size > uamFrom / MINUTES_PER_POINT) {
                val name = rh.gs(curveName(PredictionCurve.UAM))
                add(PredictionStart(x(uamFrom / MINUTES_PER_POINT), rh.gs(UiStrings.chip_details_marker_lowest_name, name), rh.gs(UiStrings.chip_details_start_info, uamFrom, name), uam = true))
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
        val end = now + T.mins((if (newTemp != null) duration else null)?.toLong() ?: 30L).msecs()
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
            newTempEndX = 1f,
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

        /** The result strip shows the next 120 minutes. */
        private const val RESULT_MINUTES = 120.0

        /** The 40 mg/dL of `min_bg − 0.5 × (min_bg − 40)` in `DetermineBasalSMB`. */
        private const val THRESHOLD_FLOOR_MGDL = 40.0

        /** The predictions are 5 min a point. */
        private const val MINUTES_PER_POINT = 5

        /** The floor of the prediction chart: 2.5 mmol/L. Marks below it sit in a strip under it. */
        internal const val PRED_FLOOR_MGDL = 45.0

        /** The strip under the floor takes this share of the scale above it. */
        private const val STRIP_SHARE = 0.12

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
