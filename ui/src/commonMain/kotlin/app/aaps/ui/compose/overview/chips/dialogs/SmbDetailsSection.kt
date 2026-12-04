package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.foundation.clickable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.createColumnLine

/** Alpha of the part of the guard line below the low limit. */
private const val LOW_SHADE_ALPHA = 0.2f

/** What the SMB part of the SMB dialog shows. All values are display-ready. */
@Immutable
data class SmbDetailsUiState(
    /** Loop run time, "SMB given: 0.30 U" or why none was given. Shown by the dialog with its own top lines. */
    val lines: List<DialogLine>,
    /** The SMB interval of this run. Shown by the dialog under [lines]. */
    val wait: SmbWait = SmbWait(""),
    /** Allowed, blocked, off or not reached, and why. */
    val state: StateBoxState? = null,
    /** The predictions of this run, the same chart as in the temp basal dialog. */
    val prediction: PredictionChart? = null,
    /** The low BG guard: allowed or blocked. Null when the run did not store it. */
    val guard: SmbGuard? = null,
    /** The lowest predicted values on one line, with the guard. Null when the run did not store them. */
    val guardBar: SmbGuardBar? = null,
    /** What the guard is made of, shown when the guard value is tapped. Null when not known. */
    val mix: SmbGuardMix? = null,
    /** How the low limit is made, shown when the low value is tapped. Null when not known. */
    val lowSource: SmbLowSource? = null,
    /** The insulin needed, as in the temp basal dialog. */
    val needed: TbrNeeded? = null,
    /** From the insulin needed to the SMB. Null when the insulin needed is not known. */
    val chain: SmbChain? = null,
    /** IOB, the SMB and max IOB. Null when not known. */
    val iobRoom: SmbIobRoom? = null,
    /** The SMBs of the last hour, also when there were none. */
    val timeline: SmbTimeline? = null,
    /** "With this SMB: temp basal 0.00 U/h · 30 min". Empty when no SMB was given or no temp set. */
    val tempLine: String = "",
    /** The reason the algorithm gave, when the run has no details. */
    val reason: String = ""
)

/**
 * minGuardBG against the low threshold. Plain numbers in the BG unit. [checked] is false when SMB was
 * already off by the settings or conditions: then the algorithm did not use the guard in this run.
 */
@Immutable
data class SmbGuard(val guardBg: String, val low: String, val allowed: Boolean, val checked: Boolean = true)

/** The lowest value of one prediction on the guard line. [position] is 0..1 of the line. */
@Immutable
data class GuardBarMark(val position: Float, val value: String, val curve: PredictionCurve, val partOfGuard: Boolean)

/**
 * The lowest predicted values (ZT, IOB, UAM, COB) on one BG line, with the low limit and the guard (minGuardBG).
 * Plain numbers in the BG unit; positions 0..1 of the line.
 */
@Immutable
data class SmbGuardBar(
    val points: List<GuardBarMark>,
    val lowFraction: Float,
    val low: String,
    val guardFraction: Float,
    val guard: String,
    /** True when the guard is at or above the low limit. */
    val allowed: Boolean,
    /** "43% of carbs left", or empty when the guard does not blend COB and UAM. */
    val carbsLeft: String = "",
    /** "UAM 57%": the rest, the UAM part. */
    val rest: String = "",
    /** The share of carbs left, 0..1, for the bar of COB and UAM. Null when the guard does not blend them. */
    val carbsFraction: Float? = null
)

/**
 * minGuardBG from the lowest values: `carbs left × COB ↓ + rest × UAM ↓ ≈ guard`, or one line alone.
 * Plain numbers in the BG unit; the shares as percent, e.g. "43%".
 */
@Immutable
data class SmbGuardMix(
    val parts: List<Pair<PredictionCurve, String>>,
    val carbsShare: String? = null,
    val restShare: String? = null,
    val guard: String,
    /** No carbs and UAM off: the IOB line is the guard. */
    val iobOnly: Boolean = false,
    /** No carbs and UAM on: the UAM line is the guard. */
    val uamOnly: Boolean = false,
    /** ZT is on the guard line but not part of the guard. */
    val ztNote: Boolean = false
)

