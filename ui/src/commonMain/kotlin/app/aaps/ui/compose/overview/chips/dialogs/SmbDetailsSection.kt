package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.VerticalDivider
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.ui.text.style.TextDecoration
import app.aaps.core.interfaces.overview.IsfStep
import app.aaps.core.interfaces.InterfacesStrings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.createColumnLine

/** What the SMB part of the SMB dialog shows. All values are display-ready. */
@Immutable
data class SmbDetailsUiState(
    /** "No data" when there is no run; else empty. */
    val lines: List<DialogLine>,
    /** The time of this run and the next one, shown at the top. Null without a run. */
    val timer: LoopTimerState? = null,
    /** The SMB interval of this run. */
    val wait: SmbWait = SmbWait(""),
    /** Given, blocked, off or not reached, and why: the box in the decision line. */
    val state: StateBoxState? = null,
    /** The predictions of this run, the same chart as in the temp basal dialog. */
    val prediction: PredictionChart? = null,
    /** The lowest predicted values on one line, with the guard, min BG and eventual BG. Null when not stored. */
    val guardBar: SmbGuardBar? = null,
    /** Max delta against 20 % of BG. Null when not stored. */
    val delta: DeltaCheck? = null,
    /** What the guard is made of, shown when the guard is tapped. Null when not known. */
    val mix: SmbGuardMix? = null,
    /** How the low limit is made, shown when the low line is tapped. Null when not known. */
    val lowSource: SmbLowSource? = null,
    /** The insulin needed, as in the temp basal dialog. */
    val needed: TbrNeeded? = null,
    /** From the insulin needed to the SMB. Null when the insulin needed is not known. */
    val chain: SmbChain? = null,
    /** IOB, the SMB and max IOB. Null when not known. */
    val iobRoom: SmbIobRoom? = null,
    /** After which part the run decided: the decision line goes there and the parts after it are faded. */
    val decisionAt: SmbDecisionAt = SmbDecisionAt.END,
    /** The title of the box in the decision line, e.g. "SMB blocked". */
    val decision: String = "",
    val decisionTone: DecisionTone = DecisionTone.NEUTRAL,
    /** The ISF the run used: variable with dynamic ISF, else profile. Every ISF value of the section shows it. */
    val isfKind: IsfKind = IsfKind.PROFILE,
    /** Variable ISF against the profile ISF, for its arrow. */
    val isfStep: IsfStep = IsfStep.SAME,
    /** The SMBs of the last hour, also when there were none. */
    val timeline: SmbTimeline? = null,
    /** "With this SMB: temp basal 0.00 U/h · 30 min". Empty when no SMB was given or no temp set. */
    val tempLine: String = "",
    /** The reason the algorithm gave, when the run has no details. */
    val reason: String = ""
)

/** The parts of the SMB dialog in the order of the code; the run decided after one of them. */
enum class SmbDecisionAt {

    /** Before the loop timer: SMB is not allowed in this loop mode or by the limits (`microBolusAllowed`). The dialog draws the line. */
    BEFORE_RUN,

    /** Before the predictions: no run with data, or SMB off by the conditions of the run (temp target, COB). */
    TOP,

    /** After the guard: the guard blocked SMB, or low BG ended the run before the SMB part. */
    GUARD,

    /** After the delta rows: max delta blocked SMB, or eventual BG below min BG ended the run before the SMB part. */
    DELTA,

    /** After max IOB: IOB above max IOB ended the run before the SMB part. */
    IOB,

    /** After the way from needed to the SMB: needed below 0, or too small for one pump step. */
    SMB,

    /** After the SMB interval: given, held back by the interval, or nothing to do. */
    END
}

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
    val ztNote: Boolean = false,
    /** How eventual BG is made. Null when not known. */
    val eventual: SmbEventual? = null
)

/**
 * `max( naive + dev , COB → , UAM → ) = eventual`. Plain numbers in the BG unit; [dev] empty when it is not known
 * (an older run where another line set eventual BG), [cob] / [uam] null when that line is not in the sum. [from]
 * is the line that set eventual BG, null for naive + dev. [minDelta] is the delta dev was made from, [deltaFrom]
 * which one: 0 min delta, 1 short average, 2 long average. [exact]: dev, delta and BGI are the stored values.
 */
@Immutable
data class SmbEventual(
    val naive: String,
    val dev: String,
    val cob: String?,
    val uam: String?,
    val eventual: String,
    val from: PredictionCurve?,
    val minDelta: String,
    val bgi: String = "",
    val deltaFrom: Int = 0,
    val exact: Boolean = false,
    /** How the delta of dev is picked: `min( Δ last , Δ short avg )` or `min( Δ short avg , Δ long avg )`. Null when not stored. */
    val deltas: DeltaPick? = null,
    /** How BGI is made. Null when the run did not store the insulin activity (an older run). */
    val bgiSum: BgiSum? = null,
    /** naive + dev, e.g. "6.0". Empty when dev is not known. */
    val naiveDev: String = "",
    /** The sum as bars. Null when dev is not known: then the sum is one row. */
    val bars: EventualBars? = null,
    /** Each delta dev was tried with, and the three deltas as bars. Null when the deltas are not stored. */
    val cases: DevCases? = null
)

/**
 * One try of `6 × ( Δ − BGI ) = dev`: [from] 0 min delta, 1 min avg delta, 2 long average. [used] the one the run kept;
 * the others gave a dev below 0. Plain numbers in the BG unit.
 */
@Immutable
data class DevCase(val from: Int, val delta: String, val dev: String, val used: Boolean)

/**
 * How `DetermineBasalSMB` picks the delta of dev: [cases] in the order it tried them, and the three deltas ([terms]:
 * last, short and long average) as bars on one scale, the used delta at [DeltaScale.result]. [usedKinds] are the deltas
 * of the used case; [loser] the one of them that min() did not take, null for the long average alone.
 */
@Immutable
data class DevCases(
    val cases: List<DevCase>,
    val terms: List<DeltaTerm>,
    val scale: DeltaScale,
    val usedKinds: List<DeltaKind>,
    val loser: DeltaKind?,
    /** The two min() of the bars, `min( Δ last , Δ short avg )` and `min( Δ short avg , Δ long avg )`: their place on the scale, value and the delta min() did not take. */
    val mins: List<Float> = emptyList(),
    val minValues: List<String> = emptyList(),
    val minLosers: List<DeltaKind> = emptyList()
) {
    val from: Int get() = cases.last().from
}

