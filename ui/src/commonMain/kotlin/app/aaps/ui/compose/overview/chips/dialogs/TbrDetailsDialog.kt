package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.height
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.graphics.StrokeCap
import app.aaps.ui.compose.overview.graphs.createPredictionLine
import app.aaps.ui.compose.overview.graphs.createActualBasalLine
import app.aaps.ui.compose.overview.graphs.createProfileBasalLine
import app.aaps.ui.compose.overview.graphs.IN_RANGE_SHADE_ALPHA
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.common.Fill
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.SECOND_TIER_ALPHA

/** Shades of the temp basal colour for the profile and the algorithm basal bars. */
private const val PROFILE_ALPHA = 0.4f
private const val ALGORITHM_ALPHA = 0.7f

/** Alpha of the prediction lines, as on the overview graph. */
private const val PREDICTION_ALPHA = 0.6f

/** Alpha of the tint behind the guard row. */
private const val GUARD_BOX_ALPHA = 0.12f

/** Alpha of the area under the new temp in the basal chart. */
private const val NEW_TEMP_AREA_ALPHA = 0.3f

/** What the temp basal dialog shows. All values are display-ready. */
@Immutable
data class TbrDetailsUiState(
    /** The top lines, e.g. "Profile basal: 0.60 U/h", "Basal in algorithm: 0.89 U/h", (bold) "Temp basal: 0.00 U/h · 30 min". */
    val lines: List<DialogLine>,
    /** Profile basal in U/h, e.g. "0.60"; fraction of a scale a bit above max basal, the same for all bars. Null without a profile. */
    val profileBasal: BarValue? = null,
    /** Profile basal × autosens ratio in U/h, e.g. "0.89". Null when the loop result does not have it. */
    val algorithmBasal: BarValue? = null,
    /** Whether the temp was really set on the pump, or only suggested (open loop, loop paused, old result). */
    val tempSet: Boolean = false,
    /** The loop cancelled the temp basal: the profile basal runs. */
    val cancelled: Boolean = false,
    /** "SMB given: 0.30 U": the SMB state of this run in one line, in the colour of [smbTone]. */
    val smbLine: String = "",
    val smbTone: StateTone = StateTone.NEUTRAL,
    /** The rate without SMB and the rate with SMB. The one the loop used is [TbrOption.active]. */
    val noSmb: TbrOption = TbrOption(),
    val withSmb: TbrOption = TbrOption(),
    /** Where max basal is on the same scale, 0..1. */
    val maxBasalFraction: Float? = null,
    /** Max basal with unit, e.g. "2.0 U/h". */
    val maxBasal: String = "",
    /** Where the basal in the algorithm comes from: profile basal × ratio. Null when not known. */
    val basalSum: TbrBasalSum? = null,
    /** The BG predictions of this loop run. Null when there are none. */
    val prediction: PredictionChart? = null,
    /** What the temp basal of this run is, and why. */
    val state: StateBoxState? = null,
    /** The insulin needed. Null only when the run has no details. */
    val needed: TbrNeeded? = null,
    /** The "No SMB" panel: basal + 2 × needed. Null when this run did not make that sum: then [noSmbNote] says why. */
    val rate: TbrRate? = null,
    val noSmbNote: String = "",
    /** The "With SMB" panel. Null when the SMB part did not run: then [withSmbNote] says why. */
    val smbLowTemp: TbrSmbLowTemp? = null,
    val withSmbNote: String = "",
    /** The low BG guard. Null when the run did not store it. */
    val guard: TbrGuard? = null,
    /** The zero temp of low glucose suspend. Null on every other path. */
    val lowGuard: TbrLowGuard? = null,
    /** The low temp when eventual BG is below min BG. Null on every other path. */
    val lowTemp: TbrLowTemp? = null,
    /** The basal of the last hours and the new temp. Null when there is no basal history. */
    val basal: BasalChart? = null,
    /** The reason the algorithm gave, shown when no block explains the result. Empty otherwise. */
    val reason: String = "",
    /** The rate asked for was above max basal: the part that is not given. Null otherwise. */
    val notGiven: TbrNotGiven? = null,
    /** The SMB really given in this run, with unit, e.g. "0.30 U". Empty when none was given. */
    val smbGiven: String = "",
    /** Where max basal comes from, shown when the max basal value is tapped. Master only, null otherwise. */
    val maxBasalSource: MaxBasalSource? = null,
    /** Whether the run kept the running temp or set a new one. Empty when not known. */
    val runningTemp: String = "",
    /** The new temp over the next 2 h. Null when no new temp has a rate and a duration. */
    val result: TbrResult? = null,
    /** The colour of the decision line: the state title is its text. */
    val decisionTone: DecisionTone = DecisionTone.NEUTRAL
)

/**
 * The new temp as a strip over the next 120 min: [rateFraction] is its height, [durationFraction] its length,
 * [basalFraction] the dashed line of the basal in the algorithm. All 0..1. [text]: "0.45 U/h for 30 min".
 */
@Immutable
data class TbrResult(val rateFraction: Float, val basalFraction: Float?, val durationFraction: Float, val text: String)

/** The colour of a state box: green (allowed), red (blocked, low stop), the temp basal colour (a temp) or grey. */
enum class StateTone { GOOD, BAD, ACTIVE, NEUTRAL }

/** A state box: what happened ([title]) and why ([reason], may be empty). */
@Immutable
data class StateBoxState(val title: String, val reason: String, val tone: StateTone)

/**
 * One of the two rate options, "No SMB" and "With SMB". [bar] is null when the option has no rate in this run
 * ("–"). [info] are the lines of its popup.
 */
@Immutable
data class TbrOption(val bar: BarValue? = null, val active: Boolean = false, val info: List<String> = emptyList())

/**
 * `min( max basal allowed , 3 × max daily basal , 4 × current basal )`, as `DetermineBasalSMB.getMaxSafeBasal`.
 * Plain numbers in U/h; [used] is the index of the smallest (0, 1 or 2), the one used.
 */
@Immutable
data class MaxBasalSource(
    val allowed: String,
    val dailyFactor: String,
    val maxDaily: String,
    val fromDaily: String,
    val currentFactor: String,
    val current: String,
    val fromCurrent: String,
    val result: String,
    val used: Int
)

/** The rate asked for, above max basal. */
@Immutable
data class TbrNotGiven(
    /** Where the rate asked for is on the bar scale, 0..1. */
    val requestedFraction: Float,
    /** The insulin of 30 min above max basal, with unit, e.g. "0.31 U". */
    val amount: String
)

/** "Guard x ≥ low y → no stop for low BG", or "<" and a zero temp. Plain numbers in the BG unit. */
@Immutable
data class TbrGuard(
    /** The lowest BG of the guard (minGuardBG), e.g. "6.4". One more decimal when both round to the same. */
    val guardBg: String,
    /** The low limit it is compared with, e.g. "3.5". */
    val low: String,
    /** False when the run set the zero temp of low glucose suspend (also when BG, not the guard, was low). */
    val allowed: Boolean = true,
    /** True when the guard is below the low limit: the sign "<". */
    val below: Boolean = !allowed,
    /** What the run did, e.g. "zero temp". */
    val result: String = ""
)

/**
 * The basal chart, drawn like the basal on the overview BG graph: profile dotted, delivered as a step line
 * with a light area. Step points hold their value until the next point. Fractions of the plot.
 */
@Immutable
data class BasalChart(
    /** Profile basal, oldest first, up to the end of the new temp. */
    val profile: List<ChartPoint>,
    /** Delivered basal (temps and profile), oldest first, up to now. */
    val delivered: List<ChartPoint>,
    /** Where now is, 0..1. */
    val nowX: Float,
    /** Where the new temp ends (now + its duration), 0..1. */
    val newTempEndX: Float,
    /** Height of the new temp, 0..1. Null when no new temp was set: then no new segment is drawn. */
    val newTempY: Float? = null,
    /** The new temp with unit, e.g. "0 U/h". */
    val newTempRate: String = "",
    /** Its duration, e.g. "30 min". */
    val newTempDuration: String = "",
    /** SMB path only: height of the rate without SMB, drawn as a dashed outline. Null on other paths. */
    val noSmbY: Float? = null,
    /** That rate, plain number in U/h, e.g. "2.0". */
    val noSmbRate: String = "",
    /** Time labels, e.g. "−3h", "now". */
    val xTicks: List<ScaleTick>,
    /** Rate labels in U/h; the top one is the top of the chart. */
    val yTicks: List<ScaleTick>
)

/**
 * Low glucose suspend: `guard < low → zero temp`, `( target − guard ) ÷ ISF = U to make up`, which sets how long
 * the zero temp lasts. Plain numbers in the BG unit and U.
 */
@Immutable
data class TbrLowGuard(
    /** The guard (minGuardBG), or BG when BG itself is below the low limit ([isBg]). */
    val value: String,
    val isBg: Boolean,
    val low: String,
    val target: String,
    /** minGuardBG: the undershoot is always taken from it, also when BG is the reason. */
    val guard: String,
    val isf: String,
    /** ( target − guard ) ÷ ISF in U, e.g. "0.85". */
    val worstCase: String,
    /** Current basal in U/h, e.g. "0.60". On a client its own profile basal, e.g. "≈ 0.60". */
    val basal: String,
    /** The zero temp duration, e.g. "60 min". */
    val duration: String
)

/**
 * Eventual BG below min BG: `2 × ( eventual − target ) ÷ ISF = needed`, `basal + 2 × needed = rate`. Plain
 * numbers; [needed][insulinReq] is negative.
 */