/** `min BG − 0.5 × ( min BG − 40 ) = x`, then `max( x , LGS ) = low` when the LGS setting is set. Plain numbers in the BG unit. */
@Immutable
data class SmbLowSource(val minBg: String, val floor: String, val fromMinBg: String, val lgs: String?, val result: String)

/**
 * The SMB interval. [relevant] is false when it did not hold the SMB back: a red bar, "not relevant". [elapsed] is
 * 0..1 of the wait at this loop run; [lastBolus] is empty when the time of the last bolus is not known. [now] is
 * what the interval does in this run, shown in the popup of the title.
 */
@Immutable
data class SmbWait(
    val title: String,
    val elapsed: Float = 0f,
    val lastBolus: String = "",
    val smbFrom: String = "",
    val relevant: Boolean = true,
    val now: String = ""
)

/**
 * `needed ÷ 2 = half`, `min( half , max SMB )`, then down to the pump step. Plain numbers in U; a value is
 * empty when that step did not run. All bars share one scale with 0 on it ([zeroFraction]); each bar goes from 0
 * to its own fraction, below 0 to the left.
 */
@Immutable
data class SmbChain(
    val state: SmbState,
    val needed: String,
    /** True when needed is 0 or less: nothing for an SMB. */
    val negative: Boolean = false,
    val half: String = "",
    val maxSmb: String = "",
    /** min(half, max SMB), before rounding to the pump step. */
    val limited: String = "",
    /** True when max SMB cut the half. */
    val cut: Boolean = false,
    val steps: String = "",
    val step: String = "",
    /** The micro bolus the algorithm asked for. */
    val smb: String = "",
    /** The minutes of basal of max SMB, e.g. "30". */
    val minutes: String = "",
    /** The current basal of the algorithm in U/h, e.g. "0.60". Empty on a client: then the max SMB sum is not shown. */
    val currentBasal: String = "",
    /** True when the UAM minutes were used (IOB > COB ÷ IC). */
    val uamMinutes: Boolean = false,
    /** True when rounding makes the shown numbers not give the next value exactly: "≈". */
    val approx: Boolean = false,
    /** True when an SMB was really given in this run: only then are the bars blue. */
    val given: Boolean = false,
    val zeroFraction: Float = 0f,
    val neededFraction: Float = 1f,
    val halfFraction: Float = 0f,
    /** Where max SMB is, 0..1. Null when it is not known or outside the scale. */
    val maxFraction: Float? = null,
    val limitedFraction: Float = 0f,
    val smbFraction: Float = 0f
)

/**
 * IOB against max IOB, as two bars. Bar 1 ([zero], [iobEnd], [maxIob]): IOB and the room left. Bar 2, zoomed in on
 * the room: from IOB on (0), the SMB ([smbEnd]), the insulin needed ([neededEnd]) and the room ([roomEnd]). Fractions 0..1.
 */
@Immutable
data class SmbIobRoom(
    val zero: Float = 0f,
    val iobEnd: Float,
    val maxIob: Float,
    val smbEnd: Float,
    /** End of the insulin needed. Null when none is needed. */
    val neededEnd: Float? = null,
    /** Where the insulin needed may go to: max IOB − IOB. More than max IOB when IOB is below 0. */
    val roomEnd: Float,
    /** True when an SMB was really given: only then is the SMB part blue. */
    val given: Boolean = false,
    /** "IOB below 0: 0.60 U more room", empty when IOB is not below 0. */
    val negativeRoom: String = "",
    /** "room 2.08 U". */
    val room: String,
    /** Screen reader text. */
    val description: String,
    /** The legend under the bar: "IOB 0.92 U", "+ SMB 0.30 U" (empty without an SMB), "Needed 0.86 U", "max 3.00 U". */
    val iob: String = "",
    val smb: String = "",
    val needed: String = "",
    val max: String = "",
    /** True when max IOB cut the insulin needed. */
    val cut: Boolean = false
)

/** SMBs of the last hour as thin columns: x and height 0..1, and the time labels. [empty] when there were none. */
@Immutable
data class SmbTimeline(val points: List<ChartPoint>, val xTicks: List<ScaleTick>, val yTicks: List<ScaleTick>, val description: String, val empty: Boolean = false)