/** [SmbEventual] as bars on one BG scale, 0..1: naive, naive + dev, the line ends (null when not in the sum) and eventual BG. */
@Immutable
data class EventualBars(val naive: Float, val naiveDev: Float, val cob: Float?, val uam: Float?, val eventual: Float, val zero: Float = 0f)

/** `− activity × ISF × 5 = BGI`: activity in U/min, ISF and BGI in the BG unit. [approx] when the shown numbers are rounded. */
@Immutable
data class BgiSum(val activity: String, val isf: String, val bgi: String, val approx: Boolean)

/** One of the glucose status deltas, each over its own time range. */
enum class DeltaKind { LAST, SHORT_AVG, LONG_AVG }

/** One delta of a [DeltaPick]: its value in the BG unit per 5 min and which delta it is. */
@Immutable
data class DeltaTerm(val value: String, val kind: DeltaKind)

/**
 * `min( … ) = result` or `max( … ) = result`: the deltas and the one picked, as `DetermineBasalSMB` makes min delta
 * (last and short average), min avg delta (short and long average) and max delta (all three). Plain numbers in the
 * BG unit per 5 min.
 */
@Immutable
data class DeltaPick(
    val terms: List<DeltaTerm>,
    /** The index of the term that is picked; the others are grey and crossed out. */
    val used: Int,
    val result: String,
    val max: Boolean = false,
    /** The deltas as bars on their own scale, with the picked one at [DeltaScale.result]. */
    val scale: DeltaScale
) {
    /** min avg delta (two averages), else min delta. */
    val average: Boolean get() = !max && terms.firstOrNull()?.kind != DeltaKind.LAST
}

/**
 * `min BG − 0.5 × ( min BG − 40 ) = x`, then `max( x , LGS ) = low` when the LGS setting is set. Plain numbers in the BG
 * unit; the fractions place x, LGS and low on one BG scale (0..1) for the bars of the max().
 */
@Immutable
data class SmbLowSource(
    val minBg: String,
    val floor: String,
    val fromMinBg: String,
    val lgs: String?,
    val result: String,
    val fromMinBgFraction: Float = 0f,
    val lgsFraction: Float = 0f,
    val resultFraction: Float = 0f
)

/**
 * The SMB interval. [relevant] is false when it did not hold the SMB back: a grey bar. [elapsed] is 0..1 of
 * the wait at this loop run; [lastBolus] is empty when the time of the last bolus is not known (an empty bar).
 */
@Immutable
data class SmbWait(val title: String, val elapsed: Float = 0f, val lastBolus: String = "", val smbFrom: String = "", val relevant: Boolean = true)

/**
 * `needed ÷ 2 = half`, `min( half , max SMB )`, then down to the pump step. Plain numbers in U; a value is
 * empty when that step was not worked out. The bars share one scale.
 */
@Immutable
data class SmbChain(
    val needed: String,
    /** True when needed is 0 or less: nothing for an SMB. */
    val negative: Boolean = false,
    /** True when an SMB really went out in this run: the bars in the insulin colours, else grey. */
    val given: Boolean = false,
    val half: String = "",
    val maxSmb: String = "",
    /** min(half, max SMB), before rounding to the pump step. */
    val limited: String = "",
    /** True when max SMB cut the half. */
    val cut: Boolean = false,
    val steps: String = "",
    val step: String = "",
    /** The micro bolus. */
    val smb: String = "",
    /** What the pump steps rounded away, e.g. "0.04". Empty when nothing. */
    val roundedDown: String = "",
    /** The minutes of basal of max SMB, e.g. "30". */
    val minutes: String = "",
    /** The two settings: SMB minutes and UAM minutes, e.g. "30" and "60". Empty on a client. */
    val smbMinutes: String = "",
    val uamMinutesSetting: String = "",
    /** The current basal of the algorithm in U/h, e.g. "0.60". Empty on a client: then the max SMB sum is not shown. */
    val currentBasal: String = "",
    /** True when the UAM minutes were used (IOB > COB ÷ IC). */
    val uamMinutes: Boolean = false,
    /** `IOB > COB ÷ IC = meal insulin`, plain numbers. Empty when not known or not the same as the run. */
    val iob: String = "",
    val cob: String = "",
    val ic: String = "",
    val mealInsulin: String = "",
    /** IOB and the insulin for COB as two bars on one scale, 0 at [checkZero]. */
    val checkZero: Float = 0f,
    val iobFraction: Float = 0f,
    val mealInsulinFraction: Float = 0f,
    /** True when rounding makes the shown numbers not give the next value exactly: "≈". */
    val approx: Boolean = false,
    /** One scale for all bars: 0 at [zero] (12 %), the largest of needed and max SMB at the end. */
    val zero: Float = 0f,
    val neededFraction: Float = 1f,
    val halfFraction: Float = 0f,
    /** Where max SMB is, 0..1. Null when it is not known. */
    val maxFraction: Float? = null,
    val limitedFraction: Float = 0f,
    val smbFraction: Float = 0f,
    /** The SMB in pump steps: one block each. */
    val stepCount: Int = 0,
    /** `minutes × basal ÷ 60` before max SMB is rounded to 0.1 U, e.g. "0.233". Empty when the basal is not known. */
    val maxSmbExact: String = "",
    /** The exact and the rounded max SMB on one 0..1 scale, and the 0.1 U steps of the rounded one. */
    val maxSmbExactFraction: Float = 0f,
    val maxSmbRoundedFraction: Float = 0f,
    val maxSmbSteps: Int = 0
)

/**
 * IOB now plus the SMB against max IOB. The full bar always has 0 at [zero] and max IOB at [maxIob] (80 %): IOB,
 * the SMB, the rest of the insulin needed and the room up to max IOB. The zoomed bar starts at the end of IOB:
 * the whole insulin needed ends at 80 %. Fractions 0..1 of the bar.
 */