@Immutable
data class TbrLowTemp(
    val eventual: String,
    val target: String,
    val isf: String,
    /** minDelta ÷ expected delta when BG falls only a little, e.g. "0.40". Null when not used. */
    val deltaFactor: String? = null,
    val insulinReq: String,
    val approx: Boolean = false,
    val basal: String,
    /** basal + 2 × needed, after round_basal, e.g. "-0.62". */
    val rate: String,
    val rateApprox: Boolean = false,
    /** The rate set, e.g. "0.00". */
    val result: String,
    /** Its duration, e.g. "30 min". */
    val duration: String,
    /** True when the rate was 0 or less: a zero temp. */
    val zeroTemp: Boolean
)

/** `profile basal × ratio = basal in algorithm`. Plain numbers in U/h; the ratio without unit. */
@Immutable
data class TbrBasalSum(
    val profile: String,
    val ratio: String,
    /** What the ratio is: "Autosens", "TDD ratio", "Temporary target" or "Ratio". */
    val ratioLabel: String,
    val algorithm: String,
    /** True when round_basal makes the shown numbers not give [algorithm] exactly: "≈". */
    val approx: Boolean = false
)

/**
 * `( Pred ↓ − target ) ÷ ISF = needed`, or on the low path `2 × ( eventual − target ) ÷ ISF = needed`.
 * Plain numbers in the BG unit and U; needed can be negative.
 */
@Immutable
data class TbrNeeded(
    /** min(minPredBG, eventualBG) in the BG unit, e.g. "9.6"; eventual BG on the low path. */
    val lowest: String,
    /** Target in the BG unit, e.g. "4.8". */
    val target: String,
    /** The sens used for insulinReq in the BG unit (future sens with dynamic ISF), e.g. "5.6". */
    val isf: String,
    /** Insulin required in U, before the max IOB limit, plain number, e.g. "0.86". */
    val insulinReq: String,
    /** The insulin used on, with unit, e.g. "0.86 U": after the max IOB limit when there is one. */
    val insulinReqText: String,
    /** True when rounding makes the shown numbers not give [insulinReq] exactly: "≈". */
    val approx: Boolean = false,
    /** insulinReq after the max IOB limit (max IOB − IOB) in U, e.g. "0.40". Null when max IOB did not cut it. */
    val maxIobCap: String? = null,
    /** The low path: `2 × min(0, ( eventual − target ) ÷ ISF )`, with [deltaFactor] when BG falls only a little. */
    val lowPath: Boolean = false,
    val deltaFactor: String? = null,
    /** True when eventual BG is lower than Pred ↓, so the sum uses eventual BG. */
    val lowestIsEventual: Boolean = false,
    /** False when the run returned before this sum: it is worked out for the dialog and not used. */
    val used: Boolean = true,
    /** How Pred ↓ is made, shown on a tap. Null when not known. */
    val predLow: PredLowSource? = null
)

/** Which branch of `DetermineBasalSMB` made Pred ↓ before the average lid. */
enum class PredLowBranch {

    /** No carbs, UAM off: IOB ↓. */
    IOB,

    /** Carbs, UAM off: max( IOB ↓ , COB ↓ ). */
    IOB_COB,

    /** Carbs, UAM on: max( IOB ↓ , COB ↓ , blend ). */
    IOB_COB_BLEND,

    /** Carbs absorbed, UAM on: ZT·UAM ↓. */
    ZT_UAM,

    /** Carbs absorbed, UAM off: the guard. */
    GUARD,

    /** No carbs, UAM on: max( IOB ↓ , ZT·UAM ↓ ). */
    IOB_ZT_UAM
}

/** The parts of Pred ↓ (minPredBG). Plain numbers in the BG unit; shares as percent, e.g. "43%". */
@Immutable
data class PredLowSource(
    val branch: PredLowBranch,
    val iob: String,
    val cob: String? = null,
    val ztUam: String? = null,
    val blend: String? = null,
    val carbsShare: String? = null,
    val restShare: String? = null,
    val guard: String? = null,
    /** The branch result, before the average lid. */
    val mix: String,
    val avg: String,
    /** min( mix , avg ). */
    val afterAvg: String,
    /** The last COB value above the highest IOB value up to then (not the highest COB value), when it made Pred ↓ lower. */
    val maxCob: String? = null,
    val minPred: String,
    val eventual: String,
    /** min( Pred ↓ , eventual ): what the needed sum uses. */
    val lowest: String,
    /** How the average is made in this run, one note each. */
    val avgNotes: List<String> = emptyList()
)

/** `basal + needed × 2 = rate`, then the max basal cap. Plain numbers. */
@Immutable
data class TbrRate(
    /** Basal in the algorithm (profile × ratio) in U/h, e.g. "0.89". */
    val basal: String,
    /** Insulin required in U, e.g. "0.86". */
    val insulinReq: String,
    /** basal + 2 × insulinReq in U/h, after rounding, e.g. "2.61". */
    val rate: String,
    /** Max basal in U/h when the rate was cut to it, e.g. "2.0". Null when it was not. */
    val cappedAt: String? = null,
    /** True when rounding makes the shown numbers not give [rate] exactly: "≈". */
    val approx: Boolean = false,
    /** 2 × insulinReq in U/h, e.g. "1.72". */
    val twiceNeeded: String = "",
    /** The basal and the rate (before max basal) on the scale of the rate bars, 0..1. */
    val basalFraction: Float = 0f,
    val rateFraction: Float = 0f
)

/** SMB path: `avg( naive , IOB ↓ ) < target → low temp`. Plain numbers; fractions 0..1 of one BG line. */
@Immutable
data class TbrSmbLowTemp(
    /** Naive eventual BG in the BG unit, e.g. "1.6". */
    val naive: String,
    /** Lowest BG of the IOB prediction in the BG unit, e.g. "3.2". */
    val minIob: String,
    /** Target in the BG unit, e.g. "4.8". */
    val target: String,
    /** The rate the algorithm set in U/h, e.g. "0.00". Empty when it kept the running temp. */
    val rate: String,
    /** Its duration, e.g. "30 min". */
    val duration: String,
    /** avg( naive , IOB ↓ ), e.g. "2.4". */
    val average: String = "",
    val naiveFraction: Float = 0f,
    val minIobFraction: Float = 0f,
    val averageFraction: Float = 0f,
    val targetFraction: Float = 0f,
    /** True when the average is below target: the sign "<". */
    val belowTarget: Boolean = true,
    /** True when the SMB part set its low temp ([rate], [duration]). */
    val lowTempSet: Boolean = true,
    /** True when the run went on to the same high temp as without SMB. */
    val sameAsNoSmb: Boolean = false,
    /** Why there is no low temp although the average is below target. Empty otherwise. */
    val note: String = "",
    /** "Held back: 0.50 U = 60 min of profile basal". Empty when not stored. */
    val heldBack: String = "",
    /** "Low temp for 30 min: 0.45 U/h", when less than 30 min are held back. Empty otherwise. */
    val lowTempRate: String = ""
)

/** The BG predictions chart. All positions are fractions of the plot; an empty list is a missing curve. */
@Immutable
data class PredictionChart(
    val iob: List<ChartPoint>,
    val zt: List<ChartPoint>,
    val cob: List<ChartPoint>,
    val uam: List<ChartPoint>,
    /** Height of the target, 0..1. */
    val targetY: Float,
    /** Bottom and top of the in-range shade, 0..1. */
    val rangeLowY: Float,
    val rangeHighY: Float,
    /** Marked points of the curves: eventual, lowest and lowest after the start time. */
    val markers: List<PredictionMarker>,
    /** The start lines of the lowest values of Pred ↓. */
    val starts: List<PredictionStart> = emptyList(),
    /** Time labels, e.g. "now", "+1h" … "+4h". The last one is also read by the screen reader. */
    val xTicks: List<ScaleTick>,
    /** BG labels, e.g. "4", "10", "16". */
    val yTicks: List<ScaleTick>,
    /** Target, plain number in the BG unit, e.g. "4.8". */
    val target: String,
    /** The popup of the target: the target and the range it is the middle of. */
    val targetInfo: String = "",
    /** Lowest predicted BG (minPredBG), e.g. "9.6". */
    val lowest: String,
    /** Eventual BG, e.g. "16.0". */
    val eventual: String,
    /** The naive eventual BG: a marker and a popup with how it is made. Null when it is not shown. */
    val naive: NaiveEventual? = null,
    /** Height of the low BG limit the guard is compared with, 0..1, and its value. Null when not known. */
    val lowY: Float? = null,
    val low: String = "",
    /** How the low limit is made, shown when it is tapped. Null when not known. */
    val lowSource: SmbLowSource? = null,
    /** Top of the striped strip under the floor (2.5 mmol/L), 0..1: marks below the floor sit in it. Null when none is. */
    val floorY: Float? = null,
    /** True for the full range view: no floor, the lines before the clamp, a taller chart. */
    val fullRange: Boolean = false,
    /** The full range view of the same run. Null when it would show nothing more. */
    val full: PredictionChart? = null
)

/** Naive eventual BG: `BG − IOB × ISF ≈ naive`. Plain numbers in the BG unit and U. */
@Immutable
data class NaiveEventual(
    /** Where the marker is drawn (at the end of the chart). */
    val point: ChartPoint,
    /** BG now, e.g. "6.7". */
    val bg: String,
    /** IOB in U, e.g. "0.92". */
    val iob: String,
    /** The ISF used, e.g. "5.6". */
    val isf: String,
    /** The naive eventual BG, e.g. "1.6". */
    val value: String,
    /** True when it is below the floor of the chart: drawn in the strip. */
    val belowFloor: Boolean = false
)