/**
 * The SMB details under the top part of the SMB dialog: the state, the predictions, the guard, the insulin
 * needed, the way to the SMB, max IOB and the SMBs of the last hour. Its [SmbDetailsUiState.lines] and
 * [SmbDetailsUiState.wait] are shown by the dialog in its top part.
 */
@Composable
fun SmbDetailsSection(state: SmbDetailsUiState) {
    val insulin = smbColor()
    var info by remember { mutableStateOf<PredictionInfo?>(null) }
    var showMix by remember { mutableStateOf(false) }
    var showLow by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge)) {
        // What the loop did and why, before the details
        state.state?.let { StateBox(it) }
        state.prediction?.let { PredictionSection(it, onInfo = { kind -> info = kind }) }
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            HorizontalDivider()
            state.guard?.let {
                GuardRow(
                    guardBg = it.guardBg,
                    low = it.low,
                    allowed = it.allowed,
                    result = stringResource(
                        when {
                            !it.checked -> UiStrings.chip_details_guard_not_checked
                            it.allowed  -> UiStrings.chip_details_smb_allowed
                            else        -> UiStrings.chip_details_smb_blocked
                        }
                    ),
                    checked = it.checked,
                    onGuardClick = if (state.mix != null) ({ showMix = true }) else null,
                    onLowClick = if (state.lowSource != null) ({ showLow = true }) else null
                )
            }
            state.guardBar?.let { GuardBar(it) }
            state.needed?.let { NeededCard(it) }
        }
        state.chain?.let { SmbFunnel(it) }
        state.iobRoom?.let { IobRoomBars(it) }
        state.timeline?.let { timeline ->
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                SectionHeader(stringResource(UiStrings.chip_details_last_smbs), insulin, unit = stringResource(CoreUiStrings.insulin_unit_shortname))
                // One thin column per SMB at its amount, in the column style of the overview
                val columns = remember(insulin) { createColumnLine(insulin) }
                DetailsChart(
                    series = listOf(ChartSeries(timeline.points, columns)),
                    xTicks = timeline.xTicks,
                    yTicks = timeline.yTicks,
                    description = timeline.description
                )
                if (timeline.empty) EquationNote(stringResource(UiStrings.chip_details_no_smb_last_hour))
            }
        }
        if (state.tempLine.isNotEmpty()) EquationNote(state.tempLine)
        if (state.reason.isNotEmpty()) ReasonBox(state.reason)
    }
    info?.let { PredictionInfoDialog(it, state.prediction?.naive, onDismiss = { info = null }) }
    state.mix?.let { if (showMix) GuardMixDialog(it, onDismiss = { showMix = false }) }
    state.lowSource?.let { if (showLow) LowSourceDialog(it, onDismiss = { showLow = false }) }
}

/** `carbs left × COB ↓ + rest × UAM ↓ ≈ guard`, or the one line that is the guard. Opened from the guard value. */
@Composable
private fun GuardMixDialog(mix: SmbGuardMix, onDismiss: () -> Unit) {
    InfoDialog(stringResource(UiStrings.chip_details_guard_how), onDismiss) {
        EquationNote(stringResource(UiStrings.chip_details_guard_note))
        EquationBox {
            EquationRow(compact = true) {
                val shares = listOf(mix.carbsShare to UiStrings.chip_details_carbs_left_label, mix.restShare to UiStrings.chip_details_rest_label)
                mix.parts.forEachIndexed { i, (curve, value) ->
                    if (i > 0) EquationOp(Op.PLUS)
                    shares.getOrNull(i)?.let { (share, label) ->
                        share?.let {
                            EquationTerm(it, stringResource(label))
                            EquationOp(Op.TIMES)
                        }
                    }
                    EquationTerm(value, stringResource(UiStrings.chip_details_marker_lowest_name, guardCurveName(curve)), guardCurveColor(curve))
                }
                EquationOp(if (mix.parts.size > 1) Op.APPROX else Op.EQUALS)
                EquationTerm(mix.guard, stringResource(UiStrings.chip_details_guard_label), result = true)
            }
            if (mix.iobOnly) EquationNote(stringResource(UiStrings.chip_details_guard_is_iob))
            if (mix.uamOnly) EquationNote(stringResource(UiStrings.chip_details_guard_is_uam))
            if (mix.ztNote) EquationNote(stringResource(UiStrings.chip_details_zt_not_guard))
        }
    }
}