@Immutable
data class SmbIobRoom(
    val zero: Float = 0f,
    /** IOB from [iobStart] to [iobEnd]: below 0 it is left of [zero], striped. */
    val iobStart: Float = zero,
    val iobEnd: Float,
    val negative: Boolean = false,
    val smbEnd: Float,
    /** End of the insulin needed from the end of IOB. Null when none is needed. */
    val neededEnd: Float? = null,
    val maxIob: Float,
    /** Where the insulin needed may go to: max IOB − IOB from the end of IOB. Past max IOB when IOB is below 0. */
    val roomEnd: Float = maxIob,
    /** The zoomed bar, 0 … (IOB + needed) × 1.15: IOB, the SMB, the insulin needed and the end of the room. */
    val iob2Start: Float = zero,
    val iob2End: Float = zero,
    val smb2End: Float = zero,
    val needed2End: Float? = null,
    /** Needed below 0: where the IOB that is too much starts, up to the end of IOB. Null when needed is not below 0. */
    val excessStart: Float? = null,
    val excess2Start: Float? = null,
    val room2End: Float = 1f,
    /** True when the end of the room is on the zoomed bar: then its line and [roomText] show, else [maxArrow]. */
    val roomInside: Boolean = true,
    /** IOB is at or above max IOB: no room, so no SMB. */
    val blocked: Boolean = false,
    /** What max IOB is, with its value: the popup of the title. */
    val maxInfo: String = "",
    /** "room 2.08 U": the label of the end of the room in the zoomed bar. */
    val roomText: String = "",
    /** "max 7.70 U →": at the end of the zoomed bar when max IOB is past it. */
    val maxArrow: String = "",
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
 * The SMB details under the top part of the SMB dialog: the predictions, then the data in the order of the code
 * (guard, delta, needed and max IOB, from needed to the SMB, the SMB interval). The decision line, with its box,
 * goes right after the part where the run decided; the parts after it are faded. The data shows each check, there
 * is no written list of checks. [settingOff]: "Use SMB" is off; the dialog draws that line above the loop timer
 * and all parts are faded, as for [SmbDecisionAt.BEFORE_RUN].
 */
@Composable
fun SmbDetailsSection(state: SmbDetailsUiState, settingOff: Boolean = false) =
    CompositionLocalProvider(LocalRunIsfKind provides state.isfKind, LocalRunIsfStep provides state.isfStep) { SmbDetailsContent(state, settingOff) }

@Composable
private fun SmbDetailsContent(state: SmbDetailsUiState, settingOff: Boolean) {
    val smbText = smbTextColor()
    var info by remember { mutableStateOf<PredictionInfo?>(null) }
    val at = if (settingOff) SmbDecisionAt.BEFORE_RUN else state.decisionAt
    // The parts in the order of the code: the decision line goes after the part where the run decided
    val parts: List<@Composable () -> Unit> = listOf(
        { state.prediction?.let { PredictionSection(it, onInfo = { kind -> info = kind }) } },
        // Eventual BG below min BG also stops the SMB: then the guard block is not passed
        { state.guardBar?.let { GuardChecks(it, state.mix, state.lowSource, eventualCounts = true) } },
        { state.delta?.let { DeltaChecks(it, divider = state.guardBar != null) } },
        {
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge)) {
                state.needed?.let { NeededCard(it) }
                state.iobRoom?.let { MaxIobBar(it) }
            }
        },
        { state.chain?.let { SmbFunnel(it) } },
        { SmbWaitBar(state.wait) }
    )
    // BEFORE_RUN and TOP: before the predictions (the dialog draws the BEFORE_RUN line above the loop timer); from
    // GUARD on the ordinal is the number of parts before the line
    val split = if (at <= SmbDecisionAt.TOP) 0 else at.ordinal
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge)) {
        parts.take(split).forEach { it() }
        if (at != SmbDecisionAt.BEFORE_RUN && state.decision.isNotEmpty())
            DecisionLine(state.decision, state.state?.reason.orEmpty(), state.decisionTone)
        if (split < parts.size) AfterDecision(faded = true) { parts.drop(split).forEach { it() } }
        state.timeline?.let { timeline ->
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                SectionHeader(stringResource(UiStrings.chip_details_last_smbs), smbText, unit = stringResource(CoreUiStrings.insulin_unit_shortname))
                // One thin column per SMB at its amount, in the column style of the overview
                val smb = smbColor()
                val columns = remember(smb) { createColumnLine(smb) }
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
}

/**
 * Max IOB as one bar. Zoomed (the default) it starts at the end of IOB, so a small SMB is still wide; "Full range"
 * shows IOB (striped below 0), the SMB, the rest of the insulin needed and the room up to max IOB at 80 %.
 */
@Composable
private fun MaxIobBar(room: SmbIobRoom) {
    val iob = iobColor()
    val smb = smbColor()
    val need = bolusColor()
    val limit = limitColor(room.cut)
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    var full by remember { mutableStateOf(false) }
    var maxInfo by remember { mutableStateOf(false) }
    if (maxInfo) MaxIobDialog(room.maxInfo, onDismiss = { maxInfo = false })
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small), modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = room.description }) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            // Check: max IOB let the SMB through; cross: no room left; yellow: it cut the insulin needed
            // A tap on the title says what max IOB is
            Box(Modifier.weight(1f)) {
                SectionHeader(
                    stringResource(UiStrings.chip_details_max_iob), iob, value = room.room, passed = !room.blocked, partial = room.cut && !room.blocked,
                    onTitleClick = if (room.maxInfo.isNotEmpty()) ({ maxInfo = true }) else null
                )
            }
            CompactToggle(stringResource(UiStrings.chip_details_full_range), selected = full, onClick = { full = !full })
        }
        if (full) {
            BarTrack(
                segments = buildList {
                    add(TrackSegment(room.iobStart, room.iobEnd, iob, style = if (room.negative) SegmentStyle.NEGATIVE else SegmentStyle.SOLID))
                    add(TrackSegment(room.iobEnd, room.smbEnd, smb))
                    // The rest of the insulin needed, up to the room; above it the part max IOB cut off
                    room.neededEnd?.let { end ->
                        if (end > room.smbEnd) add(TrackSegment(room.smbEnd, minOf(end, room.roomEnd), need, style = SegmentStyle.LIGHT))
                        if (room.cut) add(TrackSegment(room.roomEnd, end, need, style = SegmentStyle.CUT))
                    }
                    // Needed below 0, over the end of IOB: the IOB that is too much
                    room.excessStart?.let { add(TrackSegment(it, room.iobEnd, need, style = SegmentStyle.NEGATIVE)) }
                },
                markerFraction = room.maxIob,
                markerColor = limit,
                // A negative IOB moves the limit of the insulin needed past max IOB
                moreMarkers = listOf(BarMarker(room.zero, quiet)) + if (room.negative) listOf(BarMarker(room.roomEnd, limit)) else emptyList()
            )
            LineLabel(room.max, room.maxIob, limit)
        } else {
            BarTrack(
                segments = buildList {
                    add(TrackSegment(room.iob2Start, room.iob2End, iob, style = if (room.negative) SegmentStyle.NEGATIVE else SegmentStyle.SOLID))
                    add(TrackSegment(room.iob2End, room.smb2End, smb))
                    room.needed2End?.let { end ->
                        if (end > room.smb2End) add(TrackSegment(room.smb2End, minOf(end, room.room2End), need, style = SegmentStyle.LIGHT))
                        if (room.cut) add(TrackSegment(room.room2End, end, need, style = SegmentStyle.CUT))
                    }
                    room.excess2Start?.let { add(TrackSegment(it, room.iob2End, need, style = SegmentStyle.NEGATIVE)) }
                },
                moreMarkers = listOf(BarMarker(room.zero, quiet)) + if (room.roomInside) listOf(BarMarker(room.room2End, limit)) else emptyList()
            )
            // The room only when max IOB is near, else where max IOB is
            if (room.roomInside) LineLabel(room.roomText, room.room2End, limit) else LineLabel(room.maxArrow, 1f, limit)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            LegendItem(room.iob, iob, if (room.negative) SwatchStyle.NEGATIVE else SwatchStyle.BOX)
            if (room.smb.isNotEmpty()) LegendItem(room.smb, smb)
            if (room.needed.isNotEmpty()) LegendItem(room.needed, need, if (room.excessStart != null) SwatchStyle.NEGATIVE else SwatchStyle.LIGHT_BOX)
            if (room.cut) LegendItem(stringResource(UiStrings.chip_details_cut_by_limit), need, SwatchStyle.DASHED_BOX)
        }
        if (full && room.negativeRoom.isNotEmpty()) EquationNote(room.negativeRoom)
    }
}

