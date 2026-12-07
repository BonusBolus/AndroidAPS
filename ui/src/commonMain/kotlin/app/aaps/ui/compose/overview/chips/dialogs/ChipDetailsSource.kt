package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.configuration.Constants
import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.APSResult
import app.aaps.core.interfaces.aps.CurrentTemp
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.aps.OapsProfile
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.nsclient.ProcessedDeviceStatusData
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.interfaces.utils.DecimalFormatter
import app.aaps.core.ui.CoreUiStrings
import app.aaps.ui.UiStrings
import dev.zacsweers.metro.Inject
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * What the chip detail builders share: where the newest loop result is, and how its numbers are
 * formatted in the user's units. The master reads its own last loop run, a client the master's
 * result from the device status.
 */
@Inject
class ChipDetailsSource(
    private val loop: Loop,
    private val config: Config,
    private val processedDeviceStatusData: ProcessedDeviceStatusData,
    val profileUtil: ProfileUtil,
    val decimalFormatter: DecimalFormatter,
    val rh: TextResolver,
    val dateUtil: DateUtil
) {

    /** Whether this phone is a client: its values come from the master's device status. */
    val isClient: Boolean get() = config.AAPSCLIENT

    /**
     * The newest loop run: what the algorithm suggested ([LoopRunInfo.rt]) and what was really set.
     * The master reads its own last run; a client the master's suggested and enacted result.
     */
    fun loopRun(): LoopRunInfo? {
        val now = dateUtil.now()
        if (config.APS) {
            val lastRun = loop.lastRun ?: return null
            val rt = lastRun.request?.rawData() as? RT ?: return null
            val time = lastRun.lastAPSRun
            val fresh = now - time <= T.mins(Constants.OLD_BG_MINUTES).msecs()
            // After the constraints, as the loop sent it (applyBasalConstraints, applyBolusConstraints)
            val temp = lastRun.constraintsProcessed?.takeIf { it.isTempBasalRequested }
            val tbr = lastRun.tbrSetByPump?.takeIf { !it.queued && (it.success || it.enacted) }
            val smb = lastRun.smbSetByPump?.takeIf { !it.queued && (it.success || it.enacted) }?.bolusDelivered?.takeIf { it > 0.0 }
            return LoopRunInfo(
                rt = rt,
                time = time,
                tempRate = temp?.rate,
                tempDuration = temp?.duration,
                tempSet = fresh && temp != null && tbr != null,
                smbGiven = smb,
                oapsProfile = lastRun.request?.oapsProfile,
                currentTemp = lastRun.request?.currentTemp
            )
        }
        if (config.AAPSCLIENT) {
            val data = processedDeviceStatusData.openAPSData
            val rt = data.suggested ?: return null
            val time = rt.timestamp ?: data.clockSuggested
            val fresh = now - time <= T.mins(Constants.OLD_BG_MINUTES).msecs()
            // The master's enacted result of the same run (it is written a few seconds later)
            val enacted = data.enacted?.takeIf { data.clockEnacted >= time - SAME_RUN_MS }
            val enactedTemp = enacted?.takeIf { it.rate != null && it.duration != null }
            return LoopRunInfo(
                rt = rt,
                time = time,
                tempRate = enactedTemp?.rate ?: rt.rate,
                tempDuration = enactedTemp?.duration ?: rt.duration,
                tempSet = fresh && enactedTemp != null,
                smbGiven = enacted?.units?.takeIf { it > 0.0 },
                oapsProfile = null
            )
        }
        return null
    }

    /** "Loop run 14:05 · 3 min ago". */
    fun runLine(time: Long): DialogLine = DialogLine(rh.gs(UiStrings.chip_details_loop_run, dateUtil.timeString(time), dateUtil.minAgo(rh, time)))

    /** The loop timer of a run at [time]: the next run is expected 5 min later, at the next BG. */
    fun loopTimer(time: Long, now: Long): LoopTimerState =
        LoopTimerState(time, now, rh.gs(UiStrings.chip_details_loop_ran, dateUtil.timeString(time)), dateUtil.timeString(time + T.mins(5).msecs()))

    /** The line of a dialog that has nothing to show yet. */
    fun noDataLine(): DialogLine = DialogLine(rh.gs(UiStrings.chip_details_no_data))

    /** The newest loop result as the algorithm returned it, or null when there is none. */
    fun lastRt(): RT? =
        if (config.APS) loop.lastRun?.request?.rawData() as? RT
        else if (config.AAPSCLIENT) processedDeviceStatusData.openAPSData.suggested
        else null

    /** The newest loop result with its inputs. Only on the master: a client gets the result alone. */
    fun lastRequest(): APSResult? = if (config.APS) loop.lastRun?.request else null

    val isMmol: Boolean get() = profileUtil.units == GlucoseUnit.MMOL

    val bgUnit: String get() = rh.gs(if (isMmol) CoreUiStrings.mmol else CoreUiStrings.mgdl)

    /** A BG (or ISF) in mg/dL in the user's unit. */
    fun bgValue(mgdl: Double): Double = profileUtil.fromMgdlToUnits(mgdl)

    /** A BG in mg/dL in the user's unit, rounded the way it is shown. */
    fun bgRounded(mgdl: Double): Double = if (isMmol) round(bgValue(mgdl), 1) else round(mgdl, 0)

    /** A BG (or ISF) in mg/dL as a plain number in the user's unit: 1 decimal in mmol/L, none in mg/dL. */
    fun bg(mgdl: Double): String = if (isMmol) decimalFormatter.to1Decimal(bgValue(mgdl)) else decimalFormatter.to0Decimal(mgdl)

    /**
     * Two BGs that are compared, e.g. the guard and the low limit. When they differ but look the same when
     * rounded (70 and 70.5), both get one more decimal, so the shown numbers do not contradict the result.
     */
    fun bgPair(a: Double, b: Double): Pair<String, String> {
        if (a == b || bg(a) != bg(b)) return bg(a) to bg(b)
        fun fine(mgdl: Double) = if (isMmol) decimalFormatter.to2Decimal(bgValue(mgdl)) else decimalFormatter.to1Decimal(mgdl)
        return fine(a) to fine(b)
    }

    /** A deviation per 5 min in mg/dL in the user's unit, rounded the way it is shown. */
    fun deviationRounded(mgdl: Double): Double = if (isMmol) round(bgValue(mgdl), 2) else round(mgdl, 1)

    /** A deviation per 5 min in mg/dL as a plain number: 2 decimals in mmol/L, 1 in mg/dL. */
    fun deviation(mgdl: Double): String = if (isMmol) decimalFormatter.to2Decimal(bgValue(mgdl)) else decimalFormatter.to1Decimal(mgdl)

    fun insulinUnits(u: Double): String = rh.gs(InterfacesStrings.format_insulin_units, u)

    fun rateUnits(rate: Double): String = rh.gs(CoreUiStrings.pump_base_basal_rate, rate)

    /** Time labels from [from] to [to] at whole hours before or after [now], every [stepHours] hours. */
    fun timeTicks(from: Long, to: Long, now: Long, stepHours: Int): List<ScaleTick> {
        if (to <= from) return emptyList()
        val hour = 3_600_000L
        val first = ceil((from - now).toDouble() / hour).toInt()
        val last = floor((to - now).toDouble() / hour).toInt()
        return (first..last).filter { it % stepHours == 0 }.map { h ->
            val label = when {
                h == 0 -> rh.gs(UiStrings.chip_details_now_tick)
                h < 0  -> rh.gs(UiStrings.chip_details_hours_ago, -h)
                else   -> rh.gs(UiStrings.chip_details_hours_ahead, h)
            }
            ScaleTick(fraction(now + h * hour.toDouble(), from.toDouble(), to.toDouble()), label)
        }
    }

    /** Value labels at [ticks] of the scale [min]..[max]. */
    fun valueTicks(ticks: List<Double>, min: Double, max: Double, format: (Double) -> String): List<ScaleTick> =
        ticks.map { ScaleTick(fraction(it, min, max), format(it)) }

    companion object {

        /** The enacted result of a client belongs to the suggested one when it is at most this much older. */
        private const val SAME_RUN_MS = 60_000L

        /** Where [value] is on [min]..[max], 0..1. */
        fun fraction(value: Double, min: Double, max: Double): Float =
            if (max <= min) 0.5f else ((value - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()

        fun round(value: Double, digits: Int): Double {
            val scale = 10.0.pow(digits)
            return (value * scale).roundToInt() / scale
        }

        /** A step of 1, 2 or 5 × 10^n, so about [count] steps fit in [span]. */
        fun niceStep(span: Double, count: Int = 3): Double {
            if (span <= 0.0 || !span.isFinite()) return 1.0
            val raw = span / count
            val magnitude = 10.0.pow(floor(log10(raw)))
            val norm = raw / magnitude
            return magnitude * when {
                norm <= 1.0 -> 1.0
                norm <= 2.0 -> 2.0
                norm <= 5.0 -> 5.0
                else        -> 10.0
            }
        }

        /**
         * A range that fits [low]..[high] with a small margin, so the data fills the chart, and its ticks on
         * nice steps inside it. An end at 0 stays at 0 (areas and bars stand on it).
         */
        fun niceRange(low: Double, high: Double, count: Int = 3): Pair<ClosedFloatingPointRange<Double>, List<Double>> {
            val flat = abs(high - low) < 1e-9
            val span = if (flat) maxOf(abs(high), 1.0) else high - low
            val step = niceStep(span, count)
            val pad = span * FIT_MARGIN
            val start = if (low == 0.0) 0.0 else if (flat) low - span / 2 else low - pad
            val end = if (high == 0.0 && !flat) 0.0 else if (flat) high + span / 2 else high + pad
            val first = ceil(start / step - 1e-9) * step + 0.0 // + 0.0 turns -0.0 into 0.0, so no "-0" label
            val ticks = generateSequence(first) { it + step }.takeWhile { it <= end + 1e-9 }.toList()
            return (start..(if (end > start) end else start + step)) to ticks
        }

        /** The margin of [niceRange] at a free end, as a share of the span. */
        private const val FIT_MARGIN = 0.06
    }
}

/**
 * One loop run.
 *
 * @param rt what the algorithm suggested
 * @param time when the loop ran
 * @param tempRate the temp basal after the constraints (master) or as enacted, else suggested (client), U/h
 * @param tempDuration its duration in minutes; rate 0 and duration 0 is a cancel
 * @param tempSet true only when that temp was really set on the pump in this run and the run is not old
 * @param smbGiven the SMB really given in this run in U, null when none
 * @param oapsProfile the algorithm's inputs (master only)
 * @param currentTemp the temp that ran when the loop ran: rate in U/h, duration = minutes left, 0 for none (master only)
 */
data class LoopRunInfo(
    val rt: RT,
    val time: Long,
    val tempRate: Double?,
    val tempDuration: Int?,
    val tempSet: Boolean,
    val smbGiven: Double?,
    val oapsProfile: OapsProfile?,
    val currentTemp: CurrentTemp? = null
) {

    val cancel: Boolean get() = tempRate == 0.0 && tempDuration == 0
}