/** `min BG − 0.5 × ( min BG − 40 ) = x`, then `max( x , LGS ) = low`. Opened from the low value. */
@Composable
internal fun LowSourceDialog(low: SmbLowSource, onDismiss: () -> Unit) {
    val limit = MaterialTheme.colorScheme.error
    val target = AapsTheme.elementColors.tempTarget
    InfoDialog(stringResource(UiStrings.chip_details_low_how), onDismiss) {
        EquationBox {
            EquationRow(compact = true) {
                EquationTerm(low.minBg, stringResource(UiStrings.chip_details_min_bg), target)
                EquationOp(Op.MINUS)
                EquationOp(Op.HALF_TIMES_OPEN)
                EquationTerm(low.minBg, stringResource(UiStrings.chip_details_min_bg), target)
                EquationOp(Op.MINUS)
                EquationTerm(low.floor, "")
                EquationOp(Op.CLOSE)
                EquationOp(Op.EQUALS)
                EquationTerm(low.fromMinBg, stringResource(UiStrings.chip_details_low_label), limit, result = low.lgs == null)
            }
            low.lgs?.let { lgs ->
                EquationRow(compact = true) {
                    EquationOp(Op.MAX_OPEN)
                    EquationTerm(low.fromMinBg, stringResource(UiStrings.chip_details_low_label), limit)
                    EquationOp(Op.COMMA)
                    EquationTerm(lgs, stringResource(UiStrings.chip_details_lgs_threshold), limit)
                    EquationOp(Op.CLOSE)
                    EquationOp(Op.EQUALS)
                    EquationTerm(low.result, stringResource(UiStrings.chip_details_low_label), limit, result = true)
                }
            }
            EquationNote(stringResource(UiStrings.chip_details_low_note))
        }
    }
}

/**
 * The SMB interval: the wait from the last bolus to the time the SMB may go, and where this run is in it. When it
 * did not hold the SMB back the bar is red, as the bars of a blocked SMB: not relevant now. A tap on the title
 * explains the interval and what it does in this run.
 */
@Composable
internal fun SmbWaitBar(wait: SmbWait) {
    val insulin = smbColor()
    val stop = MaterialTheme.colorScheme.error
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    var open by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        Text(
            text = wait.title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = quiet,
            textDecoration = TextDecoration.Underline,
            modifier = Modifier.clickable(role = Role.Button, onClickLabel = stringResource(UiStrings.chip_details_what_is, wait.title), onClick = { open = true })
        )
        when {
            !wait.relevant              -> BarTrack(segments = listOf(TrackSegment(0f, 1f, stop, style = SegmentStyle.BLOCKED)))
            wait.lastBolus.isNotEmpty() -> {
                BarTrack(
                    segments = listOf(TrackSegment(0f, wait.elapsed, insulin), TrackSegment(wait.elapsed, 1f, insulin, style = SegmentStyle.LIGHT)),
                    moreMarkers = listOf(BarMarker(wait.elapsed, MaterialTheme.colorScheme.onSurface, dashed = false))
                )
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(wait.lastBolus, style = MaterialTheme.typography.labelSmall, color = quiet, modifier = Modifier.weight(1f))
                    Text(wait.smbFrom, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = insulin, textAlign = TextAlign.End)
                }
                EquationNote(stringResource(UiStrings.chip_details_smb_next_run))
            }
        }
    }
    if (open) InfoDialog(wait.title, onDismiss = { open = false }) {
        Text(stringResource(UiStrings.chip_details_smb_wait_info), style = MaterialTheme.typography.bodyMedium)
        if (wait.now.isNotEmpty()) Text(wait.now, style = MaterialTheme.typography.bodyMedium, color = if (wait.relevant) MaterialTheme.colorScheme.onSurface else stop)
    }
}