/** Share of the width a label under a bar line can take. */
private const val LINE_LABEL_WIDTH = 0.3f

/** A small label centred under the line at [fraction] of a bar, kept inside the bar. */
@Composable
private fun LineLabel(text: String, fraction: Float, color: Color) {
    val half = LINE_LABEL_WIDTH / 2
    val at = fraction.coerceIn(half, 1f - half)
    Row(modifier = Modifier.fillMaxWidth()) {
        if (at - half > 0f) Spacer(Modifier.weight(at - half))
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(LINE_LABEL_WIDTH))
        if (1f - at - half > 0f) Spacer(Modifier.weight(1f - at - half))
    }
}

/**
 * `carbs left × COB ↓ + rest × UAM ↓ ≈ guard`, or the one line that is the guard, then how eventual BG is made:
 * `max( naive + dev , COB → , UAM → ) = eventual`, in the colours of the lines. Opened from the guard. With
 * [showEventual] false only the guard part, for a sum that uses the guard but not eventual BG.
 */
@Composable
internal fun GuardMixDialog(mix: SmbGuardMix, onDismiss: () -> Unit, showEventual: Boolean = true) {
    var devInfo by remember { mutableStateOf(false) }
    InfoDialog(stringResource(if (showEventual) UiStrings.chip_details_guard_how else UiStrings.chip_details_guard_calc), onDismiss) {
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
                EquationTerm(mix.guard, stringResource(UiStrings.chip_details_guard_label), result = true, used = true)
            }
            if (mix.iobOnly) EquationNote(stringResource(UiStrings.chip_details_guard_is_iob))
            if (mix.uamOnly) EquationNote(stringResource(UiStrings.chip_details_guard_is_uam))
            if (mix.ztNote) EquationNote(stringResource(UiStrings.chip_details_zt_not_guard))
        }
        mix.eventual?.takeIf { showEventual }?.let { e ->
            HorizontalDivider()
            EventualSum(e, onDevClick = { devInfo = true })
        }
    }
    mix.eventual?.let { e -> if (devInfo) DevDialog(e, onDismiss = { devInfo = false }) }
}

/**
 * `max( naive + dev , COB → , UAM → ) = eventual` as bars on one BG scale with a line at eventual BG: naive + dev as
 * one bar (naive in the text colour, dev in purple, striped back when dev is below 0), then the line ends in their
 * colours. The values max() did not take are crossed out and keep their colour. A tap on naive + dev opens how dev is
 * made. Without dev (an older run) the sum as one row. [header] false in a popup that has the same title.
 */
@Composable
internal fun EventualSum(e: SmbEventual, onDevClick: () -> Unit, header: Boolean = true) {
    val bars = e.bars ?: return EventualSumRow(e, onDevClick)
    val ink = MaterialTheme.colorScheme.onSurface
    val delta = AapsTheme.generalColors.bgDelta
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        if (header) SectionHeader(stringResource(UiStrings.chip_details_eventual_how), ink)
        // The line label with the arrow of eventual BG on the guard line, e.g. "→ 8.7"
        StackedBarRows(
            bars.eventual, e.from?.let { guardCurveColor(it) } ?: ink,
            limitLabel = stringResource(UiStrings.chip_details_marker_end, e.eventual), limitUsed = true, labelWeight = EVENTUAL_LABEL_WEIGHT,
            // A value below 0: the bars start at a 0 line, the part below it striped
            zeroFraction = bars.zero.takeIf { it > 0f }
        ) {
            val z = bars.zero
            // naive from 0, then dev from naive (striped when dev is below 0)
            val naive = if (bars.naive >= z) TrackSegment(z, minOf(bars.naive, maxOf(bars.naiveDev, z)), ink)
            else TrackSegment(bars.naive, z, ink, style = SegmentStyle.NEGATIVE)
            val dev = if (bars.naiveDev >= bars.naive) TrackSegment(bars.naive, bars.naiveDev, delta)
            else TrackSegment(bars.naiveDev, bars.naive, delta, style = SegmentStyle.NEGATIVE)
            BarRow(
                label = stringResource(UiStrings.chip_details_naive_plus_dev),
                value = e.naiveDev,
                segments = listOf(naive, dev),
                emphasis = ink,
                struck = e.from != null,
                keepColor = true,
                onLabelClick = onDevClick,
                onLabelClickLabel = stringResource(UiStrings.chip_details_dev_how),
                labelWeight = EVENTUAL_LABEL_WEIGHT
            )
            // Always both line ends: a line that is not in this run is a grey row without a bar
            listOf(PredictionCurve.COB to (e.cob to bars.cob), PredictionCurve.UAM to (e.uam to bars.uam)).forEach { (curve, end) ->
                val (value, fraction) = end
                val inSum = value != null && fraction != null
                val color = if (inSum) guardCurveColor(curve) else notUsedColor()
                BarRow(
                    label = stringResource(UiStrings.chip_details_marker_end_name, guardCurveName(curve)),
                    value = value ?: stringResource(UiStrings.chip_details_none_value),
                    segments = if (fraction == null) emptyList()
                    else listOf(if (fraction >= z) TrackSegment(z, fraction, color) else TrackSegment(fraction, z, color, style = SegmentStyle.NEGATIVE)),
                    emphasis = color,
                    struck = inSum && e.from != curve,
                    keepColor = true,
                    labelWeight = EVENTUAL_LABEL_WEIGHT
                )
            }
        }
        LegendRow {
            LegendItem(stringResource(UiStrings.chip_details_naive), ink)
            LegendItem(stringResource(UiStrings.chip_details_dev_short), delta)
        }
        EquationNote(stringResource(UiStrings.chip_details_eventual_note))
    }
}