/** Which prediction a curve or marker belongs to; picks its colour. */
enum class PredictionCurve { IOB, ZT, COB, UAM }

/** What a marker of a prediction line marks. */
enum class MarkerKind {

    /** The last value (dot, "→"). */
    EVENTUAL,

    /** The lowest value of the whole line (ring, "↓"): what the guard is made of. */
    LOWEST,

    /** The lowest value after the start time (triangle): what Pred ↓ is made of. */
    LOWEST_AFTER_START
}

/** One marked point of a prediction curve, shared by two curves with the same value there ([second]). */
@Immutable
data class PredictionMarker(
    val point: ChartPoint,
    /** The BG, plain number in the BG unit, e.g. "9.6". */
    val value: String,
    val kind: MarkerKind,
    val curve: PredictionCurve,
    val second: PredictionCurve? = null,
    /** The full name, for the popup, e.g. "COB: lowest after 90 min". */
    val name: String = "",
    /** True when the drawn line does not have this value: the mark is at the end, at its own height. */
    val offLine: Boolean = false,
    /** True when it is below the floor of the chart: drawn in the strip. */
    val belowFloor: Boolean = false,
    /** True when the algorithm stored 39 mg/dL (2.2 mmol/L) here: the true value can be lower. */
    val storedClamped: Boolean = false
)

/** A start line of the lowest values of Pred ↓, with its short [label] and its popup [info]. [uam]: the line of UAM, else of IOB and COB. */
@Immutable
data class PredictionStart(val x: Float, val label: String, val info: String, val uam: Boolean = false)

/** Faint shade of the rate option the loop did not use. */
private const val OPTION_FAINT_ALPHA = 0.3f

/**
 * Temp basal dialog: the state of this run, the predictions, then the steps of the code (① low BG guard,
 * ② eventual BG, ③ checks that keep the basal, ④ insulin needed, ⑤ the two routes, ⑥ the running temp), the new
 * temp as a strip, the decision line and the basal chart. Every step is always there; one that does not apply
 * to this run says so.
 */
@Composable
fun TbrDetailsDialog(state: TbrDetailsUiState, onDismiss: () -> Unit) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val limit = limitColor()
    var info by remember { mutableStateOf<PredictionInfo?>(null) }
    var showMaxBasal by remember { mutableStateOf(false) }
    var showBasalSum by remember { mutableStateOf(false) }
    var option by remember { mutableStateOf<Pair<String, TbrOption>?>(null) }
    var showLow by remember { mutableStateOf(false) }
    ChipDetailsDialog(title = stringResource(CoreUiStrings.temp_basal), lines = state.lines, onDismiss = onDismiss) {
        // What the loop did and why, before the details
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            state.state?.let { StateBox(it) }
            if (!state.tempSet && !state.cancelled) EquationNote(stringResource(UiStrings.chip_details_not_set_note))
            if (state.cancelled) EquationNote(stringResource(UiStrings.chip_details_temp_cancelled))
        }
        state.prediction?.let { chart -> PredictionSection(chart, onInfo = { info = it }) }
        // ① The low BG guard: below it the loop sets a zero temp
        TbrStep {
            CheckRow("1", stringResource(UiStrings.chip_details_tbr_step_guard), state.guard?.let { state.lowGuard == null })
            state.guard?.let {
                GuardRow(
                    guardBg = it.guardBg,
                    low = it.low,
                    allowed = it.allowed,
                    below = it.below,
                    result = it.result,
                    onLowClick = if (state.prediction?.lowSource != null) ({ showLow = true }) else null
                )
            }
            state.lowGuard?.let { LowGuardSteps(it) }
        }
        // ② Eventual BG below min BG: a low temp
        TbrStep {
            CheckRow("2", stringResource(UiStrings.chip_details_tbr_step_eventual), if (state.lowTemp != null) false else null)
            state.lowTemp?.let { LowTempRate(it) }
        }
        // ③ The checks that keep the basal: then there is no sum
        TbrStep {
            CheckRow("3", stringResource(UiStrings.chip_details_tbr_step_basal), null)
            if (state.rate == null && state.lowTemp == null && state.noSmbNote.isNotEmpty()) EquationNote(state.noSmbNote)
        }
        // ④ The insulin needed
        TbrStep {
            CheckRow("4", stringResource(UiStrings.chip_details_needed), null)
            state.needed?.let { NeededCard(it) }
        }
        // ⑤ The two routes: the one the loop used is bold, the other grey and crossed out
        TbrStep {
            CheckRow("5", stringResource(UiStrings.chip_details_tbr_step_routes), null)
            if (state.smbLine.isNotEmpty()) EquationNote(state.smbLine, toneColor(state.smbTone))
            val noSmbLabel = noSmbLabel()
            val withSmbLabel = stringResource(UiStrings.chip_details_with_smb)
            val basal = basalColor()
            val basalText = basalTextColor()
            StackedBarRows(state.maxBasalFraction, limit) {
                // The profile basal is only a reference: grey, never crossed out
                state.profileBasal?.let { BarRow(stringResource(CoreUiStrings.profile), it, tempBasal.copy(alpha = PROFILE_ALPHA)) }
                // A tap on "Algorithm" shows how the basal in the algorithm is made
                state.algorithmBasal?.let {
                    BarRow(
                        label = stringResource(UiStrings.chip_details_algorithm),
                        bar = it,
                        color = tempBasal.copy(alpha = ALGORITHM_ALPHA),
                        onLabelClick = if (state.basalSum != null) ({ showBasalSum = true }) else null,
                        onLabelClickLabel = stringResource(UiStrings.chip_details_basal_how)
                    )
                }
                listOf(noSmbLabel to state.noSmb, withSmbLabel to state.withSmb).forEach { (label, it) ->
                    BarRow(
                        label = label,
                        value = it.bar?.text?.let { text -> if (it.active) stringResource(UiStrings.chip_details_option_used, text) else text }
                            ?: stringResource(UiStrings.chip_details_none_value),
                        segments = buildList {
                            val bar = it.bar ?: return@buildList
                            add(TrackSegment(0f, bar.fraction, if (it.active) basal else basal.copy(alpha = OPTION_FAINT_ALPHA)))
                            state.notGiven?.takeIf { _ -> it.active }?.let { ng -> add(TrackSegment(state.maxBasalFraction ?: 1f, ng.requestedFraction, basal, outline = true)) }
                        },
                        onLabelClick = { option = label to it },
                        onLabelClickLabel = stringResource(UiStrings.chip_details_what_is, label),
                        emphasis = basalText,
                        struck = !it.active
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MaxBasalText(state) { showMaxBasal = true }
                state.notGiven?.let {
                    Text(
                        text = stringResource(UiStrings.chip_details_not_given, it.amount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End
                    )
                }
            }
            // The sum of each route; the one not used is grey
            Column(
                modifier = Modifier.alpha(if (state.noSmb.active) 1f else UNUSED_ROUTE_ALPHA),
                verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
            ) {
                SectionHeader(noSmbLabel, basalText)
                val rate = state.rate
                when {
                    rate != null                 -> RateSumBar(rate, state, onBasalClick = if (state.basalSum != null) ({ showBasalSum = true }) else null)
                    state.noSmbNote.isNotEmpty() -> EquationNote(state.noSmbNote)
                    else                         -> EquationNote(stringResource(UiStrings.chip_details_not_calculated))
                }
            }
            Column(
                modifier = Modifier.alpha(if (state.withSmb.active) 1f else UNUSED_ROUTE_ALPHA),
                verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
            ) {
                SectionHeader(withSmbLabel, basalText)
                state.smbLowTemp?.let {
                    SmbLowTempBar(it, smbGiven = state.smbGiven.isNotEmpty())
                    if (it.heldBack.isNotEmpty()) EquationNote(it.heldBack)
                    if (it.lowTempRate.isNotEmpty()) EquationNote(it.lowTempRate)
                } ?: EquationNote(state.withSmbNote)
            }
        }
        // ⑥ Keep the running temp or set the new one
        TbrStep {
            CheckRow("6", stringResource(UiStrings.chip_details_tbr_step_running), null)
            if (state.runningTemp.isNotEmpty()) EquationNote(state.runningTemp)
        }
        state.result?.let { ResultStrip(it) }
        state.state?.let { DecisionLine(it.title, state.decisionTone) }
        state.basal?.let { BasalSection(it) }
        if (state.reason.isNotEmpty()) ReasonBox(state.reason)
    }
    info?.let { PredictionInfoDialog(it, state.prediction?.naive, onDismiss = { info = null }) }
    state.maxBasalSource?.let { if (showMaxBasal) MaxBasalDialog(it, onDismiss = { showMaxBasal = false }) }
    state.basalSum?.let { if (showBasalSum) BasalSumDialog(it, onDismiss = { showBasalSum = false }) }
    state.prediction?.lowSource?.let { if (showLow) LowSourceDialog(it, onDismiss = { showLow = false }) }
    option?.let { (title, it) ->
        InfoDialog(title, onDismiss = { option = null }) {
            it.info.forEach { line -> EquationNote(line) }
        }
    }
}

/** One step of the temp basal chain. */
@Composable
private fun TbrStep(content: @Composable ColumnScope.() -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium), content = content)

/** Shade of the route the loop did not use. */
private const val UNUSED_ROUTE_ALPHA = 0.45f

/** Height of the strip of the new temp. */
private val RESULT_STRIP_HEIGHT = 36.dp