/** IOB against max IOB: IOB and the room left, then zoomed in on the room: the SMB and the insulin needed. */
@Composable
private fun IobRoomBars(room: SmbIobRoom) {
    val iob = iobColor()
    val stop = MaterialTheme.colorScheme.error
    val limit = limitColor()
    val quiet = MaterialTheme.colorScheme.outline
    // An SMB is blue only when it was given; the insulin needed is not given: red dashed
    val smbFill = if (room.given) smbColor() else quiet
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small), modifier = Modifier.semantics { contentDescription = room.description }) {
        SectionHeader(stringResource(UiStrings.chip_details_max_iob), limit, value = room.room)
        // IOB and the room left up to max IOB
        BarRow(
            label = stringResource(CoreUiStrings.iob),
            value = room.max,
            segments = listOf(
                TrackSegment(minOf(room.zero, room.iobEnd), maxOf(room.zero, room.iobEnd), iob),
                TrackSegment(maxOf(room.zero, room.iobEnd), room.maxIob, quiet, style = SegmentStyle.LIGHT)
            ),
            markerFraction = room.maxIob,
            markerColor = limit,
            moreMarkers = if (room.zero > 0f) listOf(BarMarker(room.zero, MaterialTheme.colorScheme.onSurface, dashed = false)) else emptyList()
        )
        // Zoomed in on the room: from IOB on, the SMB and the insulin needed
        BarRow(
            label = stringResource(UiStrings.chip_details_room_label),
            value = room.room,
            segments = buildList {
                add(TrackSegment(0f, room.smbEnd, smbFill))
                room.neededEnd?.let { end ->
                    if (end > room.smbEnd) add(TrackSegment(room.smbEnd, minOf(end, room.roomEnd), stop, outline = true))
                    if (room.cut) add(TrackSegment(room.roomEnd, end, stop, style = SegmentStyle.BLOCKED))
                }
            },
            markerFraction = room.roomEnd,
            markerColor = limit
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            LegendItem(room.iob, iob)
            if (room.smb.isNotEmpty()) LegendItem(room.smb, smbFill)
            if (room.needed.isNotEmpty()) LegendItem(room.needed, stop, SwatchStyle.DASHED_BOX)
            if (room.cut) LegendItem(stringResource(UiStrings.chip_details_cut_by_limit), stop)
            LegendItem(room.max, limit, SwatchStyle.DASHED_LINE)
        }
        if (room.negativeRoom.isNotEmpty()) EquationNote(room.negativeRoom)
    }
}

/**
 * From the insulin needed to the SMB as four bars on one scale, with a zero line through all of them: needed, half
 * (50 %), min(half, max SMB) and the SMB. The dashed max SMB line is drawn only when max SMB is inside the scale.
 * Blue only when the SMB was given. Not given: red dashed boxes. Blocked: the last three bars glow red.
 */