/** `max( naive + dev , COB → , UAM → ) = eventual` as one row; without a line end only `naive + dev = eventual`. */
@Composable
private fun EventualSumRow(e: SmbEventual, onDevClick: () -> Unit) {
    val ends = listOfNotNull(e.cob?.let { PredictionCurve.COB to it }, e.uam?.let { PredictionCurve.UAM to it })
    val none = stringResource(UiStrings.chip_details_none_value)
    val dev = stringResource(UiStrings.chip_details_dev_short)
    // The line of the box comes first: it ends the guard sum, then the title of this sum
    EquationBox {
        Text(stringResource(UiStrings.chip_details_eventual_how), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth())
        EquationRow(compact = true) {
            if (ends.isNotEmpty()) EquationOp(Op.MAX_OPEN)
            // max() takes one term ([SmbEventual.from], null = naive + dev): the others are crossed out, in their own colour
            val naiveStruck = ends.isNotEmpty() && e.from != null
            EquationTerm(e.naive, stringResource(UiStrings.chip_details_naive), MaterialTheme.colorScheme.onSurface, struck = naiveStruck)
            EquationOp(Op.PLUS)
            EquationTerm(
                e.dev.ifEmpty { none }, dev, AapsTheme.generalColors.bgDelta, struck = naiveStruck,
                onClick = onDevClick, onClickLabel = stringResource(UiStrings.chip_details_dev_how)
            )
            ends.forEach { (curve, value) ->
                val endStruck = e.from != curve
                EquationOp(Op.COMMA)
                EquationTerm(value, stringResource(UiStrings.chip_details_marker_end_name, guardCurveName(curve)), guardCurveColor(curve), struck = endStruck)
            }
            if (ends.isNotEmpty()) EquationOp(Op.CLOSE)
            EquationOp(Op.EQUALS)
            EquationTerm(e.eventual, stringResource(UiStrings.chip_details_eventual), e.from?.let { guardCurveColor(it) }, result = true)
        }
        EquationNote(stringResource(UiStrings.chip_details_eventual_note))
    }
}

/** How eventual BG is made, opened from eventual BG in the low path sum. Naive + dev opens how dev is made. */
@Composable
internal fun EventualDialog(e: SmbEventual, onDismiss: () -> Unit) {
    var devInfo by remember { mutableStateOf(false) }
    InfoDialog(stringResource(UiStrings.chip_details_eventual_how), onDismiss) {
        EventualSum(e, onDevClick = { devInfo = true }, header = false)
    }
    if (devInfo) DevDialog(e, onDismiss = { devInfo = false })
}

/** How the delta of dev is picked (a time line and bars), then `dev = 6 × ( Δ min − BGI )`. Opened from dev. */
@Composable
internal fun DevDialog(e: SmbEventual, onDismiss: () -> Unit) {
    val c = e.cases
    InfoDialog(stringResource(UiStrings.chip_details_dev_how), onDismiss) {
        if (c != null) {
            // The time line, then the three steps with the decision line, then only the sum it used
            DeltaTimeline(c.terms.map { it.kind })
            HorizontalDivider()
            DevDeltaBars(c)
        } else e.deltas?.let { DeltaPickBars(it) }
        EquationBox {
            DevRows(e, withNaive = false)
            // With the steps above, the decision line says this
            if (e.exact && c == null) when (e.deltaFrom) {
                1 -> EquationNote(stringResource(UiStrings.chip_details_dev_from_avg_note))
                2 -> EquationNote(stringResource(UiStrings.chip_details_dev_from_long_note))
            }
            EquationNote(stringResource(UiStrings.chip_details_dev_eventual_info))
        }
    }
}

/** The name of the delta dev is made from: 0 min delta, 1 min avg delta, 2 long average. */
internal fun devDeltaName(from: Int) = when (from) {
    1    -> UiStrings.chip_details_min_avg_delta_label
    2    -> UiStrings.chip_details_long_avg_delta_label
    else -> UiStrings.chip_details_min_delta_label
}

/**
 * `6 × ( Δ min − BGI ) = dev`, with the values when they are known; a tap on BGI shows how it is made. With
 * [withNaive] then `naive + dev = x`. Rows only: put them in an [EquationBox].
 */
