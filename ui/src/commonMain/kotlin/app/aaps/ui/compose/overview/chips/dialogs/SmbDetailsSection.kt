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
import androidx.compose.ui.graphics.PathEffect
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

/** The SMB part of the max IOB bar is a lighter shade than IOB. */
private const val SMB_ALPHA = 0.55f

/** Alpha of the part of the guard line below the low limit. */
private const val LOW_SHADE_ALPHA = 0.2f

/** Height of the guard line with its labels. */
private val GUARD_BAR_HEIGHT = 84.dp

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
 * The SMB interval. [relevant] is false when it did not hold the SMB back: a grey bar. [elapsed] is 0..1 of
 * the wait at this loop run; [lastBolus] is empty when the time of the last bolus is not known (no bar).
 */
@Immutable
data class SmbWait(val title: String, val elapsed: Float = 0f, val lastBolus: String = "", val smbFrom: String = "", val relevant: Boolean = true)

/**
 * `needed ÷ 2 = half`, `min( half , max SMB )`, then down to the pump step. Plain numbers in U; a value is
 * empty when that step did not run. The needed bar is the full width; the other bars are fractions of it.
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
    val halfFraction: Float = 0f,
    /** Where max SMB is, 0..1. Null when it is not known. */
    val maxFraction: Float? = null,
    val limitedFraction: Float = 0f,
    val smbFraction: Float = 0f
)

/** IOB now plus the SMB against max IOB. Fractions 0..1 of the bar. */
@Immutable
data class SmbIobRoom(
    val iobEnd: Float,
    val smbEnd: Float,
    /** End of the insulin needed from the end of IOB. Null when none is needed. */
    val neededEnd: Float? = null,
    val maxIob: Float,
    /** Where the insulin needed may go to: max IOB − IOB from the end of IOB. Past max IOB when IOB is below 0. */
    val roomEnd: Float = maxIob,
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
    val insulin = AapsTheme.elementColors.insulin
    val limit = limitColor()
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
        state.iobRoom?.let { room ->
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                SectionHeader(stringResource(UiStrings.chip_details_max_iob), insulin, value = room.room)
                BarTrack(
                    segments = buildList {
                        add(TrackSegment(0f, room.iobEnd, insulin))
                        add(TrackSegment(room.iobEnd, room.smbEnd, insulin.copy(alpha = SMB_ALPHA)))
                        // The rest of the insulin needed, up to the room; above it the part max IOB cut off
                        room.neededEnd?.let { end ->
                            if (end > room.smbEnd) add(TrackSegment(room.smbEnd, minOf(end, room.roomEnd), insulin, style = SegmentStyle.LIGHT))
                            if (room.cut) add(TrackSegment(room.roomEnd, end, insulin, style = SegmentStyle.CUT))
                        }
                    },
                    markerFraction = room.maxIob,
                    markerColor = limit,
                    // A negative IOB moves the limit of the insulin needed past max IOB
                    moreMarkers = if (room.negativeRoom.isNotEmpty()) listOf(BarMarker(room.roomEnd, limit)) else emptyList(),
                    modifier = Modifier.semantics { contentDescription = room.description }
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                    LegendItem(room.iob, insulin)
                    if (room.smb.isNotEmpty()) LegendItem(room.smb, insulin.copy(alpha = SMB_ALPHA))
                    if (room.needed.isNotEmpty()) LegendItem(room.needed, insulin, SwatchStyle.LIGHT_BOX)
                    if (room.cut) LegendItem(stringResource(UiStrings.chip_details_cut_by_limit), insulin, SwatchStyle.DASHED_BOX)
                    LegendItem(room.max, limit, SwatchStyle.DASHED_LINE)
                    if (room.negativeRoom.isNotEmpty()) LegendItem(room.negativeRoom, limit, SwatchStyle.DASHED_LINE)
                }
            }
        }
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
 * The SMB interval: the wait from the last bolus to the time the SMB may go, and where this run is in it.
 * When it did not hold the SMB back, only the title ("not relevant now"): an empty bar would read as waiting.
 */