@Composable
private fun SmbFunnel(chain: SmbChain) {
    val insulin = smbColor()
    val limit = limitColor()
    val stop = MaterialTheme.colorScheme.error
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val none = stringResource(UiStrings.chip_details_none_value)
    val ran = chain.state == SmbState.ALLOWED && !chain.negative
    val zero = chain.zeroFraction
    var showMax by remember { mutableStateOf(false) }
    val title = when {
        chain.given                      -> insulin
        chain.state == SmbState.ALLOWED -> AapsTheme.generalColors.bgInRange
        chain.state == SmbState.BLOCKED -> stop
        else                             -> quiet
    }
    /** A bar from 0 to [end]: blue when the SMB was given ([light] for a step on the way), else red dashed. */
    fun bar(end: Float, light: Boolean = false) = TrackSegment(
        minOf(zero, end), maxOf(zero, end),
        if (chain.given) insulin else stop,
        style = if (!chain.given) SegmentStyle.CUT else if (light) SegmentStyle.LIGHT else SegmentStyle.SOLID
    )
    /** The segments of one of the last three bars. */
    fun rest(vararg parts: TrackSegment): List<TrackSegment> = when {
        ran                              -> parts.toList()
        chain.state == SmbState.BLOCKED -> listOf(TrackSegment(0f, 1f, stop, style = SegmentStyle.BLOCKED))
        else                             -> emptyList()
    }
    val zeroLine = listOf(BarMarker(zero, MaterialTheme.colorScheme.onSurface, dashed = false))
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        SectionHeader(stringResource(UiStrings.chip_details_needed_to_smb), title, unit = stringResource(CoreUiStrings.insulin_unit_shortname))
        StackedBarRows(chain.maxFraction, limit) {
            BarRow(
                label = stringResource(UiStrings.chip_details_needed),
                value = chain.needed,
                // Always drawn: blue when given, red dashed when not (also below 0)
                segments = listOf(bar(chain.neededFraction, light = true)),
                moreMarkers = zeroLine,
                valueColor = if (chain.given) insulin else stop
            )
            BarRow(
                label = stringResource(UiStrings.chip_details_half),
                value = chain.half.ifEmpty { none },
                segments = rest(bar(chain.halfFraction, light = true)),
                moreMarkers = zeroLine
            )
            // A tap on "Max SMB" shows how max SMB is made
            BarRow(
                label = stringResource(UiStrings.chip_details_max_smb),
                value = chain.limited.ifEmpty { none },
                segments = rest(
                    bar(chain.limitedFraction, light = true),
                    // The part of half that max SMB cut off: needed, not given
                    *listOfNotNull(TrackSegment(chain.limitedFraction, chain.halfFraction, stop, style = SegmentStyle.CUT).takeIf { chain.cut }).toTypedArray()
                ),
                moreMarkers = zeroLine,
                onLabelClick = if (chain.maxSmb.isNotEmpty()) ({ showMax = true }) else null,
                onLabelClickLabel = stringResource(UiStrings.chip_details_max_smb_how)
            )
            BarRow(
                label = stringResource(CoreUiStrings.smb_shortname),
                // Rounded down to the pump step: say so when that made it smaller
                value = chain.smb.ifEmpty { none }.let { if (ran && chain.smb != chain.limited) stringResource(UiStrings.chip_details_rounded_down, it) else it },
                segments = rest(bar(chain.smbFraction)),
                moreMarkers = zeroLine,
                valueBold = ran,
                valueColor = if (chain.given) insulin else stop
            )
        }
        if (chain.negative) EquationNote(stringResource(UiStrings.chip_details_needed_below_zero))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            if (chain.given) LegendItem(stringResource(UiStrings.chip_details_given_label), insulin)
            else LegendItem(stringResource(UiStrings.chip_details_not_given_label), stop, SwatchStyle.DASHED_BOX)
            if (chain.state == SmbState.BLOCKED) LegendItem(stringResource(UiStrings.chip_details_smb_blocked), stop, SwatchStyle.LIGHT_BOX)
            if (chain.maxSmb.isNotEmpty() && chain.maxFraction != null) LegendItem(stringResource(UiStrings.chip_details_max, chain.maxSmb), limit, SwatchStyle.DASHED_LINE)
        }
    }
    if (showMax) MaxSmbDialog(chain, onDismiss = { showMax = false })
}

/** `round( minutes × basal ÷ 60 , 1 ) = max SMB`, with the notes on max SMB. Opened from "Max SMB". */
@Composable
private fun MaxSmbDialog(chain: SmbChain, onDismiss: () -> Unit) {
    InfoDialog(stringResource(UiStrings.chip_details_max_smb), onDismiss) {
        EquationBox {
            // The basal is the algorithm's input: known on the master only
            if (chain.currentBasal.isNotEmpty()) {
                EquationRow(compact = true) {
                    EquationOp(Op.ROUND_OPEN)
                    EquationTerm(chain.minutes, stringResource(UiStrings.chip_details_minutes_label))
                    EquationOp(Op.TIMES)
                    EquationTerm(chain.currentBasal, stringResource(CoreUiStrings.basal))
                    EquationOp(Op.DIVIDE_60_ROUND_1)
                    EquationOp(Op.EQUALS)
                    EquationTerm(chain.maxSmb, stringResource(UiStrings.chip_details_max_smb), result = true, limit = true)
                }
            }
            if (chain.uamMinutes) EquationNote(stringResource(UiStrings.chip_details_uam_minutes))
            if (chain.steps.isNotEmpty() && chain.step.isNotEmpty()) EquationNote(stringResource(UiStrings.chip_details_smb_steps_note, chain.steps, chain.step))
            EquationNote(stringResource(UiStrings.chip_details_smb_not_max_basal))
        }
    }
}