@Composable
internal fun DevRows(e: SmbEventual, withNaive: Boolean) {
    val delta = AapsTheme.generalColors.bgDelta
    val none = stringResource(UiStrings.chip_details_none_value)
    val devName = stringResource(UiStrings.chip_details_dev_short)
    var longInfo by remember { mutableStateOf(false) }
    var bgiInfo by remember { mutableStateOf(false) }
    EquationRow(compact = true) {
        EquationOp(Op.SIX_TIMES_OPEN)
        val deltaName = devDeltaName(e.deltaFrom)
        // The long average alone has no min() bars: its time range opens from the term
        if (e.deltaFrom == 2 && e.minDelta.isNotEmpty())
            EquationTerm(e.minDelta, stringResource(deltaName), delta, onClick = { longInfo = true }, onClickLabel = stringResource(UiStrings.chip_details_what_is, stringResource(deltaName)))
        else EquationTerm(e.minDelta.ifEmpty { none }, stringResource(deltaName), delta)
        EquationOp(Op.MINUS)
        EquationTerm(
            e.bgi.ifEmpty { none },
            stringResource(UiStrings.chip_details_bgi),
            iobColor(),
            onClick = { bgiInfo = true },
            onClickLabel = stringResource(UiStrings.chip_details_what_is, stringResource(UiStrings.chip_details_bgi))
        )
        EquationOp(Op.CLOSE)
        // Stored values: rounded only as the algorithm rounds dev; worked back: about
        EquationOp(if (e.bgi.isNotEmpty() && !e.exact) Op.APPROX else Op.EQUALS)
        EquationTerm(e.dev.ifEmpty { none }, devName, delta, result = !withNaive)
    }
    if (withNaive && e.naiveDev.isNotEmpty()) EquationRow(compact = true) {
        EquationTerm(e.naive, stringResource(UiStrings.chip_details_naive), MaterialTheme.colorScheme.onSurface)
        EquationOp(Op.PLUS)
        EquationTerm(e.dev, devName, delta)
        EquationOp(Op.EQUALS)
        EquationTerm(e.naiveDev, stringResource(UiStrings.chip_details_naive_plus_dev), result = true)
    }
    if (longInfo) DeltaInfoDialog(DeltaKind.LONG_AVG, onDismiss = { longInfo = false })
    if (bgiInfo) BgiDialog(e.bgiSum, onDismiss = { bgiInfo = false })
}

/** `− activity × ISF × 5 = BGI` and what BGI means. Without the stored activity only the meaning and why. */
@Composable
private fun BgiDialog(sum: BgiSum?, onDismiss: () -> Unit) {
    InfoDialog(stringResource(UiStrings.chip_details_bgi), onDismiss) {
        EquationBox {
            if (sum != null) EquationRow(compact = true) {
                EquationOp(Op.MINUS)
                EquationTerm(sum.activity, stringResource(UiStrings.chip_details_activity_label), AapsTheme.elementColors.activity)
                EquationOp(Op.TIMES)
                IsfTerm(sum.isf)
                EquationOp(Op.TIMES)
                EquationOp("5")
                EquationOp(if (sum.approx) Op.APPROX else Op.EQUALS)
                EquationTerm(sum.bgi, stringResource(UiStrings.chip_details_bgi), iobColor(), result = true)
            }
            else EquationNote(stringResource(UiStrings.chip_details_bgi_not_stored))
            EquationNote(stringResource(UiStrings.chip_details_bgi_info))
        }
    }
}

/** The short label of a delta, e.g. "Δ short avg". */
@Composable
internal fun deltaLabel(kind: DeltaKind): String = stringResource(
    when (kind) {
        DeltaKind.LAST      -> UiStrings.chip_details_last_delta_label
        DeltaKind.SHORT_AVG -> UiStrings.chip_details_short_avg_delta_label
        DeltaKind.LONG_AVG  -> UiStrings.chip_details_long_avg_delta_label
    }
)

/** The time range of a delta. */
@Composable
private fun DeltaInfoDialog(kind: DeltaKind, onDismiss: () -> Unit) {
    InfoDialog(deltaLabel(kind), onDismiss) {
        EquationNote(
            stringResource(
                when (kind) {
                    DeltaKind.LAST      -> UiStrings.chip_details_last_delta_info
                    DeltaKind.SHORT_AVG -> UiStrings.chip_details_short_avg_delta_info
                    DeltaKind.LONG_AVG  -> UiStrings.chip_details_long_avg_delta_info
                }
            )
        )
    }
}

/**
 * `min( Δ last , Δ short avg ) = Δ min`, the two averages = Δ min avg, or `max( … ) = Δ max`. The picked delta in the
 * delta colour, the others grey and crossed out. A tap on a delta tells its time range.
 */
@Composable
internal fun DeltaPickRow(pick: DeltaPick) {
    val delta = AapsTheme.generalColors.bgDelta
    var info by remember { mutableStateOf<DeltaKind?>(null) }
    EquationRow(compact = true) {
        EquationOp(if (pick.max) Op.MAX_OPEN else Op.MIN_OPEN)
        pick.terms.forEachIndexed { i, term ->
            if (i > 0) EquationOp(Op.COMMA)
            val used = i == pick.used
            val label = deltaLabel(term.kind)
            EquationTerm(
                value = term.value,
                label = label,
                // A value not taken keeps its colour; the line through it says it is not used
                color = delta,
                struck = !used,
                onClick = { info = term.kind },
                onClickLabel = stringResource(UiStrings.chip_details_what_is, label)
            )
        }
        EquationOp(Op.CLOSE)
        EquationOp(Op.EQUALS)
        val name = when {
            pick.max     -> UiStrings.chip_details_max_delta_label
            pick.average -> UiStrings.chip_details_min_avg_delta_label
            else         -> UiStrings.chip_details_min_delta_label
        }
        EquationTerm(pick.result, stringResource(name), delta, result = true)
    }
    info?.let { DeltaInfoDialog(it, onDismiss = { info = null }) }
}

/** `min BG − 0.5 × ( min BG − 40 ) = x`, then `max( x , LGS ) = low`. Opened from the low line. */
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
                EquationTerm(low.fromMinBg, stringResource(UiStrings.chip_details_low_label), limit, result = low.lgs == null, used = low.lgs == null)
            }
            EquationNote(stringResource(UiStrings.chip_details_low_note))
        }
        // max() as bars, as the other max() and min() steps: the higher one is used, the other crossed out (a tie keeps both)
        low.lgs?.let { lgs ->
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                SectionHeader(stringResource(UiStrings.chip_details_max_step), MaterialTheme.colorScheme.onSurface)
                StackedBarRows(low.resultFraction, limit, limitLabel = low.result, limitUsed = true, labelWeight = LOW_LABEL_WEIGHT) {
                    BarRow(
                        label = stringResource(UiStrings.chip_details_low_label),
                        value = low.fromMinBg,
                        segments = listOf(TrackSegment(0f, low.fromMinBgFraction, limit)),
                        emphasis = limit,
                        struck = low.fromMinBg != low.result,
                        keepColor = true,
                        labelWeight = LOW_LABEL_WEIGHT
                    )
                    BarRow(
                        label = stringResource(UiStrings.chip_details_lgs_threshold),
                        value = lgs,
                        segments = listOf(TrackSegment(0f, low.lgsFraction, limit)),
                        emphasis = limit,
                        struck = lgs != low.result,
                        keepColor = true,
                        labelWeight = LOW_LABEL_WEIGHT
                    )
                }
            }
        }
    }
}

