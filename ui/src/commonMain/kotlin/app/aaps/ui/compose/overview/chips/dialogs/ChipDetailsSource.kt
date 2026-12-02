package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.APSResult
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.nsclient.ProcessedDeviceStatusData
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.resources.TextResolver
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
    val rh: TextResolver
) {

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

        /** A range around [low]..[high] that starts and ends on a nice step, and its ticks. */
        fun niceRange(low: Double, high: Double, count: Int = 3): Pair<ClosedFloatingPointRange<Double>, List<Double>> {
            val span = if (abs(high - low) < 1e-9) maxOf(abs(high), 1.0) else high - low
            val step = niceStep(span, count)
            val start = floor(low / step) * step
            val end = ceil(high / step) * step
            val ticks = generateSequence(start) { it + step }.takeWhile { it <= end + step / 2 }.toList()
            return (start..(if (end > start) end else start + step)) to ticks
        }
    }
}