@Composable
private fun guardCurveColor(curve: PredictionCurve): Color = when (curve) {
    PredictionCurve.IOB -> AapsTheme.generalColors.iobPrediction
    PredictionCurve.ZT  -> AapsTheme.generalColors.ztPrediction
    PredictionCurve.COB -> AapsTheme.generalColors.cobPrediction
    PredictionCurve.UAM -> AapsTheme.generalColors.uamPrediction
}

@Composable
internal fun guardCurveName(curve: PredictionCurve): String = when (curve) {
    PredictionCurve.IOB -> stringResource(CoreUiStrings.iob)
    PredictionCurve.ZT  -> stringResource(UiStrings.chip_details_zt_prediction)
    PredictionCurve.COB -> stringResource(CoreUiStrings.cob)
    PredictionCurve.UAM -> stringResource(UiStrings.chip_details_uam_prediction)
}

/** How a point on a [BgLine] is drawn: the marks of the prediction chart, and lines for limits. */
internal enum class BgMarkStyle {

    /** ○ a lowest value, as in the prediction chart. */
    RING,

    /** A dashed ring: a lowest value that is not part of the result (ZT on the guard line). */
    DASHED_RING,

    /** ◆ naive eventual, as in the prediction chart. */
    DIAMOND,

    /** A small solid block: the result (the guard, the average). */
    BLOCK,

    /** A dashed line across: a limit or a target. */
    DASHED_TICK
}

/** One point of a [BgLine]: where it is (0..1), its label and colour, and whether the label is above the line. */
internal data class BgLineMark(
    val position: Float,
    val label: String,
    val color: Color,
    val style: BgMarkStyle,
    val above: Boolean,
    val bold: Boolean = false
)

/** Height of a [BgLine] with its labels. */
private val BG_LINE_HEIGHT = 84.dp

/**
 * BG values on one line, with the marks of the prediction chart, so a value reads the same here and in the chart.
 * [lowShade] shades the line from its start up to that point (below the low limit). [gap] is a red dashed box
 * between two points (the average up to the target). Labels go above or below the line; a label that would hit the
 * one before it goes one row further out.
 */