/** The label width of the low limit bars: room for "LGS threshold". */
private const val LOW_LABEL_WEIGHT = 1.6f

/**
 * The SMB interval: the wait from the last bolus to the time the SMB may go, and where this run is in it. Always
 * drawn; grey when it did not hold the SMB back, empty when the time of the last bolus is not known.
 */
@Composable
internal fun SmbWaitBar(wait: SmbWait) {
    val insulin = if (wait.relevant) AapsTheme.elementColors.insulin else notUsedColor()
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val known = wait.lastBolus.isNotEmpty()
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        Text(wait.title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = quiet)
        BarTrack(
            segments = if (known) listOf(TrackSegment(0f, wait.elapsed, insulin), TrackSegment(wait.elapsed, 1f, insulin, style = SegmentStyle.LIGHT)) else emptyList(),
            moreMarkers = if (known) listOf(BarMarker(wait.elapsed, if (wait.relevant) MaterialTheme.colorScheme.onSurface else quiet, dashed = false)) else emptyList()
        )
        if (known) Row(modifier = Modifier.fillMaxWidth()) {
            Text(wait.lastBolus, style = MaterialTheme.typography.labelSmall, color = quiet, modifier = Modifier.weight(1f))
            Text(wait.smbFrom, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = insulin, textAlign = TextAlign.End)
        }
        if (known && wait.relevant) EquationNote(stringResource(UiStrings.chip_details_smb_next_run))
    }
}

/**
 * From the insulin needed to the SMB as four bars on one scale, so they keep their ratios: 0 at 12 % (one zero
 * line), the largest of needed and max SMB at the end. Needed, half, min(half, max SMB) and the SMB in pump steps, one
 * block per step; what the steps rounded away is dashed. In the insulin colours only when the SMB was given, else
 * grey: the sum as it would have been. Needed below 0: the needed bar striped and the other three empty with a
 * red glow.
 */
@Composable
private fun SmbFunnel(chain: SmbChain) {
    val grey = notUsedColor()
    val need = if (chain.given) bolusColor() else grey
    val smb = if (chain.given) smbColor() else grey
    // Max SMB in the colour of its minutes: UAM minutes or the normal SMB minutes
    val limit = if (!chain.given) grey else if (chain.uamMinutes) AapsTheme.generalColors.uamPrediction else MaterialTheme.colorScheme.onSurface
    // Not given (style B): plain grey bars, the SMB value struck through
    val light = if (chain.given) SegmentStyle.LIGHT else SegmentStyle.SOLID
    val stop = MaterialTheme.colorScheme.error
    val none = stringResource(UiStrings.chip_details_none_value)
    val worked = !chain.negative
    var showMax by remember { mutableStateOf(false) }

    /** The segments of the last three bars: empty with a red glow when needed is below 0. */
    fun rest(vararg parts: TrackSegment): List<TrackSegment> = if (worked) parts.toList() else listOf(TrackSegment(0f, 1f, stop, style = SegmentStyle.BLOCKED))
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        StackedBarRows(
            chain.maxFraction.takeIf { worked },
            limit,
            zeroFraction = chain.zero,
            limitLabel = if (worked && chain.maxSmb.isNotEmpty()) stringResource(UiStrings.chip_details_max, chain.maxSmb) else "",
            onLimitClick = { showMax = true },
            onLimitClickLabel = stringResource(UiStrings.chip_details_max_smb_how)
        ) {
            BarRow(
                label = stringResource(UiStrings.chip_details_needed),
                value = chain.needed,
                segments = listOf(
                    if (chain.negative) TrackSegment(chain.neededFraction, chain.zero, grey, style = SegmentStyle.NEGATIVE)
                    else TrackSegment(chain.zero, chain.neededFraction, need, style = light)
                )
            )
            BarRow(
                label = stringResource(UiStrings.chip_details_half),
                value = chain.half.takeIf { worked }.orEmpty().ifEmpty { none },
                segments = rest(TrackSegment(chain.zero, chain.halfFraction, need, style = light))
            )
            BarRow(
                label = stringResource(UiStrings.chip_details_max_smb),
                value = chain.limited.ifEmpty { none },
                segments = rest(
                    TrackSegment(chain.zero, chain.limitedFraction, need, style = light),
                    // The part of half that max SMB cut off: needed, not given
                    *listOfNotNull(TrackSegment(chain.limitedFraction, chain.halfFraction, need, style = SegmentStyle.CUT).takeIf { chain.cut }).toTypedArray()
                )
            )
            BarRow(
                label = stringResource(UiStrings.chip_details_pump_steps),
                value = chain.smb.ifEmpty { none },
                segments = rest(
                    TrackSegment(chain.zero, chain.smbFraction, smb, steps = chain.stepCount),
                    // What the pump steps rounded away
                    *listOfNotNull(TrackSegment(chain.smbFraction, chain.limitedFraction, grey, style = SegmentStyle.CUT).takeIf { chain.roundedDown.isNotEmpty() }).toTypedArray()
                ),
                valueBold = chain.given,
                valueStruck = !chain.given && chain.smb.isNotEmpty()
            )
        }
        if (worked) FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            // The dashed box is insulin that max SMB held back, not insulin that comes later
            if (chain.cut) LegendItem(stringResource(UiStrings.chip_details_not_given_label), need, SwatchStyle.DASHED_BOX)
            if (chain.roundedDown.isNotEmpty()) LegendItem(stringResource(UiStrings.chip_details_rounded_away, chain.roundedDown), grey, SwatchStyle.DASHED_BOX)
        }
    }
    if (showMax) MaxSmbDialog(chain, onDismiss = { showMax = false })
}

/**
 * How max SMB is made: `COB ÷ IC = insulin for COB`, then `IOB > insulin for COB` picks the UAM or the SMB minutes
 * (both settings on one row, the used one marked), then `minutes × basal ÷ 60` in full and a bar of how it is
 * rounded to 0.1 U. Opened from the max label.
 */
