package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.time.T
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.OapsProfile
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.aps.TempBasalPath
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.overview.graph.BasalGraphData
import app.aaps.core.interfaces.overview.graph.GraphDataPoint
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.keys.UnitDoubleKey
import app.aaps.core.keys.interfaces.Preferences
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.extensions.toStringFull
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.min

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
        val top = listOfNotNull(basal, d?.algorithmBasal, rate, requested, maxSafe).maxOrNull()?.coerceAtLeast(0.1)?.times(BAR_HEADROOM) ?: 1.0
        fun bar(r: Double) = BarValue(df.to2Decimal(r), fraction(r, 0.0, top))
        val smbPath = path == TempBasalPath.SMB_LOW_TEMP
        // SMB_LOW_TEMP is also the path when no SMB went out (interval not passed, micro bolus 0)
        val lowTempWithoutSmb = smbPath && smbGiven == null
        val capped = path != null && requested != null && maxSafe != null && requested > maxSafe
        val target = rt?.targetBG
        // The rate is made from insulinReq after the max IOB limit
        val insulinReq = if (d?.maxIobLimited == true) rt?.insulinReq else d?.insulinReqUncapped
        val needed = rt?.let { needed(it) }
        val algorithmBasal = d?.algorithmBasal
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
        // On the SMB path this is the rate without the SMB: the dialog labels it "No SMB"
        val rateSum = if (needed != null && algorithmBasal != null && requested != null && insulinReq != null)
            TbrRate(
                basal = df.to2Decimal(algorithmBasal),
                insulinReq = df.to2Decimal(insulinReq),
                rate = df.to2Decimal(requested),
                cappedAt = if (capped) df.to2Decimal(maxSafe) else null,
                approx = df.to2Decimal(round(algorithmBasal, 2) + 2 * round(insulinReq, 2)) != df.to2Decimal(requested),
                twiceNeeded = df.to2Decimal(2 * insulinReq),
                basalFraction = fraction(algorithmBasal, 0.0, top),
                rateFraction = fraction(requested, 0.0, top)
            ) else null
        val algorithmRate = rt?.rate
        val algorithmDuration = rt?.duration
        val smbLowTemp = if (needed != null && smbPath && algorithmRate != null && algorithmDuration != null) {
            val naive = d.naiveEventualBG
            val minIob = d.minIOBPredBG
            if (naive != null && minIob != null && target != null) {
                // (naive + min IOB) ÷ 2 against target: how much basal the SMB path holds back
                val avg = (naive + minIob) / 2
                val values = listOf(naive, minIob, avg, target)
                val margin = ((values.max() - values.min()) * 0.1).coerceAtLeast(5.0)
                fun at(mgdl: Double) = fraction(mgdl, values.min() - margin, values.max() + margin)
                TbrSmbLowTemp(
                    naive = source.bg(naive),
                    minIob = source.bg(minIob),
                    target = source.bg(target),
                    rate = df.to2Decimal(algorithmRate),
                    duration = rh.gs(CoreUiStrings.format_mins, algorithmDuration),
                    average = source.bg(avg),
                    naiveFraction = at(naive),
                    minIobFraction = at(minIob),
                    averageFraction = at(avg),
                    targetFraction = at(target)
                )
            } else null
        } else null
        val guard = d?.minGuardBG?.let { g -> d.threshold?.let { th -> if (needed != null && g >= th) TbrGuard(source.bg(g), source.bg(th)) else null } }
        val lowGuard = if (d?.lowGuardZeroTemp == true && rt.rate != null) lowGuard(rt, basal) else null
        val lowTemp = if (d?.lowTempSet == true && lowGuard == null) lowTemp(rt, basal) else null
        // "Not given" only when no SMB went out in this run: an SMB gives that insulin anyway
        val notGiven = if (capped && smbGiven == null) TbrNotGiven(fraction(requested, 0.0, top), source.insulinUnits((requested - maxSafe) * 0.5)) else null
        // The reason explains every result no sum explains: other paths, no temp sent, low temp without an SMB
        val showReason = (needed == null && lowGuard == null && lowTemp == null) || lowTempWithoutSmb || algorithmRate == null || cancelled
        return TbrDetailsUiState(
            lines = lines,
            profileBasal = basal?.let { bar(it) },
            algorithmBasal = algorithmBasal?.let { bar(it) },
            tempBasal = if (rate != null && duration != null) bar(rate) else null,
            tempSet = tempSet,
            cancelled = cancelled,
            lowTempWithoutSmb = lowTempWithoutSmb,
            noSmbRate = if (smbPath && requested != null) bar(if (maxSafe != null) min(requested, maxSafe) else requested) else null,
            maxBasalFraction = maxSafe?.let { fraction(it, 0.0, top) },
            maxBasal = maxSafe?.let { source.rateUnits(it) }.orEmpty(),
            basalSum = basalSum,
            prediction = rt?.let { prediction(it, runTime ?: 0L) },
            needed = needed,
            rate = rateSum,
            smbLowTemp = smbLowTemp,
            guard = guard,
            lowGuard = lowGuard,
            lowTemp = lowTemp,
            basal = if (runTime == null || basal == null) null
            else basalChart(basalGraph, basal, if (tempSet) rate else null, duration, if (smbPath && requested != null) min(requested, maxSafe ?: requested) else null, runTime),
            reason = if (showReason) rt?.reason?.toString().orEmpty() else "",
            notGiven = notGiven,
            smbGiven = smbGiven?.let { source.insulinUnits(it) }.orEmpty(),
            maxBasalSource = run?.oapsProfile?.let { maxBasalSource(it, maxSafe) },
            barNotes = buildList {
                // Say why a part of the bars is not shown, so nobody looks for it
                if (path != null && !smbPath) add(rh.gs(if (smbGiven != null) UiStrings.chip_details_note_smb_no_low_temp else UiStrings.chip_details_smb_none))
                if (path != null && requested != null && maxSafe != null && !capped) add(rh.gs(UiStrings.chip_details_note_below_max))
            }
        )
    }

    /**
     * Step 1 of the high temp and the SMB: `( min(minPredBG, eventualBG) − target ) ÷ ISF = insulinReq`,
     * then `→ max IOB` when max IOB cut it. Null for every other path.
     */
    internal fun needed(rt: RT): TbrNeeded? {
        val d = rt.details ?: return null
        val maxIobLimited = d.maxIobLimited ?: return null
        if (d.tempBasalPath == null) return null
        // insulinReq after the max IOB limit: max_iob − IOB
        val capped = if (maxIobLimited) rt.insulinReq ?: return null else null
        val lowest = d.minPredBG?.let { mp -> rt.eventualBG?.let { min(mp, it) } } ?: return null
        val target = rt.targetBG ?: return null
        val isf = d.insulinReqSens?.takeIf { it > 0.0 } ?: return null
        val insulinReq = d.insulinReqUncapped ?: return null
        val df = source.decimalFormatter
        val shown = (source.bgRounded(lowest) - source.bgRounded(target)) / source.bgRounded(isf)
        return TbrNeeded(
            lowest = source.bg(lowest),
            target = source.bg(target),
            isf = source.bg(isf),
            insulinReq = df.to2Decimal(insulinReq),
            insulinReqText = source.insulinUnits(capped ?: insulinReq),
            approx = df.to2Decimal(shown) != df.to2Decimal(insulinReq),
            maxIobCap = capped?.let { df.to2Decimal(it) }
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

    /** The predictions of [rt], starting at the time of the loop run. */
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
        // Points of the curves themselves: the lowest and the last value of COB and UAM (the lowest values the
        // guard is made of), the last value of IOB and ZT
        val markers = buildList {
            fun mark(values: List<Int>, i: Int, lowest: Boolean, curve: PredictionCurve) =
                add(PredictionMarker(ChartPoint(x(i), y(values[i].toDouble())), source.bg(values[i].toDouble()), lowest, curve))
            pred.COB?.takeIf { it.isNotEmpty() }?.let { cob ->
                mark(cob, cob.indices.minBy { cob[it] }, lowest = true, PredictionCurve.COB)
                mark(cob, cob.lastIndex, lowest = false, PredictionCurve.COB)
            }
            pred.IOB?.takeIf { it.isNotEmpty() }?.let { mark(it, it.lastIndex, lowest = false, PredictionCurve.IOB) }
            pred.ZT?.takeIf { it.isNotEmpty() }?.let { mark(it, it.lastIndex, lowest = false, PredictionCurve.ZT) }
            pred.UAM?.takeIf { it.isNotEmpty() }?.let { uam ->
                mark(uam, uam.indices.minBy { uam[it] }, lowest = true, PredictionCurve.UAM)
                mark(uam, uam.lastIndex, lowest = false, PredictionCurve.UAM)
            }
        }
        val naive = d?.naiveEventualBG?.let { value ->
            val bg = rt.bg
            val iob = rt.IOB
            val sens = d.naiveSens // the ISF the naive line really used
            if (bg != null && iob != null && sens != null) NaiveEventual(ChartPoint(1f, y(value)), source.bg(bg), df.to2Decimal(iob), source.bg(sens), source.bg(value)) else null
        }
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
            xTicks = source.timeTicks(now, now + (length - 1) * T.mins(5).msecs(), now, 1),
            yTicks = source.valueTicks(ticks, range.start, range.endInclusive) { df.to0Decimal(it) },
            target = source.bg(target),
            lowest = d?.minPredBG?.let { source.bg(it) }.orEmpty(),
            eventual = rt.eventualBG?.let { source.bg(it) }.orEmpty(),
            naive = naive,
            lowY = low?.let { y(it) },
            low = low?.let { source.bg(it) }.orEmpty()
        )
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
    }
}