@Composable
internal fun BgLine(marks: List<BgLineMark>, description: String, lowShade: Float? = null, gap: Pair<Float, Float>? = null) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val track = MaterialTheme.colorScheme.outlineVariant
    val stop = MaterialTheme.colorScheme.error
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(BG_LINE_HEIGHT)
            .semantics { contentDescription = description }
    ) {
        val pad = CHART_DOT_RADIUS.toPx() * 2
        val left = pad
        val width = size.width - 2 * pad
        fun x(f: Float) = left + width * f.coerceIn(0f, 1f)
        val lineHeight = measurer.measure("0", labelStyle).size.height.toFloat()
        val centerY = size.height / 2
        val r = CHART_DOT_RADIUS.toPx() * 0.8f
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
        lowShade?.let { drawRect(stop.copy(alpha = LOW_SHADE_ALPHA), Offset(left, centerY - 4.dp.toPx()), Size(x(it) - left, 8.dp.toPx())) }
        drawLine(track, Offset(left, centerY), Offset(left + width, centerY), 2.dp.toPx())
        gap?.let { (from, to) ->
            val a = x(minOf(from, to))
            val b = x(maxOf(from, to))
            drawRect(stop.copy(alpha = LOW_SHADE_ALPHA), Offset(a, centerY - 4.dp.toPx()), Size(b - a, 8.dp.toPx()))
            drawRect(stop, Offset(a, centerY - 4.dp.toPx()), Size(b - a, 8.dp.toPx()), style = Stroke(1.dp.toPx(), pathEffect = dash))
        }
        // Lines first, then the marks on top of them
        marks.sortedBy { it.style != BgMarkStyle.DASHED_TICK }.forEach { mark ->
            val at = Offset(x(mark.position), centerY)
            when (mark.style) {
                BgMarkStyle.DASHED_TICK -> drawLine(mark.color, Offset(at.x, centerY - 3 * r), Offset(at.x, centerY + 3 * r), 2.dp.toPx(), pathEffect = dash)
                BgMarkStyle.RING        -> {
                    drawCircle(surface, r, at)
                    drawCircle(mark.color, r, at, style = Stroke(2.dp.toPx()))
                }
                BgMarkStyle.DASHED_RING -> {
                    drawCircle(surface, r, at)
                    drawCircle(mark.color, r, at, style = Stroke(1.5.dp.toPx(), pathEffect = dash))
                }
                BgMarkStyle.DIAMOND     -> drawPath(
                    Path().apply { moveTo(at.x, at.y - r); lineTo(at.x + r, at.y); lineTo(at.x, at.y + r); lineTo(at.x - r, at.y); close() },
                    mark.color
                )
                BgMarkStyle.BLOCK       -> drawRoundRect(mark.color, Offset(at.x - 4.dp.toPx(), centerY - 7.dp.toPx()), Size(8.dp.toPx(), 14.dp.toPx()), CornerRadius(2.dp.toPx()))
            }
        }
        /** Places the labels of one side in up to two rows away from the line. */
        fun labels(side: List<BgLineMark>, up: Boolean) {
            val rowEnds = floatArrayOf(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
            side.sortedBy { it.position }.forEach { mark ->
                val layout = measurer.measure(mark.label, labelStyle.copy(color = mark.color, fontWeight = if (mark.bold) FontWeight.Bold else null))
                val w = layout.size.width.toFloat()
                val tx = (x(mark.position) - w / 2).coerceIn(0f, size.width - w)
                val row = if (tx >= rowEnds[0]) 0 else 1
                rowEnds[row] = tx + w + 2.dp.toPx()
                val ty = if (up) centerY - 3 * r - lineHeight * (row + 1) else centerY + 3 * r + lineHeight * row
                drawText(layout, topLeft = Offset(tx, ty))
            }
        }
        labels(marks.filter { it.above }, up = true)
        labels(marks.filter { !it.above }, up = false)
    }
}

/**
 * The lowest value of each prediction on one BG line, drawn as the ○ of the prediction chart. The parts of the
 * guard are solid rings, ZT (not part of it) a dashed ring. The low limit is a dashed red line with the part below
 * it shaded; the guard is a neutral block. The share of carbs left is under the line.
 */
@Composable
private fun GuardBar(bar: SmbGuardBar) {
    val lowColor = MaterialTheme.colorScheme.error
    // The guard has one neutral colour in every part of the dialog; pass or fail is the box of the guard row
    val guardColor = MaterialTheme.colorScheme.onSurface
    val above = bar.points.map { Triple(it, guardCurveColor(it.curve), stringResource(UiStrings.chip_details_marker_lowest, guardCurveName(it.curve), it.value)) }
    BgLine(
        marks = above.map { (mark, color, text) -> BgLineMark(mark.position, text, color, if (mark.partOfGuard) BgMarkStyle.RING else BgMarkStyle.DASHED_RING, above = true) } +
            BgLineMark(bar.lowFraction, stringResource(UiStrings.chip_details_low_value, bar.low), lowColor, BgMarkStyle.DASHED_TICK, above = false) +
            BgLineMark(bar.guardFraction, stringResource(UiStrings.chip_details_guard_value, bar.guard), guardColor, BgMarkStyle.BLOCK, above = false, bold = true),
        description = stringResource(UiStrings.a11y_guard_bar, bar.guard, bar.low, above.joinToString { it.third }),
        lowShade = bar.lowFraction
    )
    // The share of carbs left as a bar: COB part and UAM part of the guard
    bar.carbsFraction?.let { f ->
        val cob = guardCurveColor(PredictionCurve.COB)
        val uam = guardCurveColor(PredictionCurve.UAM)
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            BarTrack(segments = listOf(TrackSegment(0f, f, cob), TrackSegment(f, 1f, uam)))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                LegendItem(bar.carbsLeft, cob)
                LegendItem(bar.rest, uam)
            }
        }
    }
}