/**
 * The new temp over the next 2 h: a block as high as the rate and as long as the duration. The dashed line is
 * the basal in the algorithm; below it, the part the temp holds back is grey and dashed.
 */
@Composable
private fun ResultStrip(result: TbrResult) {
    val fill = basalColor()
    val line = MaterialTheme.colorScheme.onSurface
    val grey = notUsedColor()
    val track = MaterialTheme.colorScheme.surfaceContainerLow
    Column(
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.small),
        modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = result.text }
    ) {
        SectionHeader(stringResource(UiStrings.chip_details_tbr_result), basalTextColor(), value = result.text)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(RESULT_STRIP_HEIGHT)
                .clip(MaterialTheme.shapes.small)
                .background(track)
        ) {
            val width = size.width * result.durationFraction
            val left = if (layoutDirection == LayoutDirection.Rtl) size.width - width else 0f
            val top = size.height * (1f - result.rateFraction)
            drawRect(fill, Offset(left, top), Size(width, size.height - top))
            result.basalFraction?.let { b ->
                val y = size.height * (1f - b)
                if (y < top) drawRect(grey, Offset(left, y), Size(width, top - y), style = Stroke(CHART_STROKE.toPx(), pathEffect = dashEffect()))
                drawLine(line, Offset(0f, y), Offset(size.width, y), CHART_STROKE.toPx(), pathEffect = dashEffect())
            }
        }
    }
}

@Composable
private fun noSmbLabel(): String = stringResource(UiStrings.chip_details_no_smb)

/** The colour of a [StateTone]. */
@Composable
internal fun toneColor(tone: StateTone): Color = when (tone) {
    StateTone.GOOD    -> AapsTheme.generalColors.bgInRange
    StateTone.BAD     -> MaterialTheme.colorScheme.error
    StateTone.ACTIVE  -> AapsTheme.elementColors.tempBasal
    StateTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
}

/** What happened in this run and why: a tinted box with a check (good), a cross (bad) or no sign. [color] replaces the colour of the tone. */
@Composable
internal fun StateBox(state: StateBoxState, color: Color? = null) {
    val tint = color ?: toneColor(state.tone)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(tint.copy(alpha = GUARD_BOX_ALPHA))
            .padding(AapsSpacing.medium)
    ) {
        when (state.tone) {
            StateTone.GOOD -> Icon(Icons.Default.Check, contentDescription = null, tint = tint)
            StateTone.BAD  -> Icon(Icons.Default.Close, contentDescription = null, tint = tint)
            else           -> Unit
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(state.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = tint)
            if (state.reason.isNotEmpty()) Text(state.reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The insulin needed with its notes; a tap on Pred ↓ shows how it is made. The same in the SMB and the temp basal dialog. */
@Composable
internal fun NeededCard(needed: TbrNeeded) {
    var showPredLow by remember { mutableStateOf(false) }
    EquationBox {
        NeededRow(needed, onLowestClick = if (needed.predLow != null) ({ showPredLow = true }) else null)
        if (needed.deltaFactor != null) EquationNote(stringResource(UiStrings.chip_details_delta_factor_note))
        if (!needed.used) EquationNote(stringResource(UiStrings.chip_details_needed_not_used))
    }
    needed.predLow?.let { if (showPredLow) PredLowDialog(it, onDismiss = { showPredLow = false }) }
}

/** How Pred ↓ is made: the branch of `DetermineBasalSMB`, then the average lid, then the COB lid. */
@Composable
private fun PredLowDialog(p: PredLowSource, onDismiss: () -> Unit) {
    val iobColor = AapsTheme.generalColors.iobPrediction
    val cobColor = AapsTheme.generalColors.cobPrediction
    val uamColor = AapsTheme.generalColors.uamPrediction
    val iobLow = stringResource(UiStrings.chip_details_marker_lowest_name, stringResource(CoreUiStrings.iob))
    val cobLow = stringResource(UiStrings.chip_details_marker_lowest_name, stringResource(CoreUiStrings.cob))
    val ztUamLow = stringResource(UiStrings.chip_details_zt_uam_low)
    val blendLabel = stringResource(UiStrings.chip_details_blend)
    val predLow = stringResource(UiStrings.chip_details_pred_low)
    InfoDialog(stringResource(UiStrings.chip_details_pred_low_how), onDismiss) {
        // The result first, in one line; the steps below are for who wants to follow them
        EquationNote(stringResource(UiStrings.chip_details_pred_low_result, p.minPred))
        EquationBox {
            // The blend of COB and ZT·UAM, when that branch was taken
            if (p.branch == PredLowBranch.IOB_COB_BLEND && p.blend != null && p.cob != null && p.ztUam != null) {
                EquationRow(compact = true) {
                    p.carbsShare?.let {
                        EquationTerm(it, stringResource(UiStrings.chip_details_carbs_left_label))
                        EquationOp(Op.TIMES)
                    }
                    EquationTerm(p.cob, cobLow, cobColor)
                    EquationOp(Op.PLUS)
                    p.restShare?.let {
                        EquationTerm(it, stringResource(UiStrings.chip_details_rest_label))
                        EquationOp(Op.TIMES)
                    }
                    EquationTerm(p.ztUam, ztUamLow, uamColor)
                    EquationOp(Op.APPROX)
                    EquationTerm(p.blend, blendLabel, result = true)
                }
            }
            EquationRow(compact = true) {
                when (p.branch) {
                    PredLowBranch.IOB           -> EquationTerm(p.iob, iobLow, iobColor)
                    PredLowBranch.GUARD         -> EquationTerm(p.guard.orEmpty(), stringResource(UiStrings.chip_details_guard_label))
                    PredLowBranch.ZT_UAM        -> EquationTerm(p.ztUam.orEmpty(), ztUamLow, uamColor)
                    PredLowBranch.IOB_COB       -> {
                        EquationOp(Op.MAX_OPEN)
                        EquationTerm(p.iob, iobLow, iobColor)
                        EquationOp(Op.COMMA)
                        EquationTerm(p.cob.orEmpty(), cobLow, cobColor)
                        EquationOp(Op.CLOSE)
                    }
                    PredLowBranch.IOB_COB_BLEND -> {
                        EquationOp(Op.MAX_OPEN)
                        EquationTerm(p.iob, iobLow, iobColor)
                        EquationOp(Op.COMMA)
                        EquationTerm(p.cob.orEmpty(), cobLow, cobColor)
                        EquationOp(Op.COMMA)
                        EquationTerm(p.blend.orEmpty(), blendLabel)
                        EquationOp(Op.CLOSE)
                    }
                    PredLowBranch.IOB_ZT_UAM    -> {
                        EquationOp(Op.MAX_OPEN)
                        EquationTerm(p.iob, iobLow, iobColor)
                        EquationOp(Op.COMMA)
                        EquationTerm(p.ztUam.orEmpty(), ztUamLow, uamColor)
                        EquationOp(Op.CLOSE)
                    }
                }
                EquationOp(Op.EQUALS)
                EquationTerm(p.mix, predLow, result = true)
            }
            // The average lid: Pred ↓ may not be above the average of the eventual values
            EquationRow(compact = true) {
                EquationOp(Op.MIN_OPEN)
                EquationTerm(p.mix, predLow)
                EquationOp(Op.COMMA)
                EquationTerm(p.avg, stringResource(UiStrings.chip_details_average))
                EquationOp(Op.CLOSE)
                EquationOp(Op.EQUALS)
                EquationTerm(p.afterAvg, predLow, result = p.maxCob == null)
            }
            p.maxCob?.let {
                EquationRow(compact = true) {
                    EquationOp(Op.MIN_OPEN)
                    EquationTerm(p.afterAvg, predLow)
                    EquationOp(Op.COMMA)
                    EquationTerm(it, stringResource(UiStrings.chip_details_cob_max), cobColor)
                    EquationOp(Op.CLOSE)
                    EquationOp(Op.EQUALS)
                    EquationTerm(p.minPred, predLow, result = true)
                }
            }
            // The needed sum takes the lower of Pred ↓ and eventual BG
            EquationRow(compact = true) {
                EquationOp(Op.MIN_OPEN)
                EquationTerm(p.minPred, predLow)
                EquationOp(Op.COMMA)
                EquationTerm(p.eventual, stringResource(UiStrings.chip_details_eventual))
                EquationOp(Op.CLOSE)
                EquationOp(Op.EQUALS)
                EquationTerm(p.lowest, stringResource(UiStrings.chip_details_lowest), result = true)
            }
            EquationNote(stringResource(UiStrings.chip_details_pred_low_note))
            if (p.ztUam != null && p.branch in listOf(PredLowBranch.IOB_COB_BLEND, PredLowBranch.ZT_UAM, PredLowBranch.IOB_ZT_UAM)) EquationNote(stringResource(UiStrings.chip_details_zt_uam_note))
            p.avgNotes.forEach { EquationNote(it) }
            if (p.maxCob != null) EquationNote(stringResource(UiStrings.chip_details_cob_max_note))
        }
    }
}

/** "max 2.0 U/h" under the rate bars; a tap shows how max basal is made (master only). */
@Composable
private fun MaxBasalText(state: TbrDetailsUiState, onClick: () -> Unit) {
    val source = state.maxBasalSource
    Text(
        text = if (state.maxBasal.isEmpty()) "" else stringResource(UiStrings.chip_details_max, state.maxBasal),
        style = MaterialTheme.typography.labelSmall,
        color = limitColor(),
        textDecoration = if (source != null) TextDecoration.Underline else null,
        modifier = if (source != null) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(UiStrings.chip_details_max_basal_how), onClick = onClick) else Modifier
    )
}

/**
 * Step 2 as one bar: the basal, then 2 × needed on top, the max basal line and the part above it that is
 * not given as an empty dashed box. A tap on "Rate" shows the sum, a tap on "Basal" where the basal comes from.
 */
@Composable
private fun RateSumBar(rate: TbrRate, state: TbrDetailsUiState, onBasalClick: (() -> Unit)?) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val limit = limitColor()
    val max = state.maxBasalFraction
    val given = if (max != null && rate.cappedAt != null) minOf(rate.rateFraction, max) else rate.rateFraction
    var showSum by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        BarRow(
            label = stringResource(UiStrings.chip_details_rate),
            value = rate.cappedAt ?: rate.rate,
            segments = buildList {
                add(TrackSegment(0f, rate.basalFraction, tempBasal.copy(alpha = ALGORITHM_ALPHA)))
                // A negative needed takes basal off: the rate is not below 0
                if (given >= rate.basalFraction) add(TrackSegment(rate.basalFraction, given, tempBasal))
                else add(TrackSegment(given, rate.basalFraction, tempBasal, style = SegmentStyle.CUT))
                if (rate.cappedAt != null && max != null) add(TrackSegment(max, rate.rateFraction, tempBasal, outline = true))
            },
            markerFraction = max,
            markerColor = limit,
            valueBold = true,
            onLabelClick = { showSum = true },
            onLabelClickLabel = stringResource(UiStrings.chip_details_rate_how)
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            LegendItem(
                text = stringResource(UiStrings.chip_details_name_value, stringResource(CoreUiStrings.basal), rate.basal),
                color = tempBasal.copy(alpha = ALGORITHM_ALPHA),
                onClick = onBasalClick,
                onClickLabel = stringResource(UiStrings.chip_details_basal_how)
            )
            LegendItem(stringResource(UiStrings.chip_details_twice_needed, rate.twiceNeeded), tempBasal)
            if (rate.cappedAt != null) LegendItem(stringResource(UiStrings.chip_details_not_given_label), tempBasal, SwatchStyle.DASHED_BOX)
            if (state.maxBasal.isNotEmpty()) LegendItem(stringResource(UiStrings.chip_details_max, state.maxBasal), limit, SwatchStyle.DASHED_LINE)
        }
    }
    if (showSum) InfoDialog(stringResource(UiStrings.chip_details_rate), onDismiss = { showSum = false }) {
        EquationBox {
            EquationRow(compact = true) {
                EquationTerm(rate.basal, stringResource(CoreUiStrings.basal), tempBasal)
                EquationOp(Op.PLUS)
                EquationTerm(rate.insulinReq, stringResource(UiStrings.chip_details_needed), AapsTheme.elementColors.insulin)
                EquationOp(Op.TIMES_2)
                EquationOp(if (rate.approx) Op.APPROX else Op.EQUALS)
                EquationTerm(
                    value = rate.rate,
                    label = stringResource(CoreUiStrings.units_insulin_rate),
                    color = tempBasal,
                    result = rate.cappedAt == null
                )
                rate.cappedAt?.let {
                    EquationOp(Op.ARROW)
                    EquationTerm(it, stringResource(UiStrings.chip_details_max_label), result = true, limit = true)
                }
            }
            EquationNote(stringResource(UiStrings.chip_details_rate_floor_note))
        }
    }
}