@Composable
private fun MaxSmbDialog(chain: SmbChain, onDismiss: () -> Unit) {
    val mealInsulin = stringResource(UiStrings.chip_details_meal_insulin)
    val uam = AapsTheme.generalColors.uamPrediction
    InfoDialog(stringResource(UiStrings.chip_details_max_smb), onDismiss) {
        EquationBox {
            if (chain.iob.isNotEmpty()) {
                // 1. The insulin for COB
                EquationRow(compact = true) {
                    EquationTerm(chain.cob, stringResource(CoreUiStrings.cob), AapsTheme.generalColors.cobPrediction)
                    EquationOp(Op.DIVIDE)
                    EquationTerm(chain.ic, stringResource(CoreUiStrings.ic_short))
                    EquationOp(Op.EQUALS)
                    EquationTerm(chain.mealInsulin, mealInsulin, result = true)
                }
                HorizontalDivider()
                // 2. Which minutes: IOB and the insulin for COB as bars, the one that decided in its colour
                val cob = AapsTheme.generalColors.cobPrediction
                StackedBarRows(null, cob, zeroFraction = chain.checkZero) {
                    BarRow(
                        stringResource(CoreUiStrings.iob), chain.iob, listOf(checkSegment(chain.checkZero, chain.iobFraction, iobColor())),
                        emphasis = iobColor().takeIf { chain.uamMinutes }
                    )
                    BarRow(
                        mealInsulin, chain.mealInsulin, listOf(checkSegment(chain.checkZero, chain.mealInsulinFraction, cob)),
                        emphasis = cob.takeIf { !chain.uamMinutes }
                    )
                }
                // IOB > insulin for COB (and IOB > 0) gives the UAM minutes
                EquationRow(compact = true) {
                    EquationTerm(chain.iob, stringResource(CoreUiStrings.iob), iobColor())
                    EquationOp(if (chain.uamMinutes) Op.GREATER else Op.LESS_EQUAL)
                    EquationTerm(chain.mealInsulin, mealInsulin)
                    EquationOp(Op.ARROW)
                    EquationTerm(chain.minutes, stringResource(if (chain.uamMinutes) UiStrings.chip_details_uam_minutes_label else UiStrings.chip_details_smb_minutes_label), if (chain.uamMinutes) uam else null, result = true)
                }
                EquationNote(stringResource(UiStrings.chip_details_uam_minutes_rule))
            }
            if (chain.smbMinutes.isNotEmpty() && chain.uamMinutesSetting.isNotEmpty()) MinutesChoice(chain)
            // 3. The basal is the algorithm's input: known on the master only
            if (chain.currentBasal.isNotEmpty() && chain.maxSmbExact.isNotEmpty()) {
                HorizontalDivider()
                EquationRow(compact = true) {
                    EquationTerm(chain.minutes, stringResource(UiStrings.chip_details_minutes_label), if (chain.uamMinutes) uam else null)
                    EquationOp(Op.TIMES)
                    EquationTerm(chain.currentBasal, stringResource(CoreUiStrings.basal), AapsTheme.elementColors.tempBasal)
                    EquationOp(Op.DIVIDE)
                    EquationOp("60")
                    EquationOp(Op.EQUALS)
                    EquationTerm(chain.maxSmbExact, stringResource(UiStrings.chip_details_max_smb_exact), result = true)
                }
                MaxSmbRounding(chain)
            }
            if (chain.steps.isNotEmpty() && chain.step.isNotEmpty()) EquationNote(stringResource(UiStrings.chip_details_smb_steps_note, chain.steps, chain.step))
            EquationNote(stringResource(UiStrings.chip_details_smb_not_max_basal))
        }
    }
}

/** A bar from [zero] to [to], striped back when below 0 (IOB can be). */
private fun checkSegment(zero: Float, to: Float, color: Color) =
    if (to >= zero) TrackSegment(zero, to, color) else TrackSegment(to, zero, color, style = SegmentStyle.NEGATIVE)

/** The exact max SMB and max SMB rounded to the nearest 0.1 U, in steps as the pump steps bar. */
@Composable
private fun MaxSmbRounding(chain: SmbChain) {
    val ink = MaterialTheme.colorScheme.onSurface
    StackedBarRows(chain.maxSmbRoundedFraction, limitColor(), zeroFraction = 0f) {
        BarRow(
            label = stringResource(UiStrings.chip_details_max_smb_exact),
            value = chain.maxSmbExact,
            segments = listOf(TrackSegment(0f, chain.maxSmbExactFraction, ink, style = SegmentStyle.LIGHT))
        )
        BarRow(
            label = stringResource(UiStrings.chip_details_max_smb),
            value = chain.maxSmb,
            segments = listOf(TrackSegment(0f, chain.maxSmbRoundedFraction, ink, steps = chain.maxSmbSteps)),
            valueBold = true
        )
    }
    EquationNote(stringResource(UiStrings.chip_details_max_smb_round_note))
}

/** The two max SMB minute settings on one row with a line between: the used one bold with a check, the other grey and struck. */
@Composable
private fun MinutesChoice(chain: SmbChain) {
    val quiet = notUsedColor()
    val uam = AapsTheme.generalColors.uamPrediction
    val ink = MaterialTheme.colorScheme.onSurface
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium), modifier = Modifier.height(IntrinsicSize.Min)) {
        listOf(
            Triple(UiStrings.chip_details_smb_minutes_short, chain.smbMinutes, !chain.uamMinutes),
            Triple(UiStrings.chip_details_uam_minutes_short, chain.uamMinutesSetting, chain.uamMinutes)
        ).forEachIndexed { i, (label, value, used) ->
            if (i > 0) VerticalDivider()
            val color = if (!used) quiet else if (label == UiStrings.chip_details_uam_minutes_short) uam else ink
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                if (used) Icon(Icons.Filled.Check, contentDescription = null, tint = color, modifier = Modifier.size(SMALL_ICON))
                Text(
                    stringResource(InterfacesStrings.confirmation_line, stringResource(label), stringResource(CoreUiStrings.format_mins, value.toInt())),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (used) FontWeight.Bold else null,
                    textDecoration = if (used) null else TextDecoration.LineThrough,
                    color = color,
                    maxLines = 1
                )
            }
        }
    }
}

/** Room for "naive + dev" and "UAM →". */
private const val EVENTUAL_LABEL_WEIGHT = 1.4f
