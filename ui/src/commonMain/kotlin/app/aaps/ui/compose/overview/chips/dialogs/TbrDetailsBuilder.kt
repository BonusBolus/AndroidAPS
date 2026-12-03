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
        val noSmbValue = noSmbRate(rt, rate, requested, maxSafe)
        val top = listOfNotNull(basal, algorithmBasal, rate, requested, maxSafe, noSmbValue).maxOrNull()?.coerceAtLeast(0.1)?.times(BAR_HEADROOM) ?: 1.0
        fun bar(r: Double) = BarValue(df.to2Decimal(r), fraction(r, 0.0, top))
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
                approx = df.to2Decimal(round(basal, 2) * round(ratio, 2)) != df.to2Decimal(algorithmBasal)
            ) else null
        // The "No SMB" panel: basal + 2 × needed, up to max basal, not below 0. Only where the algorithm made that sum.
        val rateSum = if (needed != null && !needed.lowPath && algorithmBasal != null && requested != null && insulinReq != null)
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
                val below = path == TempBasalPath.SMB_LOW_TEMP
                TbrSmbLowTemp(
                    naive = source.bg(naive),
                    minIob = source.bg(minIob),
                    target = source.bg(target),
                    rate = if (below && algorithmRate != null) df.to2Decimal(algorithmRate) else "",
                    duration = if (below && algorithmDuration != null) rh.gs(CoreUiStrings.format_mins, algorithmDuration) else "",
                    average = source.bg(avg),
                    naiveFraction = at(naive),
                    minIobFraction = at(minIob),
                    averageFraction = at(avg),
                    targetFraction = at(target),
                    belowTarget = below
                )
            } else null
        } else null
        val guard = d?.minGuardBG?.let { g -> d.threshold?.let { th -> TbrGuard(source.bg(g), source.bg(th), allowed = g >= th) } }
        val lowGuard = if (d?.lowGuardZeroTemp == true && rt.rate != null) lowGuard(rt, basal) else null
        val lowTemp = if (d?.lowTempInsulinReq != null && lowGuard == null) lowTemp(rt, basal) else null
        // "Not given" only when no SMB went out in this run: an SMB gives that insulin anyway
        val notGiven = if (capped && smbGiven == null) TbrNotGiven(fraction(requested, 0.0, top), source.insulinUnits((requested - maxSafe) * 0.5)) else null
        val smbBox = smbStateBox(rh, d)
        val state = tbrState(run)
        return TbrDetailsUiState(
            lines = lines,
            profileBasal = basal?.let { bar(it) },
            algorithmBasal = algorithmBasal?.let { bar(it) },
            tempSet = tempSet,
            cancelled = cancelled,
            smbLine = smbGiven?.let { rh.gs(UiStrings.chip_details_smb_state_line_given, smbBox.title, source.insulinUnits(it)) }
                ?: rh.gs(UiStrings.chip_details_smb_state_line, smbBox.title),
            smbTone = smbBox.tone,
            noSmb = TbrOption(
                bar = noSmbValue?.let { bar(it) },
                active = !smbActive,
                info = noSmbInfo(rt, smbActive)
            ),
            withSmb = TbrOption(
                bar = if (smbActive) rate?.let { bar(it) } else null,
                active = smbActive,
                info = if (smbActive) listOfNotNull(
                    smbGiven?.let { rh.gs(UiStrings.chip_details_with_smb_line, source.insulinUnits(it)) },
                    rh.gs(UiStrings.chip_details_smb_holds_basal)
                ) else listOf(smbBox.title, smbBox.reason).filter { it.isNotEmpty() }
            ),
            maxBasalFraction = maxSafe?.let { fraction(it, 0.0, top) },
            maxBasal = maxSafe?.let { source.rateUnits(it) }.orEmpty(),
            basalSum = basalSum,
            prediction = rt?.let { prediction(it, runTime ?: 0L) },
            state = state,
            needed = needed,
            rate = rateSum,
            noSmbNote = if (rateSum == null) noSmbInfo(rt, smbActive = false).firstOrNull().orEmpty() else "",
            smbLowTemp = smbLowTemp,
            withSmbNote = if (smbLowTemp == null) smbBox.reason.ifEmpty { smbBox.title } else "",
            guard = guard,
            lowGuard = lowGuard,
            lowTemp = lowTemp,
            basal = if (runTime == null || basal == null) null
            else basalChart(basalGraph, basal, if (tempSet) rate else null, duration, if (smbActive) noSmbValue else null, runTime),
            // The algorithm's own words, where no block explains the result
            reason = rt?.reason?.toString().orEmpty().takeIf { d == null || cancelled || algorithmRate == null || state.reason.isEmpty() }.orEmpty(),
            notGiven = notGiven,
            smbGiven = smbGiven?.let { source.insulinUnits(it) }.orEmpty(),
            maxBasalSource = run?.oapsProfile?.let { maxBasalSource(it, maxSafe) }
        )
    }

    /**
     * The rate without SMB. Without an SMB part in the run it is the rate that was set. With one, it is what
     * `DetermineBasalSMB` would have set with SMB off: profile basal when BG is lower than expected
     * (min delta < expected delta) or in range (min(eventual, minPredBG) < max BG), else basal + 2 × needed
     * up to max basal, not below 0. Null when not known.
     */
    private fun noSmbRate(rt: RT?, rate: Double?, requested: Double?, maxSafe: Double?): Double? {
        val d = rt?.details ?: return null
        if (d.maxBolus == null) return rate
        val minDelta = d.minDelta
        val expected = d.expectedDelta
        val maxBg = d.maxBg
        val eventual = rt.eventualBG
        val minPred = d.minPredBG
        return when {
            minDelta != null && expected != null && minDelta < expected                       -> d.algorithmBasal
            eventual != null && minPred != null && maxBg != null && min(eventual, minPred) < maxBg -> d.algorithmBasal
            requested != null                                                                  -> min(requested, maxSafe ?: requested).coerceAtLeast(0.0)
            else                                                                               -> null
        }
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
            rate == null               -> box(UiStrings.chip_details_state_keep_title, reason, StateTone.NEUTRAL)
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
     * the ISF of the run. Null when the run has no details.
     */
    internal fun needed(rt: RT): TbrNeeded? {
        val d = rt.details ?: return null
        val target = rt.targetBG ?: return null
        val eventual = rt.eventualBG ?: return null
        val df = source.decimalFormatter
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
            isf = source.bg(isf),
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
        val target = rt.targetBG ?: return null
        val eventual = rt.eventualBG ?: return null
        val minPred = d.minPredBG ?: return null
        val isf = (d.insulinReqSens ?: d.sens)?.takeIf { it > 0.0 } ?: return null
        return round((min(minPred, eventual) - target) / isf, 2)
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
        return PredLowSource(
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
    internal fun lowGuard(rt: RT, currentBasal: Double?): TbrLowGuard? {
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
        return TbrLowGuard(
            value = source.bg(if (bgBelow) bg else guard),
            isBg = bgBelow,
            low = source.bg(low),
            target = source.bg(target),
            guard = source.bg(guard),
            isf = source.bg(sens),
            worstCase = df.to2Decimal(worst),
            basal = currentBasal?.let { df.to2Decimal(it) }.orEmpty(),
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
     * UAM, its lowest value after the start time (cross, Pred ↓ is made of these). Two lines with the same
     * marker at the same point share one marker in both colours.
     */
    internal fun prediction(rt: RT, runTime: Long): PredictionChart? {
        val pred = rt.predBGs ?: return null
        val curves = mapOf(
            PredictionCurve.IOB to pred.IOB.orEmpty(),
            PredictionCurve.ZT to pred.ZT.orEmpty(),
            PredictionCurve.COB to pred.COB.orEmpty(),
            PredictionCurve.UAM to pred.UAM.orEmpty()
        )
        val length = curves.values.maxOf { it.size }
        if (length < 2) return null
        val target = rt.targetBG ?: return null
        val rh = source.rh
        val df = source.decimalFormatter
        val pu = source.profileUtil
        val lowMark = pu.convertToMgdlDetect(preferences.get(UnitDoubleKey.OverviewLowMark))
        val highMark = pu.convertToMgdlDetect(preferences.get(UnitDoubleKey.OverviewHighMark))
        val d = rt.details
        // The low limit is a line in the chart. The guard (minGuardBG) is not: it is often far below the
        // curves and would squash the scale; it is shown in the guard row and the guard bar instead.
        val low = d?.threshold
        // The scale fits the curves and the lines; the in-range shade is cut where it is outside
        val values = curves.values.flatten().map { it.toDouble() } + target + listOfNotNull(low, d?.naiveEventualBG)
        val (range, ticks) = niceRange(source.bgValue(values.min()), source.bgValue(values.max()), 4)
        fun y(mgdl: Double) = fraction(source.bgValue(mgdl), range.start, range.endInclusive)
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
        /** The point of [value] on the line from [from] on, else its lowest point there. */
        fun indexOf(line: List<Int>, from: Int, value: Double?): Int? {
            if (from > line.lastIndex) return null
            val range = from..line.lastIndex
            return value?.let { v -> range.firstOrNull { line[it].toDouble() == round(v, 0) } } ?: range.minBy { line[it] }
        }
        data class Raw(val index: Int, val mgdl: Double, val kind: MarkerKind, val curve: PredictionCurve)
        val raw = buildList {
            curves.forEach { (curve, line) ->
                if (line.isEmpty()) return@forEach
                add(Raw(line.lastIndex, line.last().toDouble(), MarkerKind.EVENTUAL, curve))
                indexOf(line, 0, guardValue(curve))?.let { add(Raw(it, guardValue(curve) ?: line[it].toDouble(), MarkerKind.LOWEST, curve)) }
                fromIndex(curve)?.let { from -> indexOf(line, from, predValue(curve))?.let { add(Raw(it, predValue(curve) ?: line[it].toDouble(), MarkerKind.LOWEST_AFTER_START, curve)) } }
            }
        }
        // One marker for two lines with the same marker at the same point
        val markers = raw.groupBy { Triple(it.index, source.bg(it.mgdl), it.kind) }.values.map { same ->
            val first = same.first()
            val names = same.take(2).map { rh.gs(curveName(it.curve)) }
            val name = if (names.size > 1) rh.gs(UiStrings.chip_details_two_names, names[0], names[1]) else names[0]
            PredictionMarker(
                point = ChartPoint(x(first.index), y(first.mgdl)),
                value = source.bg(first.mgdl),
                kind = first.kind,
                curve = first.curve,
                second = same.getOrNull(1)?.curve,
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
                add(PredictionStart(x(uamFrom / MINUTES_PER_POINT), rh.gs(UiStrings.chip_details_marker_lowest_name, name), rh.gs(UiStrings.chip_details_start_info, uamFrom, name)))
            }
        }
        val naive = d?.naiveEventualBG?.let { value ->
            val bg = rt.bg
            val iob = rt.IOB
            val sens = d.naiveSens // the ISF the naive line really used
            if (bg != null && iob != null && sens != null) NaiveEventual(ChartPoint(1f, y(value)), source.bg(bg), df.to2Decimal(iob), source.bg(sens), source.bg(value)) else null
        }
        val minBg = d?.thresholdMinBg
        val maxBg = d?.maxBg
        val now = rt.timestamp ?: runTime
        return PredictionChart(
            iob = curves.getValue(PredictionCurve.IOB).mapIndexed { i, v -> ChartPoint(x(i), y(v.toDouble())) },
            zt = curves.getValue(PredictionCurve.ZT).mapIndexed { i, v -> ChartPoint(x(i), y(v.toDouble())) },
            cob = curves.getValue(PredictionCurve.COB).mapIndexed { i, v -> ChartPoint(x(i), y(v.toDouble())) },
            uam = curves.getValue(PredictionCurve.UAM).mapIndexed { i, v -> ChartPoint(x(i), y(v.toDouble())) },
            targetY = y(target),
            rangeLowY = y(lowMark),
            rangeHighY = y(highMark),
            markers = markers,
            starts = starts,
            xTicks = source.timeTicks(now, now + (length - 1) * T.mins(5).msecs(), now, 1),
            yTicks = source.valueTicks(ticks, range.start, range.endInclusive) { df.to0Decimal(it) },
            target = source.bg(target),
            targetInfo = if (minBg != null && maxBg != null) rh.gs(UiStrings.chip_details_target_info, source.bg(target), source.bg(minBg), source.bg(maxBg))
            else rh.gs(UiStrings.chip_details_target_line, source.bg(target)),
            lowest = d?.minPredBG?.let { source.bg(it) }.orEmpty(),
            eventual = rt.eventualBG?.let { source.bg(it) }.orEmpty(),
            naive = naive,
            lowY = low?.let { y(it) },
            low = low?.let { source.bg(it) }.orEmpty(),
            lowSource = d?.let { lowSource(it) }
        )
    }

    /** The short name of a prediction line, e.g. "COB". */
    private fun curveName(curve: PredictionCurve): TextRef = when (curve) {
        PredictionCurve.IOB -> CoreUiStrings.iob
        PredictionCurve.ZT  -> UiStrings.chip_details_zt_prediction
        PredictionCurve.COB -> CoreUiStrings.cob
        PredictionCurve.UAM -> UiStrings.chip_details_uam_prediction
    }

    /** The basal of the overview graph, the last 3 h up to the loop run [now], and the new temp when one was set. */
    private fun basalChart(graph: BasalGraphData?, profileRate: Double, rate: Double?, duration: Int?, noSmb: Double?, now: Long): BasalChart? {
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
            noSmbRate = noSmb?.let { df.to2Decimal(it) }.orEmpty(),
            xTicks = source.timeTicks(start, end, now, 1),
            yTicks = source.valueTicks(ticks, 0.0, range.endInclusive) { df.to1Decimal(it) }
        )
    }

    companion object {

        /** The bars end a little above the largest rate. */
        private const val BAR_HEADROOM = 1.15

        /** The 40 mg/dL of `min_bg − 0.5 × (min_bg − 40)` in `DetermineBasalSMB`. */
        private const val THRESHOLD_FLOOR_MGDL = 40.0

        /** The predictions are 5 min a point. */
        private const val MINUTES_PER_POINT = 5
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
internal fun smbStateBox(rh: TextResolver, d: RtDetails?): StateBoxState {
    val state = smbState(d)
    val title = rh.gs(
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
    val tone = when (state) {
        SmbState.ALLOWED -> StateTone.GOOD
        SmbState.BLOCKED -> StateTone.BAD
        else             -> StateTone.NEUTRAL
    }
    return StateBoxState(title, reason, tone)
}