/**
 * Step 3, SMB path: naive, IOB ↓, their average and the target on one BG line. The gap from the average up
 * to the target is what the loop holds back as a low temp.
 */
@Composable
private fun SmbLowTempBar(low: TbrSmbLowTemp, smbGiven: Boolean) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val target = AapsTheme.elementColors.tempTarget
    val iob = AapsTheme.generalColors.iobPrediction
    val naive = MaterialTheme.colorScheme.onSurface
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        BarTrack(
            // The gap below target, in the temp basal colour: basal held back, only when the low temp was set
            segments = if (low.lowTempSet) listOf(TrackSegment(low.averageFraction, low.targetFraction, tempBasal, outline = true)) else emptyList(),
            moreMarkers = listOf(
                BarMarker(low.naiveFraction, naive),
                BarMarker(low.minIobFraction, iob),
                BarMarker(low.averageFraction, tempBasal, dashed = false),
                BarMarker(low.targetFraction, target)
            )
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            LegendItem(stringResource(UiStrings.chip_details_marker_naive, low.naive), naive, SwatchStyle.DASHED_LINE)
            LegendItem(stringResource(UiStrings.chip_details_marker_lowest, stringResource(CoreUiStrings.iob), low.minIob), iob, SwatchStyle.DASHED_LINE)
            LegendItem(stringResource(UiStrings.chip_details_average_value, low.average), tempBasal, SwatchStyle.LINE)
            LegendItem(stringResource(UiStrings.chip_details_target_line, low.target), target, SwatchStyle.DASHED_LINE)
        }
        EquationRow(compact = true) {
            EquationTerm(low.average, stringResource(UiStrings.chip_details_average), tempBasal)
            EquationOp(if (low.belowTarget) Op.LESS else Op.GREATER_EQUAL)
            EquationTerm(low.target, stringResource(CoreUiStrings.target_label), target)
            EquationOp(Op.ARROW)
            when {
                low.sameAsNoSmb       -> EquationTerm(stringResource(UiStrings.chip_details_same_as_no_smb), "", result = true)
                low.rate.isNotEmpty() -> EquationTerm(low.rate, low.duration, tempBasal, result = true)
                else                  -> EquationTerm(stringResource(UiStrings.chip_details_state_keep_title), "", result = true)
            }
        }
        if (low.note.isNotEmpty()) EquationNote(low.note)
        if (smbGiven && low.lowTempSet) EquationNote(stringResource(UiStrings.chip_details_smb_holds_basal))
    }
}

/** `profile basal × ratio = basal in algorithm`, opened from the "Algorithm" bar. */
@Composable
private fun BasalSumDialog(sum: TbrBasalSum, onDismiss: () -> Unit) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(UiStrings.chip_details_basal_in_algorithm), modifier = Modifier.semantics { heading() }) },
        text = {
            EquationBox {
                EquationRow {
                    EquationTerm(sum.profile, stringResource(CoreUiStrings.profile), tempBasal.copy(alpha = PROFILE_ALPHA))
                    EquationOp(Op.TIMES)
                    EquationTerm(sum.ratio, sum.ratioLabel, AapsTheme.elementColors.autosens)
                    EquationOp(if (sum.approx) Op.APPROX else Op.EQUALS)
                    EquationTerm(sum.algorithm, stringResource(UiStrings.chip_details_algorithm), tempBasal, result = true)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(CoreUiStrings.ok)) } }
    )
}

/** Low glucose suspend: the guard (or BG) below the low limit, and how long the zero temp lasts. */
@Composable
private fun LowGuardSteps(low: TbrLowGuard) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    EquationBox {
        // The guard row above shows the guard; here BG, when BG itself is below the low limit
        if (low.isBg) GuardRow(
            guardBg = low.value,
            low = low.low,
            allowed = false,
            result = stringResource(UiStrings.chip_details_zero_temp),
            label = stringResource(CoreUiStrings.bg_label)
        )
        EquationRow {
            EquationOp(Op.OPEN)
            EquationTerm(low.target, stringResource(CoreUiStrings.target_label), AapsTheme.elementColors.tempTarget)
            EquationOp(Op.MINUS)
            EquationTerm(low.guard, stringResource(UiStrings.chip_details_guard_label))
            EquationOp(Op.CLOSE)
            EquationOp(Op.DIVIDE)
            EquationTerm(low.isf, stringResource(CoreUiStrings.isf_short), isfTextColor())
            EquationOp(Op.EQUALS)
            EquationTerm(low.worstCase, stringResource(UiStrings.chip_details_to_make_up), AapsTheme.elementColors.insulin, result = true)
        }
        // 60 × U ÷ basal = minutes, then in steps of 30, from 30 to 120 min
        EquationRow {
            EquationTerm(low.worstCase, stringResource(UiStrings.chip_details_to_make_up), AapsTheme.elementColors.insulin)
            if (low.basal.isNotEmpty()) {
                EquationOp(Op.DIVIDE)
                EquationTerm(low.basal, stringResource(CoreUiStrings.basal), tempBasal)
            }
            EquationOp(Op.ARROW)
            EquationTerm(low.duration, stringResource(UiStrings.chip_details_zero_temp_rate), tempBasal, result = true)
        }
        EquationNote(stringResource(UiStrings.chip_details_zero_temp_steps))
    }
}

/** Eventual BG below min BG: the lower rate from the negative insulin needed (shown in the needed card). */
@Composable
private fun LowTempRate(low: TbrLowTemp) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val insulin = AapsTheme.elementColors.insulin
    EquationBox {
        EquationRow(compact = true) {
            EquationTerm(low.basal, stringResource(CoreUiStrings.basal), tempBasal)
            EquationOp(Op.PLUS)
            EquationTerm(low.insulinReq, stringResource(UiStrings.chip_details_needed), insulin)
            EquationOp(Op.TIMES_2)
            EquationOp(if (low.rateApprox) Op.APPROX else Op.EQUALS)
            EquationTerm(low.rate, stringResource(CoreUiStrings.units_insulin_rate), result = !low.zeroTemp)
            if (low.zeroTemp) {
                EquationOp(Op.ARROW)
                EquationTerm(low.result, low.duration, tempBasal, result = true)
            }
        }
        if (low.zeroTemp) EquationNote(stringResource(UiStrings.chip_details_zero_temp_below_0))
    }
}

