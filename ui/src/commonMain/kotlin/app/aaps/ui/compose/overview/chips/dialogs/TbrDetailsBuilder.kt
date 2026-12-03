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
                approx = df.to2Decimal(round(algorithmBasal, 2) + 2 * round(insulinReq, 2)) != df.to2Decimal(requested)
            ) else null
        val algorithmRate = rt?.rate
        val algorithmDuration = rt?.duration
        val smbLowTemp = if (needed != null && smbPath && algorithmRate != null && algorithmDuration != null) {
            val naive = d.naiveEventualBG
            val minIob = d.minIOBPredBG
            if (naive != null && minIob != null && target != null)
                TbrSmbLowTemp(source.bg(naive), source.bg(minIob), source.bg(target), df.to2Decimal(algorithmRate), rh.gs(CoreUiStrings.format_mins, algorithmDuration))
            else null
        } else null
        val guard = d?.minGuardBG?.let { g -> d.threshold?.let { th -> if (needed != null && g >= th) TbrGuard(source.bg(g), source.bg(th)) else null } }
        // "Not given" only when no SMB went out in this run: an SMB gives that insulin anyway
        val notGiven = if (capped && smbGiven == null) TbrNotGiven(fraction(requested, 0.0, top), source.insulinUnits((requested - maxSafe) * 0.5)) else null
        // The reason explains every result no sum explains: other paths, no temp sent, low temp without an SMB
        val showReason = needed == null || lowTempWithoutSmb || algorithmRate == null || cancelled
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
        // The SMB guard (minGuardBG) and the low limit it is compared with: lines in the chart
        val guard = d?.minGuardBG
        val low = d?.threshold
        val values = curves.values.flatten().map { it.toDouble() } + target + lowMark + highMark + listOfNotNull(guard, low)
        val (range, ticks) = niceRange(source.bgValue(values.min()), source.bgValue(values.max()), 3)
        fun y(mgdl: Double) = fraction(source.bgValue(mgdl), range.start, range.endInclusive)
        fun x(i: Int) = i / (length - 1f)
        val markers = buildList {
            // The min IOB marker sits on the IOB curve where that value is; the other marked values are blends, not points of one curve
            val minIob = d?.minIOBPredBG
            val iob = pred.IOB.orEmpty()
            val at = if (minIob != null) iob.indexOfLast { it.toDouble() == minIob } else -1
            if (minIob != null && at >= 0) add(PredictionMarker(ChartPoint(x(at), y(minIob)), source.bg(minIob), PredictionMarkerKind.MIN_IOB, PredictionCurve.IOB))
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
            guardY = guard?.let { y(it) },
            guard = guard?.let { source.bg(it) }.orEmpty(),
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
            return listOfNotNull(before) + points.filter { it.timestamp in (start + 1)..until }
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
            profileRate = df.to2Decimal(profileRate),
            xTicks = source.timeTicks(start, end, now, 1),
            yTicks = source.valueTicks(ticks, 0.0, range.endInclusive) { df.to1Decimal(it) }
        )
    }

    companion object {

        /** The bars end a little above the largest rate. */
        private const val BAR_HEADROOM = 1.15
    }
}
