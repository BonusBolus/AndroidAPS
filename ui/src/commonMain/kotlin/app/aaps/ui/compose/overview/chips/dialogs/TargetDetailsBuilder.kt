package app.aaps.ui.compose.overview.chips.dialogs

import app.aaps.core.data.model.TT
import app.aaps.core.data.time.T
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.APSResult
import app.aaps.core.interfaces.aps.RT
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.objects.extensions.target
import app.aaps.core.ui.CoreUiStrings
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.toDescription
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.fraction
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.niceRange
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import dev.zacsweers.metro.Inject
import kotlin.math.max
import kotlin.math.min

/**
 * Builds the target dialog. The sum is shown only when the algorithm says it changed the target
 * (`sensitivity_raises_target` / `resistance_lowers_target`, no temp target), with the numbers it used.
 */
@Inject
class TargetDetailsBuilder(
    private val persistenceLayer: PersistenceLayer,
    private val profileFunction: ProfileFunction,
    private val dateUtil: DateUtil,
    private val source: ChipDetailsSource
) {

    suspend fun build(): TargetDetailsUiState {
        val rh = source.rh
        val pu = source.profileUtil
        val now = dateUtil.now()
        val rt = source.lastRt()
        val details = rt?.details
        val tempTarget = persistenceLayer.getTemporaryTargetActiveAt(now)
        val run = source.loopRun()
        // The temp target of the run, not of now: with one the run used it as is and never moved it
        val runTempTarget = run?.let { persistenceLayer.getTemporaryTargetActiveAt(it.time) }
        val profile = profileFunction.getProfile()
        val lines = buildList {
            // profileTargetBG is the middle of min_bg and max_bg of the run: the temp target when one ran
            val before = details?.profileTargetBG
            when {
                before != null ->
                    add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(UiStrings.chip_details_target_before_autosens), pu.fromMgdlToStringWithUnits(before))))
                tempTarget != null ->
                    add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(CoreUiStrings.temp_target_management), pu.fromMgdlToStringWithUnits(tempTarget.target()))))
                profile != null ->
                    add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(UiStrings.chip_details_profile_target), pu.fromMgdlToStringWithUnits(profile.getTargetMgdl()))))
            }
            rt?.targetBG?.let { add(DialogLine(rh.gs(InterfacesStrings.confirmation_line, rh.gs(UiStrings.chip_details_algorithm_target), pu.fromMgdlToStringWithUnits(it)), LineEmphasis.VALUE)) }
            // The run time: a temp target set or ended after the run is not in "Target in algorithm" yet
            run?.let { add(source.runLine(it.time)) }
            if (run != null && runTempTarget?.id != tempTarget?.id)
                add(DialogLine(rh.gs(if (runTempTarget == null) UiStrings.chip_details_tt_not_in_run else UiStrings.chip_details_tt_changed_after_run)))
            if (isEmpty()) add(source.noDataLine())
        }
        // The ratio of the target sum is autosens_data.ratio. A client has only the result: there it is the
        // sensitivity ratio, the same number when no temp target is set (and then only the sum can apply).
        val ratio = (source.lastRequest()?.autosensResult?.ratio ?: rt?.sensitivityRatio)
        val from = details?.profileTargetBG
        val to = details?.adjustedTargetBG
        val adjustment =
            if (details?.targetAdjusted == true && from != null && to != null && ratio != null && ratio > 0.0)
                adjustment(from, to, ratio, details.thresholdMinBg, details.maxBg)
            else null
        // The running temp target in a box, with its name (the reason it was set)
        val box = tempTarget?.let { tt ->
            StateBoxState(
                title = rh.gs(UiStrings.chip_details_tt_active, tt.reason.toDescription()?.let { rh.gs(it) } ?: tt.reason.text),
                reason = rh.gs(UiStrings.chip_details_tt_until, pu.fromMgdlToStringWithUnits(tt.target()), dateUtil.timeString(tt.timestamp + tt.duration)),
                tone = StateTone.NEUTRAL
            )
        }
        return TargetDetailsUiState(
            lines = lines,
            adjustment = adjustment,
            tempTarget = box,
            tempTargetReason = tempTarget?.reason,
            history = history(now)
        )
    }

    /**
     * The target sum, and the range ([minBgMgdl] … [maxBgMgdl]) the run used after it. min_bg and max_bg move by the same sum,
     * without the floor of 80, and feed the low threshold and the max BG checks.
     */
    internal fun adjustment(fromMgdl: Double, toMgdl: Double, ratio: Double, minBgMgdl: Double? = null, maxBgMgdl: Double? = null): TargetAdjustment {
        val df = source.decimalFormatter
        val bgRange = if (minBgMgdl != null && maxBgMgdl != null && maxBgMgdl >= minBgMgdl) minBgMgdl to maxBgMgdl else null
        val low = minOf(FLOOR_MGDL, fromMgdl, toMgdl, bgRange?.first ?: toMgdl) - MARGIN_MGDL
        val high = maxOf(FLOOR_MGDL, fromMgdl, toMgdl, bgRange?.second ?: toMgdl) + MARGIN_MGDL
        val (range, ticks) = niceRange(source.bgValue(low), source.bgValue(high), 4)
        val lo = range.start
        val hi = range.endInclusive
        val ratioText = df.to2Decimal(ratio)
        // The sum before the floor, as determine_basal makes it: round( ( target − 60 ) ÷ ratio ) + 60
        val raw = round((fromMgdl - FIXED_MGDL) / ratio, 0) + FIXED_MGDL
        val floored = raw < FLOOR_MGDL && toMgdl == FLOOR_MGDL
        // The sum with the numbers as they are shown. "≈" only when rounding makes it differ.
        val fixed = source.bgRounded(FIXED_MGDL)
        val shown = (source.bgRounded(fromMgdl) - fixed) / round(ratio, 2) + fixed
        val algorithmTarget = source.bg(toMgdl)
        val rawText = source.bg(raw)
        val shownText = if (source.isMmol) df.to1Decimal(shown) else df.to0Decimal(shown)
        return TargetAdjustment(
            bgUnit = source.bgUnit,
            profilePosition = fraction(source.bgValue(fromMgdl), lo, hi),
            algorithmPosition = fraction(source.bgValue(toMgdl), lo, hi),
            floorPosition = fraction(source.bgValue(FLOOR_MGDL), lo, hi),
            ticks = source.valueTicks(ticks, lo, hi) { if (source.isMmol) df.to1Decimal(it) else df.to0Decimal(it) },
            profileTarget = source.bg(fromMgdl),
            algorithmTarget = algorithmTarget,
            floorTarget = source.bg(FLOOR_MGDL),
            fixed = source.bg(FIXED_MGDL),
            ratio = ratioText,
            sumTarget = rawText,
            floored = floored,
            approx = shownText != (if (floored) rawText else algorithmTarget),
            rangeStart = bgRange?.let { fraction(source.bgValue(it.first), lo, hi) },
            rangeEnd = bgRange?.let { fraction(source.bgValue(it.second), lo, hi) },
            minBg = bgRange?.let { source.bg(it.first) }.orEmpty(),
            maxBg = bgRange?.let { source.bg(it.second) }.orEmpty()
        )
    }

    /** Profile target and target in the algorithm of the stored loop results of the last 24 h. */
    private suspend fun history(now: Long): TargetHistory? {
        val start = now - T.hours(24).msecs()
        // A temp target that started before the window is not in the "from time" list
        val tempTargets = (listOfNotNull(persistenceLayer.getTemporaryTargetActiveAt(start)) + persistenceLayer.getTemporaryTargetDataFromTime(start, true))
            .filter { it.isValid }.distinctBy { it.id }
        return history(persistenceLayer.getApsResults(start, now), now, tempTargets)
    }

    internal fun history(results: List<APSResult>, now: Long, tempTargets: List<TT> = emptyList()): TargetHistory? {
        val start = now - T.hours(24).msecs()
        val sorted = results.sortedBy { it.date }
        fun tempTargetAt(time: Long): TT? = tempTargets.lastOrNull { time >= it.timestamp && time < it.timestamp + it.duration }
        // Both lines run through a temp target, as the target line of the main graph: a jump is a vertical line.
        // The temp target itself is drawn on top of them in its own colour.
        val all = sorted.filter { it.targetBG > 0.0 }
        if (all.size < 2) return null
        val algorithm = all.map { it.date to it.targetBG }
        val profile = sorted.mapNotNull { r -> (r.rawData() as? RT)?.details?.profileTargetBG?.let { r.date to it } }
        val tempParts = all.mapNotNull { r -> tempTargetAt(r.date)?.let { it to (r.date to r.targetBG) } }
            .groupBy({ it.first }, { it.second })
        // The range is made from the targets only; the floor line is left out when it is outside it
        val values = all.map { it.targetBG } + profile.map { it.second }
        val (range, ticks) = niceRange(source.bgValue(values.min()), source.bgValue(values.max()), 3)
        val lo = range.start
        val hi = range.endInclusive
        val df = source.decimalFormatter
        val floor = source.bgValue(FLOOR_MGDL)
        fun point(t: Long, v: Double) = ChartPoint(fraction(t.toDouble(), start.toDouble(), now.toDouble()), fraction(source.bgValue(v), lo, hi))
        /** A step line: each value holds until the next one, a change is a vertical step. One line, also across a time without loop runs. */
        fun steps(list: List<Pair<Long, Double>>): List<List<ChartPoint>> {
            val points = mutableListOf<ChartPoint>()
            var last: Pair<Long, Double>? = null
            list.forEach { (t, v) ->
                val before = last
                // The corner 1 s before the change (less than a pixel, more than Float precision): Vico keeps one point per x, so a corner at the same x is lost and a
                // long gap (a temp target that was cancelled) is drawn as a diagonal
                if (before != null && v != before.second) points.add(point(t - STEP_CORNER_MS, before.second))
                points.add(point(t, v))
                last = t to v
            }
            return if (points.isEmpty()) emptyList() else listOf(points)
        }
        val nowTempTarget = tempTargetAt(all.last().date)
        return TargetHistory(
            bgUnit = source.bgUnit,
            profileTarget = profile.lastOrNull()?.let { source.bg(it.second) }.orEmpty(),
            currentTarget = source.bg(all.last().targetBG),
            floorTarget = source.bg(FLOOR_MGDL),
            currentReason = nowTempTarget?.reason,
            profile = steps(profile),
            algorithm = steps(algorithm),
            // The colour covers the whole temp target, not only its loop runs: from its start (or the window start) to its end (or now)
            tempTargets = tempParts.flatMap { (tt, list) ->
                val full = listOf(max(tt.timestamp, start) to list.first().second) + list + (min(tt.timestamp + tt.duration, now) to list.last().second)
                steps(full.distinctBy { it.first }).map { TempTargetPart(it, tt.reason) }
            },
            floorY = if (floor in lo..hi) fraction(floor, lo, hi) else null,
            xTicks = source.timeTicks(start, now, now, 12),
            yTicks = source.valueTicks(ticks, lo, hi) { if (source.isMmol) df.to1Decimal(it) else df.to0Decimal(it) }
        )
    }

    companion object {

        /** determine_basal: `( target − 60 ) ÷ ratio + 60`, not below 80 mg/dL. */
        const val FIXED_MGDL = 60.0
        const val FLOOR_MGDL = 80.0
        private const val MARGIN_MGDL = 10.0

        /** How long before a change the corner of a step is drawn. */
        private const val STEP_CORNER_MS = 1_000L
    }
}