/** How max basal is made: one row per candidate, the smallest one is used. */
@Composable
private fun MaxBasalDialog(source: MaxBasalSource, onDismiss: () -> Unit) {
    val limit = limitColor()
    val tempBasal = AapsTheme.elementColors.tempBasal
    val used = stringResource(UiStrings.chip_details_used)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(UiStrings.chip_details_max_basal), modifier = Modifier.semantics { heading() }) },
        text = {
            EquationBox {
                EquationRow {
                    EquationTerm(source.allowed, stringResource(UiStrings.chip_details_max_basal_allowed), result = source.used == 0, limit = source.used == 0)
                    if (source.used == 0) EquationOp(used)
                }
                EquationRow {
                    EquationTerm(source.dailyFactor, stringResource(UiStrings.chip_details_factor))
                    EquationOp(Op.TIMES)
                    EquationTerm(source.maxDaily, stringResource(UiStrings.chip_details_max_daily_basal), tempBasal)
                    EquationOp(Op.EQUALS)
                    EquationTerm(source.fromDaily, stringResource(CoreUiStrings.units_insulin_rate), result = source.used == 1, limit = source.used == 1)
                    if (source.used == 1) EquationOp(used)
                }
                EquationRow {
                    EquationTerm(source.currentFactor, stringResource(UiStrings.chip_details_factor))
                    EquationOp(Op.TIMES)
                    EquationTerm(source.current, stringResource(UiStrings.chip_details_current_basal), tempBasal)
                    EquationOp(Op.EQUALS)
                    EquationTerm(source.fromCurrent, stringResource(CoreUiStrings.units_insulin_rate), result = source.used == 2, limit = source.used == 2)
                    if (source.used == 2) EquationOp(used)
                }
                EquationRow(compact = true) {
                    EquationOp(Op.MIN_OPEN)
                    EquationTerm(source.allowed, "")
                    EquationOp(Op.COMMA)
                    EquationTerm(source.fromDaily, "")
                    EquationOp(Op.COMMA)
                    EquationTerm(source.fromCurrent, "")
                    EquationOp(Op.CLOSE)
                    EquationOp(Op.EQUALS)
                    EquationTerm(source.result, stringResource(UiStrings.chip_details_max_basal), limit, result = true)
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(CoreUiStrings.ok)) } }
    )
}

/**
 * `guard ≥ low → result` (or `<` when [below]): the low BG guard of the temp basal and the SMB.
 * Drawn in a box with a check ([allowed]) or a cross; the same look for both, only the tint and the sign
 * change. With [checked] false the algorithm did not use the guard: a neutral box, no sign.
 */
@Composable
internal fun GuardRow(
    guardBg: String,
    low: String,
    allowed: Boolean,
    result: String,
    below: Boolean = !allowed,
    checked: Boolean = true,
    label: String = stringResource(UiStrings.chip_details_guard_label),
    onGuardClick: (() -> Unit)? = null,
    onLowClick: (() -> Unit)? = null
) {
    val passed = AapsTheme.generalColors.bgInRange
    val failed = MaterialTheme.colorScheme.error
    val tint = when {
        !checked -> MaterialTheme.colorScheme.onSurfaceVariant
        allowed  -> passed
        else     -> failed
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(tint.copy(alpha = GUARD_BOX_ALPHA))
            .padding(AapsSpacing.medium)
    ) {
        if (checked) Icon(
            imageVector = if (allowed) Icons.Default.Check else Icons.Default.Close,
            contentDescription = stringResource(if (allowed) UiStrings.chip_details_guard_passed else UiStrings.chip_details_guard_failed),
            tint = tint
        )
        Column(modifier = Modifier.weight(1f)) {
            EquationRow {
                // The guard is neutral in every part of the dialogs; the box shows pass or fail
                EquationTerm(guardBg, label, onClick = onGuardClick, onClickLabel = stringResource(UiStrings.chip_details_guard_how))
                EquationOp(if (below) Op.LESS else Op.GREATER_EQUAL)
                EquationTerm(low, stringResource(UiStrings.chip_details_low_label), MaterialTheme.colorScheme.error, onClick = onLowClick, onClickLabel = stringResource(UiStrings.chip_details_low_how))
                EquationOp(Op.ARROW)
                EquationTerm(result, "", tint.takeIf { checked }, result = true)
            }
            EquationNote(stringResource(UiStrings.chip_details_guard_note))
        }
    }
}

/**
 * `( Pred ↓ − target ) ÷ ISF = needed`, or on the low path `2 × ( eventual − target ) ÷ ISF = needed`. Pred ↓
 * is neutral; with [onLowestClick] a tap on it shows how it is made.
 */
@Composable
internal fun NeededRow(needed: TbrNeeded, onLowestClick: (() -> Unit)? = null) {
    EquationRow(compact = needed.lowPath) {
        EquationOp(if (needed.lowPath) Op.TIMES_2_OPEN else Op.OPEN)
        EquationTerm(
            value = needed.lowest,
            label = stringResource(if (needed.lowestIsEventual) UiStrings.chip_details_eventual else UiStrings.chip_details_pred_low),
            onClick = onLowestClick,
            onClickLabel = stringResource(UiStrings.chip_details_pred_low_how)
        )
        EquationOp(Op.MINUS)
        EquationTerm(needed.target, stringResource(CoreUiStrings.target_label), AapsTheme.elementColors.tempTarget)
        EquationOp(Op.CLOSE)
        EquationOp(Op.DIVIDE)
        EquationTerm(needed.isf, stringResource(CoreUiStrings.isf_short), isfTextColor())
        needed.deltaFactor?.let {
            EquationOp(Op.TIMES)
            EquationTerm(it, stringResource(UiStrings.chip_details_delta_factor))
        }
        EquationOp(if (needed.approx) Op.APPROX else Op.EQUALS)
        EquationTerm(
            value = needed.insulinReq,
            label = stringResource(UiStrings.chip_details_needed),
            color = AapsTheme.elementColors.insulin,
            result = needed.maxIobCap == null
        )
        needed.maxIobCap?.let {
            EquationOp(Op.ARROW)
            EquationTerm(it, stringResource(UiStrings.chip_details_max_iob), AapsTheme.elementColors.insulin, result = true, limit = true)
        }
    }
}

/** What a legend name of the prediction chart explains. */
internal enum class PredictionInfo { IOB, ZT, COB, UAM, NAIVE }

@Composable
private fun predictionColor(curve: PredictionCurve): Color = when (curve) {
    PredictionCurve.IOB -> AapsTheme.generalColors.iobPrediction
    PredictionCurve.ZT  -> AapsTheme.generalColors.ztPrediction
    PredictionCurve.COB -> AapsTheme.generalColors.cobPrediction
    PredictionCurve.UAM -> AapsTheme.generalColors.uamPrediction
}

@Composable
private fun infoColor(info: PredictionInfo): Color = when (info) {
    PredictionInfo.IOB   -> predictionColor(PredictionCurve.IOB)
    PredictionInfo.ZT    -> predictionColor(PredictionCurve.ZT)
    PredictionInfo.COB   -> predictionColor(PredictionCurve.COB)
    PredictionInfo.UAM   -> predictionColor(PredictionCurve.UAM)
    PredictionInfo.NAIVE -> MaterialTheme.colorScheme.onSurface
}

/** Title and the two lines of each explanation. */
private fun infoTexts(info: PredictionInfo): Triple<TextRef, TextRef, TextRef> = when (info) {
    PredictionInfo.IOB   -> Triple(UiStrings.chip_details_iob_line, UiStrings.chip_details_iob_line_1, UiStrings.chip_details_iob_line_2)
    PredictionInfo.ZT    -> Triple(UiStrings.chip_details_zt_line, UiStrings.chip_details_zt_line_1, UiStrings.chip_details_zt_line_2)
    PredictionInfo.COB   -> Triple(UiStrings.chip_details_cob_line, UiStrings.chip_details_cob_line_1, UiStrings.chip_details_cob_line_2)
    PredictionInfo.UAM   -> Triple(UiStrings.chip_details_uam_line, UiStrings.chip_details_uam_line_1, UiStrings.chip_details_uam_line_2)
    PredictionInfo.NAIVE -> Triple(UiStrings.chip_details_naive_line, UiStrings.chip_details_naive_line_1, UiStrings.chip_details_naive_line_2)
}

/** Which explanation a marker opens: the one of its curve. */
private fun PredictionCurve.info(): PredictionInfo = when (this) {
    PredictionCurve.IOB -> PredictionInfo.IOB
    PredictionCurve.ZT  -> PredictionInfo.ZT
    PredictionCurve.COB -> PredictionInfo.COB
    PredictionCurve.UAM -> PredictionInfo.UAM
}

/** Tap ids of the prediction chart that are not markers. */
private const val TAP_TARGET = 10_000
private const val TAP_LOW = 10_001
private const val TAP_NAIVE = 10_002
private const val TAP_START = 20_000

/** The chart symbol of a marker kind. */
private fun MarkerKind.mark(): MarkStyle = when (this) {
    MarkerKind.EVENTUAL           -> MarkStyle.DOT
    MarkerKind.LOWEST             -> MarkStyle.RING
    MarkerKind.LOWEST_AFTER_START -> MarkStyle.TRIANGLE
}

/** The legend symbol of a marker kind. */
private fun MarkerKind.swatch(): SwatchStyle = when (this) {
    MarkerKind.EVENTUAL           -> SwatchStyle.DOT
    MarkerKind.LOWEST             -> SwatchStyle.RING
    MarkerKind.LOWEST_AFTER_START -> SwatchStyle.TRIANGLE
}