@Composable
internal fun SmbWaitBar(wait: SmbWait) {
    val insulin = AapsTheme.elementColors.insulin
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        Text(wait.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = quiet)
        when {
            !wait.relevant               -> Unit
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
}

/**
 * From the insulin needed to the SMB as four bars: needed (always the full width; a needed below 0 has no bar,
 * only a note), half (50 %), min(half, max SMB) and the SMB. One dashed line through all bars is max SMB.
 * Blocked: the last three bars are empty with a faint red glow; off or not reached: empty and grey.
 */
@Composable
private fun SmbFunnel(chain: SmbChain) {
    val insulin = AapsTheme.elementColors.insulin
    val limit = limitColor()
    // Blocked stops the SMB: red, not the neutral colour of a limit
    val stop = MaterialTheme.colorScheme.error
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val none = stringResource(UiStrings.chip_details_none_value)
    val ran = chain.state == SmbState.ALLOWED && !chain.negative
    var showMax by remember { mutableStateOf(false) }
    val title = when (chain.state) {
        SmbState.ALLOWED -> insulin
        SmbState.BLOCKED -> stop
        else             -> quiet
    }
    /** The segments of one of the last three bars. */
    fun rest(vararg parts: TrackSegment): List<TrackSegment> = when {
        ran                              -> parts.toList()
        chain.state == SmbState.BLOCKED -> listOf(TrackSegment(0f, 1f, stop, style = SegmentStyle.BLOCKED))
        else                             -> emptyList()
    }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        SectionHeader(stringResource(UiStrings.chip_details_needed_to_smb), title, unit = stringResource(CoreUiStrings.insulin_unit_shortname))
        StackedBarRows(chain.maxFraction.takeIf { ran }, limit) {
            BarRow(
                label = stringResource(UiStrings.chip_details_needed),
                value = chain.needed,
                // A needed below 0 has no bar: a full bar would look like a big amount
                segments = if (chain.negative) emptyList() else listOf(TrackSegment(0f, 1f, insulin, style = SegmentStyle.LIGHT))
            )
            BarRow(
                label = stringResource(UiStrings.chip_details_half),
                value = chain.half.ifEmpty { none },
                segments = rest(TrackSegment(0f, chain.halfFraction, insulin, style = SegmentStyle.LIGHT))
            )
            // A tap on "Max SMB" shows how max SMB is made
            BarRow(
                label = stringResource(UiStrings.chip_details_max_smb),
                value = chain.limited.ifEmpty { none },
                segments = rest(
                    TrackSegment(0f, chain.limitedFraction, insulin, style = SegmentStyle.LIGHT),
                    // The part of half that max SMB cut off: needed, not given
                    *listOfNotNull(TrackSegment(chain.limitedFraction, chain.halfFraction, insulin, style = SegmentStyle.CUT).takeIf { chain.cut }).toTypedArray()
                ),
                onLabelClick = if (chain.maxSmb.isNotEmpty()) ({ showMax = true }) else null,
                onLabelClickLabel = stringResource(UiStrings.chip_details_max_smb_how)
            )
            BarRow(
                label = stringResource(CoreUiStrings.smb_shortname),
                // Rounded down to the pump step: say so when that made it smaller
                value = chain.smb.ifEmpty { none }.let { if (ran && chain.smb != chain.limited) stringResource(UiStrings.chip_details_rounded_down, it) else it },
                segments = rest(TrackSegment(0f, chain.smbFraction, insulin)),
                valueBold = ran
            )
        }
        if (chain.negative) EquationNote(stringResource(UiStrings.chip_details_needed_below_zero))
        if (ran && (chain.maxSmb.isNotEmpty() || chain.cut)) FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            if (chain.maxSmb.isNotEmpty()) LegendItem(stringResource(UiStrings.chip_details_max, chain.maxSmb), limit, SwatchStyle.DASHED_LINE)
            // The dashed box is insulin that max SMB held back, not insulin that comes later
            if (chain.cut) LegendItem(stringResource(UiStrings.chip_details_not_given_label), insulin, SwatchStyle.DASHED_BOX)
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
                    EquationTerm(chain.currentBasal, stringResource(CoreUiStrings.basal), AapsTheme.elementColors.tempBasal)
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
private fun guardCurveName(curve: PredictionCurve): String = when (curve) {
    PredictionCurve.IOB -> stringResource(CoreUiStrings.iob)
    PredictionCurve.ZT  -> stringResource(UiStrings.chip_details_zt_prediction)
    PredictionCurve.COB -> stringResource(CoreUiStrings.cob)
    PredictionCurve.UAM -> stringResource(UiStrings.chip_details_uam_prediction)
}

/**
 * The lowest value of each prediction on one BG line. The parts of the guard are filled dots, ZT (not part
 * of it) a dashed ring. The low limit is a dashed red line with the part below it shaded; the guard is a
 * neutral block. Names above the line, low and guard below it; a name that would hit the one before goes one
 * row further out. The share of carbs left is under the line.
 */
@Composable
private fun GuardBar(bar: SmbGuardBar) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall
    val track = MaterialTheme.colorScheme.outlineVariant
    val lowColor = MaterialTheme.colorScheme.error
    // The guard has one neutral colour in every part of the dialog; pass or fail is the box of the guard row
    val guardColor = MaterialTheme.colorScheme.onSurface
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    val above = bar.points.map { Triple(it, guardCurveColor(it.curve), stringResource(UiStrings.chip_details_marker_lowest, guardCurveName(it.curve), it.value)) }
    val lowText = stringResource(UiStrings.chip_details_low_value, bar.low)
    val guardText = stringResource(UiStrings.chip_details_guard_value, bar.guard)
    val description = stringResource(UiStrings.a11y_guard_bar, bar.guard, bar.low, above.joinToString { it.third })
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(GUARD_BAR_HEIGHT)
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
        // Below the low limit
        drawRect(lowColor.copy(alpha = LOW_SHADE_ALPHA), Offset(left, centerY - 4.dp.toPx()), Size(x(bar.lowFraction) - left, 8.dp.toPx()))
        drawLine(track, Offset(left, centerY), Offset(left + width, centerY), 2.dp.toPx())
        drawLine(lowColor, Offset(x(bar.lowFraction), centerY - 3 * r), Offset(x(bar.lowFraction), centerY + 3 * r), 2.dp.toPx(), pathEffect = dash)
        /** Places labels at [anchors] (x, text, colour, bold) in up to two rows away from the line. */
        fun labels(anchors: List<Triple<Float, String, Pair<Color, Boolean>>>, up: Boolean) {
            val rowEnds = floatArrayOf(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
            anchors.sortedBy { it.first }.forEach { (ax, text, style) ->
                val layout = measurer.measure(text, labelStyle.copy(color = style.first, fontWeight = if (style.second) FontWeight.Bold else null))
                val w = layout.size.width.toFloat()
                val tx = (ax - w / 2).coerceIn(0f, size.width - w)
                val row = if (tx >= rowEnds[0]) 0 else 1
                rowEnds[row] = tx + w + 2.dp.toPx()
                val gap = 3 * r
                val ty = if (up) centerY - gap - lineHeight * (row + 1) else centerY + gap + lineHeight * row
                drawText(layout, topLeft = Offset(tx, ty))
            }
        }
        above.forEach { (mark, color, _) ->
            val at = Offset(x(mark.position), centerY)
            if (mark.partOfGuard) drawCircle(color, r, at)
            else {
                drawCircle(surface, r, at)
                drawCircle(color, r, at, style = Stroke(1.5.dp.toPx(), pathEffect = dash))
            }
        }
        val gx = x(bar.guardFraction)
        drawRoundRect(guardColor, Offset(gx - 4.dp.toPx(), centerY - 7.dp.toPx()), Size(8.dp.toPx(), 14.dp.toPx()), CornerRadius(2.dp.toPx()))
        labels(above.map { (mark, color, text) -> Triple(x(mark.position), text, color to false) }, up = true)
        labels(listOf(Triple(x(bar.lowFraction), lowText, lowColor to false), Triple(gx, guardText, guardColor to true)), up = false)
    }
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
