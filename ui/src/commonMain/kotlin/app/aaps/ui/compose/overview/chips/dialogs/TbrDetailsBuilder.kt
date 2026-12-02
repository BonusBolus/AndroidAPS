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
    private val source: ChipDetailsSource
) {

    suspend fun build(basalGraph: BasalGraphData?): TbrDetailsUiState {
        val now = dateUtil.now()
        val profile = profileFunction.getProfile()
        val runningText = persistenceLayer.getTemporaryBasalActiveAt(now)?.let { tb -> profile?.let { tb.toStringFull(it, dateUtil, source.rh) } }
        return build(
            rt = source.lastRt(),
            oapsProfile = source.lastRequest()?.oapsProfile,
            profileBasal = profile?.getBasal(),
            runningTempText = runningText,
            basalGraph = basalGraph,
            now = now
        )
    }

    internal fun build(rt: RT?, oapsProfile: OapsProfile?, profileBasal: Double?, runningTempText: String?, basalGraph: BasalGraphData?, now: Long): TbrDetailsUiState {
        val rh = source.rh
        val df = source.decimalFormatter
        val d = rt?.details
        // The basal the algorithm used: on the master its input, on a client the current profile basal
        val basal = oapsProfile?.current_basal ?: profileBasal ?: 0.0
        val maxSafe = d?.maxSafeBasal
        val requested = d?.requestedRate
        val path = d?.tempBasalPath
        val rate = rt?.rate
        val duration = rt?.duration
        val lines = buildList {
            add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.base_basal_rate_label), source.rateUnits(basal))))
            d?.algorithmBasal?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(UiStrings.chip_details_basal_in_algorithm), source.rateUnits(it)))) }
            runningTempText?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.temp_basal), it), LineEmphasis.VALUE)) }
        }
        val top = listOfNotNull(basal, d?.algorithmBasal, rate, requested, maxSafe).max().coerceAtLeast(0.1) * BAR_HEADROOM
        fun bar(r: Double) = BarValue(df.to2Decimal(r), fraction(r, 0.0, top))
        val smbPath = path == TempBasalPath.SMB_LOW_TEMP
        val capped = path != null && requested != null && maxSafe != null && requested > maxSafe
        val lowest = d?.minPredBG?.let { mp -> rt?.eventualBG?.let { min(mp, it) } }
        val target = rt?.targetBG
        val isf = d?.insulinReqSens
        val insulinReq = d?.insulinReqUncapped
        // The max IOB limit is a step the sums do not show: then only the reason
        val needed =
            if (path != null && d?.maxIobLimited == false && lowest != null && target != null && isf != null && isf > 0.0 && insulinReq != null) {
                val shown = (source.bgRounded(lowest) - source.bgRounded(target)) / source.bgRounded(isf)
                TbrNeeded(
                    lowest = source.bg(lowest),
                    target = source.bg(target),
                    isf = source.bg(isf),
                    insulinReq = df.to2Decimal(insulinReq),
                    insulinReqText = source.insulinUnits(insulinReq),
                    approx = df.to2Decimal(shown) != df.to2Decimal(insulinReq)
                )
            } else null
        val algorithmBasal = d?.algorithmBasal
        val rateSum = if (needed != null && algorithmBasal != null && requested != null && insulinReq != null)
            TbrRate(
                basal = df.to2Decimal(algorithmBasal),
                insulinReq = df.to2Decimal(insulinReq),
                rate = df.to2Decimal(requested),
                cappedAt = if (capped) df.to2Decimal(maxSafe) else null,
                approx = df.to2Decimal(round(algorithmBasal, 2) + 2 * round(insulinReq, 2)) != df.to2Decimal(requested)
            ) else null
        val smbLowTemp = if (needed != null && smbPath && rate != null && duration != null) {
            val naive = d?.naiveEventualBG
            val minIob = d?.minIOBPredBG
            if (naive != null && minIob != null && target != null)
                TbrSmbLowTemp(source.bg(naive), source.bg(minIob), source.bg(target), df.to2Decimal(rate), rh.gs(CoreUiStrings.format_mins, duration))
            else null
        } else null
        val guard = d?.minGuardBG?.let { g -> d?.threshold?.let { th -> if (needed != null && g >= th) TbrGuard(source.bg(g), source.bg(th)) else null } }
        val notGiven = if (capped) TbrNotGiven(fraction(requested, 0.0, top), source.insulinUnits((requested - maxSafe) * 0.5)) else null
        val units = rt?.units
        return TbrDetailsUiState(
            lines = lines,
            profileBasal = bar(basal),
            algorithmBasal = algorithmBasal?.let { bar(it) },
            tempBasal = if (rate != null && duration != null) bar(rate) else null,
            noSmbRate = if (smbPath && requested != null) bar(if (maxSafe != null) min(requested, maxSafe) else requested) else null,
            maxBasalFraction = maxSafe?.let { fraction(it, 0.0, top) },
            maxBasal = maxSafe?.let { source.rateUnits(it) }.orEmpty(),
            prediction = rt?.let { prediction(it) },
            needed = needed,
            rate = rateSum,
            smbLowTemp = smbLowTemp,
            guard = guard,
            basal = basalChart(basalGraph, basal, rate, duration, if (smbPath && requested != null) min(requested, maxSafe ?: requested) else null, now),
            reason = if (needed == null) rt?.reason?.toString().orEmpty() else "",
            notGiven = notGiven,
            smbGiven = if (smbPath && units != null && units > 0.0) source.insulinUnits(units) else "",
            maxBasalSource = oapsProfile?.let { maxBasalSource(it, maxSafe) }.orEmpty()
        )
    }

    /** `min(max basal setting, 3 × max daily basal, 4 × current basal)`, as `DetermineBasalSMB.getMaxSafeBasal`. */
    private fun maxBasalSource(p: OapsProfile, maxSafe: Double?): String? {
        maxSafe ?: return null
        val df = source.decimalFormatter
        return source.rh.gs(
            UiStrings.chip_details_max_basal_source,
            df.to2Decimal(maxSafe), df.to2Decimal(p.max_basal),
            df.to0Decimal(p.max_daily_safety_multiplier), df.to2Decimal(p.max_daily_basal), df.to2Decimal(p.max_daily_safety_multiplier * p.max_daily_basal),
            df.to0Decimal(p.current_basal_safety_multiplier), df.to2Decimal(p.current_basal), df.to2Decimal(p.current_basal_safety_multiplier * p.current_basal)
        )
    }

    private fun prediction(rt: RT): PredictionChart? {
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
        val values = curves.values.flatten().map { it.toDouble() } + target + lowMark + highMark
        val (range, ticks) = niceRange(source.bgValue(values.min()), source.bgValue(values.max()), 3)
        fun y(mgdl: Double) = fraction(source.bgValue(mgdl), range.start, range.endInclusive)
        fun x(i: Int) = i / (length - 1f)
        val d = rt.details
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
            val sens = d.sens
            if (bg != null && iob != null && sens != null) NaiveEventual(ChartPoint(1f, y(value)), source.bg(bg), df.to2Decimal(iob), source.bg(sens), source.bg(value)) else null
        }
        val now = rt.timestamp ?: 0L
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
            naive = naive
        )
    }

    /** The basal of the overview graph, the last 3 h, and the new temp. Null without a new temp or without history. */
    private fun basalChart(graph: BasalGraphData?, profileRate: Double, rate: Double?, duration: Int?, noSmb: Double?, now: Long): BasalChart? {
        if (graph == null || rate == null || duration == null || duration <= 0) return null
        val start = now - T.hours(3).msecs()
        val end = now + T.mins(duration.toLong()).msecs()
        fun window(points: List<GraphDataPoint>, until: Long): List<GraphDataPoint> {
            // The step before the window holds its value into the window
            val before = points.lastOrNull { it.timestamp <= start }?.let { GraphDataPoint(start, it.value) }
            return listOfNotNull(before) + points.filter { it.timestamp in (start + 1)..until }
        }
        val profile = window(graph.profileBasal, end)
        val delivered = window(graph.actualBasal, now)
        if (delivered.isEmpty()) return null
        val top = (listOf(rate, profileRate, noSmb ?: 0.0) + profile.map { it.value } + delivered.map { it.value }).max().coerceAtLeast(0.1)
        val (range, ticks) = niceRange(0.0, top, 2)
        val df = source.decimalFormatter
        fun points(list: List<GraphDataPoint>) = list.map { ChartPoint(fraction(it.timestamp.toDouble(), start.toDouble(), end.toDouble()), fraction(it.value, 0.0, range.endInclusive)) }
        return BasalChart(
            profile = points(profile),
            delivered = points(delivered),
            nowX = fraction(now.toDouble(), start.toDouble(), end.toDouble()),
            newTempEndX = 1f,
            newTempY = fraction(rate, 0.0, range.endInclusive),
            newTempRate = source.rateUnits(rate),
            newTempDuration = source.rh.gs(CoreUiStrings.format_mins, duration),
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