/** The legend name and the popup text of a marker kind. */
private fun MarkerKind.texts(): Pair<TextRef, TextRef> = when (this) {
    MarkerKind.EVENTUAL           -> UiStrings.chip_details_legend_eventual to UiStrings.chip_details_legend_eventual_info
    MarkerKind.LOWEST             -> UiStrings.chip_details_legend_lowest to UiStrings.chip_details_legend_lowest_info
    MarkerKind.LOWEST_AFTER_START -> UiStrings.chip_details_legend_lowest_after to UiStrings.chip_details_legend_lowest_after_info
}

/** Alpha of the stripes of the strip under the floor. */
private const val STRIP_ALPHA = 0.5f

/** The full range chart is this much taller: the lines can go far below the floor. */
private const val FULL_RANGE_HEIGHT = 1.3f

/** Marks in the strip under the floor closer than this (share of the width) are joined into one with a count. */
private const val STRIP_JOIN = 0.06f

/** Marks nest instead of moving apart: the diamond is the largest, the dot the smallest, the triangle on top. */
private val NAIVE_SIZE = 8.dp
private val LOWEST_SIZE = 6.dp
private val EVENTUAL_SIZE = 3.5.dp
private val AFTER_START_SIZE = 5.dp

/** The size of a marker kind, see [NAIVE_SIZE]. */
private fun MarkerKind.size(): Dp = when (this) {
    MarkerKind.EVENTUAL           -> EVENTUAL_SIZE
    MarkerKind.LOWEST             -> LOWEST_SIZE
    MarkerKind.LOWEST_AFTER_START -> AFTER_START_SIZE
}

/** The drawing order: the largest first, so the smaller ones sit inside; the triangle last, on top. */
private fun MarkerKind.layer(): Int = when (this) {
    MarkerKind.LOWEST             -> 0
    MarkerKind.EVENTUAL           -> 1
    MarkerKind.LOWEST_AFTER_START -> 2
}

/**
 * The predicted BG chart with target, in-range shade, the start lines and the marked points. Above it the key
 * of the marker symbols, under it the lines of the chart (low, target, start lines) and the prediction lines.
 * A tap on a symbol, a name, the title or the chart opens its explanation; a tap in the chart lists every mark
 * near it. "Full range" shows the lines without the floor.
 */
@Composable
internal fun PredictionSection(chart: PredictionChart, onInfo: (PredictionInfo) -> Unit) {
    var fullRange by rememberSaveable { mutableStateOf(false) }
    val shown = if (fullRange) chart.full ?: chart else chart
    val colors = PredictionCurve.entries.associateWith { predictionColor(it) }
    val curves = mapOf(PredictionCurve.IOB to shown.iob, PredictionCurve.ZT to shown.zt, PredictionCurve.COB to shown.cob, PredictionCurve.UAM to shown.uam)
    val target = AapsTheme.elementColors.tempTarget
    val range = AapsTheme.generalColors.graphBgInRange
    val start = MaterialTheme.colorScheme.onSurface
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val uamStart = colors.getValue(PredictionCurve.UAM)
    val naive = shown.naive
    val lowColor = MaterialTheme.colorScheme.error
    var legend by remember { mutableStateOf<MarkerKind?>(null) }
    var picked by remember { mutableStateOf<List<Int>>(emptyList()) }
    var startLine by remember { mutableStateOf<PredictionStart?>(null) }
    var showTarget by remember { mutableStateOf(false) }
    var showLow by remember { mutableStateOf(false) }
    // Marks in the strip that are close together are drawn as one, with their count
    val stripGroups = remember(shown) {
        val below = shown.markers.indices.filter { shown.markers[it].belowFloor }.sortedBy { shown.markers[it].point.x }
        val groups = mutableListOf<MutableList<Int>>()
        below.forEach { i ->
            val last = groups.lastOrNull()
            if (last != null && shown.markers[i].point.x - shown.markers[last.first()].point.x < STRIP_JOIN) last.add(i) else groups.add(mutableListOf(i))
        }
        groups.flatMap { g -> g.map { it to g } }.toMap()
    }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            Box(modifier = Modifier.weight(1f)) {
                SectionHeader(
                    stringResource(UiStrings.chip_details_predicted_bg),
                    quiet,
                    info = stringResource(UiStrings.chip_details_prediction_key) + "\n\n" + stringResource(UiStrings.chip_details_curve_missing)
                )
            }
            if (chart.full != null) FilterChip(
                selected = fullRange,
                onClick = { fullRange = !fullRange },
                label = { Text(stringResource(UiStrings.chip_details_full_range), style = MaterialTheme.typography.labelSmall) }
            )
        }
        // Row 1: the marker symbols, each with its explanation; they wrap on a narrow screen
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            MarkerKind.entries.forEach { kind ->
                val name = stringResource(kind.texts().first)
                LegendItem(name, quiet, kind.swatch(), onClick = { legend = kind }, onClickLabel = stringResource(UiStrings.chip_details_what_is, name))
            }
            if (naive != null) {
                val name = stringResource(UiStrings.chip_details_naive)
                LegendItem(name, infoColor(PredictionInfo.NAIVE), SwatchStyle.DIAMOND, onClick = { onInfo(PredictionInfo.NAIVE) }, onClickLabel = stringResource(UiStrings.chip_details_what_is, name))
            }
        }
        // The prediction dots of the overview BG graph, its faint in-range shade and the target as a dashed line
        val lines = remember(colors) { colors.mapValues { (_, color) -> createPredictionLine(color) } }
        DetailsChart(
            series = curves.map { (curve, points) -> ChartSeries(points, lines.getValue(curve)) },
            xTicks = shown.xTicks,
            yTicks = shown.yTicks,
            description = stringResource(UiStrings.a11y_prediction, shown.xTicks.lastOrNull()?.label.orEmpty(), shown.lowest, shown.eventual, shown.target),
            shades = listOfNotNull(
                ChartShade(shown.rangeLowY, shown.rangeHighY, range.copy(alpha = IN_RANGE_SHADE_ALPHA)),
                shown.floorY?.let { ChartShade(0f, it, quiet.copy(alpha = STRIP_ALPHA), striped = true) }
            ),
            hLines = listOfNotNull(
                ChartHLine(shown.targetY, target, tapId = TAP_TARGET),
                shown.lowY?.let { ChartHLine(it, lowColor, tapId = TAP_LOW) }
            ),
            vLines = shown.starts.mapIndexed { i, s -> ChartVLine(s.x, if (s.uam) uamStart else quiet, tapId = TAP_START + i, dotted = s.uam) },
            marks = buildList {
                curves.values.firstOrNull { it.isNotEmpty() }?.first()?.let { add(ChartMark(it, start, size = 4.dp)) }
                // The diamond first: the other marks sit inside it
                naive?.let { add(ChartMark(it.point, start, MarkStyle.DIAMOND, size = NAIVE_SIZE, tapId = TAP_NAIVE)) }
                shown.markers.indices.sortedBy { shown.markers[it].kind.layer() }.forEach { i ->
                    val m = shown.markers[i]
                    val group = stripGroups[i]
                    // A joined group of the strip: all at the place of its first mark, the count on the first one
                    val point = group?.let { ChartPoint(shown.markers[it.first()].point.x, m.point.y) } ?: m.point
                    add(
                        ChartMark(
                            point = point,
                            color = colors.getValue(m.curve),
                            style = m.kind.mark(),
                            size = m.kind.size(),
                            second = m.second?.let { colors.getValue(it) },
                            tapId = i,
                            text = if (group != null && group.size > 1 && group.first() == i) stringResource(UiStrings.chip_details_mark_count, group.size) else ""
                        )
                    )
                }
            },
            height = if (shown.fullRange) DETAILS_CHART_HEIGHT * FULL_RANGE_HEIGHT else DETAILS_CHART_HEIGHT,
            // One part opens its own popup, more parts are listed together
            onTapAll = { ids ->
                val one = ids.singleOrNull()
                when {
                    one == TAP_TARGET               -> showTarget = true
                    one == TAP_LOW                  -> showLow = true
                    one == TAP_NAIVE                -> onInfo(PredictionInfo.NAIVE)
                    one != null && one >= TAP_START -> startLine = shown.starts.getOrNull(one - TAP_START)
                    else                            -> picked = ids
                }
            }
        )
        // Row 2: the lines of the chart, each with its explanation
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            if (shown.lowY != null) LegendItem(stringResource(UiStrings.chip_details_low_line, shown.low), lowColor, SwatchStyle.DASHED_LINE, onClick = { showLow = true })
            LegendItem(stringResource(UiStrings.chip_details_target_line, shown.target), target, SwatchStyle.DASHED_LINE, onClick = { showTarget = true })
            shown.starts.forEach { s ->
                LegendItem(s.label, if (s.uam) uamStart else quiet, if (s.uam) SwatchStyle.DOTTED_LINE else SwatchStyle.DASHED_LINE, onClick = { startLine = s })
            }
        }
        // The prediction lines, each with its explanation on a tap
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            PredictionCurve.entries.filter { curves.getValue(it).isNotEmpty() }.forEach { curve ->
                val info = curve.info()
                val name = stringResource(curveName(curve))
                LegendItem(
                    text = name,
                    color = colors.getValue(curve),
                    style = SwatchStyle.LINE,
                    onClick = { onInfo(info) },
                    onClickLabel = stringResource(UiStrings.chip_details_what_is, name)
                )
            }
        }
    }
    legend?.let { kind -> InfoDialog(stringResource(kind.texts().first), onDismiss = { legend = null }) { EquationNote(stringResource(kind.texts().second)) } }
    if (picked.isNotEmpty()) InfoDialog(stringResource(UiStrings.chip_details_marks_here), onDismiss = { picked = emptyList() }) {
            picked.forEach { id ->
                when {
                    id == TAP_TARGET -> EquationNote(stringResource(UiStrings.chip_details_target_line, shown.target))
                    id == TAP_LOW    -> EquationNote(stringResource(UiStrings.chip_details_low_line, shown.low))
                    id == TAP_NAIVE  -> naive?.let { EquationNote(stringResource(UiStrings.chip_details_naive_value, it.value)) }
                    id >= TAP_START  -> shown.starts.getOrNull(id - TAP_START)?.let { EquationNote(it.label) }
                    else             -> shown.markers.getOrNull(id)?.let { m -> MarkerDetails(m, colors) }
                }
            }
        }
    startLine?.let { s ->
        InfoDialog(s.label, onDismiss = { startLine = null }) {
            EquationNote(s.info)
            EquationNote(stringResource(UiStrings.chip_details_curve_missing))
        }
    }
    if (showTarget) InfoDialog(stringResource(CoreUiStrings.target_label), onDismiss = { showTarget = false }) { EquationNote(shown.targetInfo) }
    shown.lowSource?.let { if (showLow) LowSourceDialog(it, onDismiss = { showLow = false }) }
}

/** One marker in the list of a tap: its name, its value and what to know about where it is drawn. */
@Composable
private fun MarkerDetails(m: PredictionMarker, colors: Map<PredictionCurve, Color>) {
    EquationBox {
        EquationNote(m.name)
        EquationRow {
            EquationTerm(m.value, stringResource(curveName(m.curve)), colors.getValue(m.curve), result = true)
            m.second?.let { EquationTerm(m.value, stringResource(curveName(it)), colors.getValue(it), result = true) }
        }
        if (m.offLine) EquationNote(stringResource(UiStrings.chip_details_marker_off_line))
        if (m.storedClamped) EquationNote(stringResource(UiStrings.chip_details_marker_clamped))
        if (m.belowFloor) EquationNote(stringResource(UiStrings.chip_details_marker_below_floor))
    }
}

/** The short name of a prediction line, e.g. "COB". */
private fun curveName(curve: PredictionCurve): TextRef = when (curve) {
    PredictionCurve.IOB -> CoreUiStrings.iob
    PredictionCurve.ZT  -> UiStrings.chip_details_zt_prediction
    PredictionCurve.COB -> CoreUiStrings.cob
    PredictionCurve.UAM -> UiStrings.chip_details_uam_prediction
}

/** `BG − IOB × ISF ≈ naive`: in the naive popup. */
@Composable
private fun NaiveRow(naive: NaiveEventual) {
    EquationRow {
        EquationTerm(naive.bg, stringResource(CoreUiStrings.bg_label))
        EquationOp(Op.MINUS)
        EquationTerm(naive.iob, stringResource(CoreUiStrings.iob), AapsTheme.elementColors.insulin)
        EquationOp(Op.TIMES)
        EquationTerm(naive.isf, stringResource(CoreUiStrings.isf_short), isfTextColor())
        EquationOp(Op.APPROX)
        EquationTerm(naive.value, stringResource(UiStrings.chip_details_naive), AapsTheme.generalColors.iobPrediction, result = true)
    }
}

/**
 * What each prediction of `DetermineBasalSMB` adds to BG, as its predBGs loop does: the insulin
 * (IOB: the current temp; ZT: with the basal stopped from now), the deviation of now (`predDev`, COB and
 * UAM only its fall: `min(0, predDev)`) and the entered carbs (`predCI`, COB only). UAM adds a meal guessed
 * from the rise of now instead (`predUCI`). Naive is `BG − IOB × ISF`.
 */
private fun infoParts(info: PredictionInfo): List<Pair<TextRef, Boolean>> = when (info) {
    PredictionInfo.IOB   -> listOf(UiStrings.chip_details_part_insulin to true, UiStrings.chip_details_part_deviation to true, UiStrings.chip_details_part_carbs to false)
    PredictionInfo.ZT    -> listOf(UiStrings.chip_details_part_insulin_zero_temp to true, UiStrings.chip_details_part_deviation to false, UiStrings.chip_details_part_carbs to false)
    PredictionInfo.COB   -> listOf(UiStrings.chip_details_part_insulin to true, UiStrings.chip_details_part_deviation_fall to true, UiStrings.chip_details_part_carbs to true)
    PredictionInfo.UAM   -> listOf(
        UiStrings.chip_details_part_insulin to true,
        UiStrings.chip_details_part_deviation_fall to true,
        UiStrings.chip_details_part_uam to true,
        UiStrings.chip_details_part_carbs to false
    )
    PredictionInfo.NAIVE -> listOf(UiStrings.chip_details_part_insulin to true, UiStrings.chip_details_part_deviation to false, UiStrings.chip_details_part_carbs to false)
}

/** The small explanation of one prediction line, over the temp basal dialog. */
@Composable
internal fun PredictionInfoDialog(info: PredictionInfo, naive: NaiveEventual?, onDismiss: () -> Unit) {
    val (title, line1, line2) = infoTexts(info)
    val color = infoColor(info)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                LegendItem(text = "", color = color, style = if (info == PredictionInfo.NAIVE) SwatchStyle.BOX else SwatchStyle.DOT)
                Text(text = stringResource(title), modifier = Modifier.semantics { heading() })
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                Text(text = stringResource(line1), style = MaterialTheme.typography.bodyMedium)
                // What the line includes and leaves out, one row each
                Text(text = stringResource(UiStrings.chip_details_includes), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                infoParts(info).forEach { (part, included) ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                        Icon(
                            imageVector = if (included) Icons.Default.Check else Icons.Default.Close,
                            contentDescription = stringResource(if (included) UiStrings.chip_details_included else UiStrings.chip_details_not_included),
                            tint = if (included) AapsTheme.generalColors.bgInRange else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = stringResource(part),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (included) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(text = stringResource(line2), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (info == PredictionInfo.NAIVE && naive != null) {
                    EquationBox { NaiveRow(naive) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(CoreUiStrings.ok)) }
        }
    )
}

/** The basal of the last hours and the new temp, drawn like the basal on the overview BG graph. */
@Composable
private fun BasalSection(chart: BasalChart) {
    // The same colour as the overview basal: insulin at the second-tier strength.
    val basal = AapsTheme.elementColors.insulin.copy(alpha = SECOND_TIER_ALPHA)
    val nowColor = MaterialTheme.colorScheme.onSurfaceVariant
    val noSmbText = stringResource(UiStrings.chip_details_no_smb_value, chart.noSmbRate)
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(stringResource(UiStrings.chip_details_basal_last_3h), MaterialTheme.colorScheme.onSurfaceVariant, unit = stringResource(CoreUiStrings.units_insulin_rate))
        // The basal lines of the overview BG graph: delivered with its light area, profile dotted
        val actualLine = remember(basal) { createActualBasalLine(basal) }
        val profileLine = remember(basal) { createProfileBasalLine(basal) }
        // The new temp as the delivered basal goes on, with a stronger line: it starts now
        val newTempLine = remember(basal) {
            LineCartesianLayer.Line(
                fill = LineCartesianLayer.LineFill.single(Fill(basal)),
                stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 2.dp),
                areaFill = LineCartesianLayer.AreaFill.single(Fill(basal.copy(alpha = NEW_TEMP_AREA_ALPHA)))
            )
        }
        // The rate without SMB in the colour of the "No SMB" bar, thick and long dashed: not like the dotted profile
        val noSmbColor = MaterialTheme.colorScheme.outline
        val noSmbLine = remember(noSmbColor) {
            LineCartesianLayer.Line(
                fill = LineCartesianLayer.LineFill.single(Fill(noSmbColor)),
                stroke = LineCartesianLayer.LineStroke.Dashed(thickness = 2.dp, cap = StrokeCap.Round, dashLength = 6.dp, gapLength = 4.dp)
            )
        }
        DetailsChart(
            series = buildList {
                add(ChartSeries(chart.delivered, actualLine))
                add(ChartSeries(chart.profile, profileLine))
                chart.noSmbY?.let { add(ChartSeries(listOf(ChartPoint(chart.nowX, it), ChartPoint(chart.newTempEndX, it)), noSmbLine)) }
                chart.newTempY?.let { add(ChartSeries(listOf(ChartPoint(chart.nowX, it), ChartPoint(chart.newTempEndX, it)), newTempLine)) }
            },
            xTicks = chart.xTicks,
            yTicks = chart.yTicks,
            description = if (chart.newTempY == null) stringResource(UiStrings.chip_details_basal_last_3h) else stringResource(UiStrings.a11y_basal_chart, chart.newTempRate, chart.newTempDuration),
            vLines = listOf(ChartVLine(chart.nowX, nowColor)),
        )
        // First line: profile, temp basal and no SMB; second line: the new temp
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            LegendItem(stringResource(CoreUiStrings.profile), basal, SwatchStyle.DOTTED_LINE)
            LegendItem(stringResource(CoreUiStrings.temp_basal), basal, SwatchStyle.BOX)
            if (chart.noSmbY != null) LegendItem(noSmbText, noSmbColor, SwatchStyle.DASHED_LINE)
        }
        if (chart.newTempY != null) LegendItem(stringResource(UiStrings.chip_details_new_temp, chart.newTempRate, chart.newTempDuration), basal, SwatchStyle.LINE)
    }
}
