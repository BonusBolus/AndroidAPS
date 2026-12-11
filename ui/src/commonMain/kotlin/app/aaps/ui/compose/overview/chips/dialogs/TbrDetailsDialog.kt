package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.height
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import app.aaps.core.interfaces.InterfacesStrings
import androidx.compose.ui.semantics.contentDescription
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
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.SECOND_TIER_ALPHA
import kotlin.math.roundToInt

/** Alpha of the tint behind the guard row. */
private const val GUARD_BOX_ALPHA = 0.12f

/** Alpha of the area under the new temp in the basal chart. */
private const val NEW_TEMP_AREA_ALPHA = 0.3f

/** What the temp basal dialog shows. All values are display-ready. */
@Immutable
data class TbrDetailsUiState(
    /** The top lines, e.g. "Profile basal: 0.60 U/h", "Basal in algorithm: 0.89 U/h", (bold) "Temp basal: 0.00 U/h · 30 min". */
    val lines: List<DialogLine>,
    /** The time of this run and the next one, at the top. Null without a run. */
    val timer: LoopTimerState? = null,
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
    /** The "No SMB" panel: basal + 2 × needed. Null when this run did not make that sum: an empty grey bar. */
    val rate: TbrRate? = null,
    /** The "With SMB" panel. Null when the SMB part did not run: an empty grey bar. */
    val smbLowTemp: TbrSmbLowTemp? = null,
    /** The BG checks, as in the SMB dialog: the guard line and the delta rows. Null when not stored. */
    val guardBar: SmbGuardBar? = null,
    val delta: DeltaCheck? = null,
    val mix: SmbGuardMix? = null,
    /** The route this run took: it sets which needed sum and which route part are shown. Null without a run. */
    val route: TbrRouteState? = null,
    /** The zero temp of low glucose suspend. Null on every other path. */
    val lowGuard: TbrLowGuard? = null,
    /** The low temp when eventual BG is below min BG. Null on every other path. */
    val lowTemp: TbrLowTemp? = null,
    /** The check that ended the run on the basal (rising, delta, in range, IOB above max, naive below 40). Null otherwise. */
    val check: TbrCheck? = null,
    /** Why the running temp was kept. Null when the run set or cancelled a temp. */
    val keep: TbrKeep? = null,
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
    /** The colour of the decision line: the state title is its text. */
    val decisionTone: DecisionTone = DecisionTone.NEUTRAL
)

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

/** The three routes of `DetermineBasalSMB`, in the order it checks them. */
enum class TbrRoute { ZERO_TEMP, BELOW_TARGET, ABOVE_TARGET }

/**
 * The route tree: [route] taken, and [withSmb] whether SMB was on in this run (the split of the above target route).
 * The questions with their values, e.g. "Guard 3.6 < low 3.9?" and "Eventual 7.1 < min BG 5.5?"; empty when not known.
 */
@Immutable
data class TbrRouteState(val route: TbrRoute, val withSmb: Boolean, val lowQuestion: String = "", val eventualQuestion: String = "")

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
    val duration: String,
    /** The zero temp as asked (U to make up ÷ basal) and as the pump got it (in steps of 30 min). Null when not known. */
    val bars: TbrRateBars? = null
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
    /** The rate set (or asked for, when the running temp was kept) and its minutes, e.g. "0.00 U/h · 30 min". */
    val result: String,
    /** True when the rate was 0 or less: a zero temp. */
    val zeroTemp: Boolean,
    /** The temp as asked and as the pump got it. Null when not known. */
    val bars: TbrRateBars? = null
)

/** Which check ended the run on the basal, see [TbrCheck]. */
enum class TbrCheckKind { NAIVE_40, RISING, DELTA_BELOW, IN_RANGE, IOB_MAX }

/**
 * `left < right → result` (or `>`), as the check of [kind]: naive < 40, Δ min > Δ expected, Δ min < Δ expected,
 * `min( eventual , Pred ↓ ) < max BG` ([left2] is Pred ↓), IOB > max IOB. [result] is the temp set or asked, e.g.
 * "0.79 U/h · 30 min". [pick] how Δ min is made, for the two delta checks. Plain numbers in their units.
 */
@Immutable
data class TbrCheck(
    val kind: TbrCheckKind, val left: String, val left2: String = "", val right: String, val result: String, val pick: DeltaPick? = null,
    /** In `min( left , left2 )`: which one min() took; null = both (equal) or no min(). */
    val leftUsed: Boolean? = null
)

/**
 * Why the running temp was kept: [asked] the temp the run asked for (empty when it asked for none), [running] the
 * temp that ran at [runAt] with its minutes left, [rule] the rule of `DetermineBasalSMB` that kept it.
 */
@Immutable
data class TbrKeep(val asked: String, val running: String, val runAt: String, val rule: String)

/** `profile basal × ratio = basal in algorithm`. Plain numbers in U/h; the ratio without unit. */
@Immutable
data class TbrBasalSum(
    val profile: String,
    val ratio: String,
    /** What the ratio is: "Autosens", "Algorithm autosens (TDD ratio)", "Temporary target" or "Ratio". */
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
    /** How [deltaFactor] is made, shown on a tap on it. Null when not known. */
    val deltaFactorSum: DeltaFactorSum? = null,
    /** True when eventual BG is lower than Pred ↓, so the sum uses eventual BG. */
    val lowestIsEventual: Boolean = false,
    /** How Pred ↓ is made, shown on a tap. Null when not known. */
    val predLow: PredLowSource? = null
)

/**
 * The delta factor: `BGI + ( target − ( naive + dev ) ) ÷ 24 = expected Δ`, `min( Δ last , Δ short avg ) = Δ min`,
 * `Δ min ÷ expected Δ = factor`. Plain numbers, deltas in the BG unit per 5 min. [bgi], [target] and [eventual] are
 * null when not stored (then the first row is hidden); [deltas] null when the two deltas are not stored.
 */
@Immutable
data class DeltaFactorSum(
    val bgi: String?,
    val target: String?,
    val eventual: String?,
    /** ( target − ( naive + dev ) ) ÷ 24 from the shown numbers, [toTargetApprox] when that is rounded. */
    val toTarget: String? = null,
    val toTargetApprox: Boolean = false,
    val expected: String,
    val expectedApprox: Boolean,
    val deltas: DeltaPick?,
    val minDelta: String,
    val factor: String,
    val approx: Boolean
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

/** A value in a step of Pred ↓. */
enum class PredLowTerm { IOB, COB, ZT_UAM, BLEND, GUARD, PRED_LOW, AVERAGE, COB_MAX, EVENTUAL, ZT }

/** One value of a [PredLowStep]: its text, where it is on the BG scale of the steps (0..1), and whether the step took it. */
@Immutable
data class PredLowBar(val term: PredLowTerm, val value: String, val fraction: Float, val used: Boolean)

/** `max( … )` or `min( … )` of Pred ↓ as bars, with a line at the [result]. Plain numbers in the BG unit. */
@Immutable
data class PredLowStep(val max: Boolean, val bars: List<PredLowBar>, val result: String, val resultFraction: Float)

/**
 * How the average is made from the line ends (the values at 4 h): `carbs left × COB → + rest × UAM →`, `( IOB → +
 * COB → ) ÷ 2` ([half]) or IOB → alone, = [value]; then raised to ZT ↓ ([raise], as bars). Plain numbers in the BG
 * unit. [approx]: the shown line ends do not give the stored average exactly.
 */
@Immutable
data class PredLowAverage(
    val parts: List<Pair<PredictionCurve, String>>,
    val carbsShare: String?,
    val restShare: String?,
    val half: Boolean,
    val value: String,
    val approx: Boolean,
    /** `max( average , ZT ↓ )` when ZT ↓ raised the average. */
    val raise: PredLowStep? = null
)

/** Which case of `DetermineBasalSMB` made ZT·UAM ↓ from UAM ↓ and ZT ↓. */
enum class ZtUamCase {

    /** ZT ↓ below the low limit: ( UAM ↓ + ZT ↓ ) ÷ 2. */
    BELOW_LOW,

    /** ZT ↓ between the low limit and the target: ZT ↓ blended toward UAM ↓, then the average with UAM ↓. */
    BLEND,

    /** ZT ↓ at or above the target and above UAM ↓: ( UAM ↓ + ZT ↓ ) ÷ 2. */
    ABOVE_UAM,

    /** Else UAM ↓ alone. */
    UAM
}

/**
 * How ZT·UAM ↓ is made. For [ZtUamCase.BLEND]: `( ZT ↓ − low ) ÷ ( target − low ) = pct`, `UAM ↓ × pct + ZT ↓ × rest =
 * blended`, `( UAM ↓ + blended ) ÷ 2`. Plain numbers in the BG unit, shares as percent. [approx]: the shown result is
 * not what these numbers give.
 */
@Immutable
data class ZtUamCalc(
    val case: ZtUamCase,
    val uam: String,
    val zt: String,
    val low: String,
    val target: String,
    val pct: String = "",
    val rest: String = "",
    val blended: String = "",
    val result: String,
    val approx: Boolean = false
)

/**
 * The parts of Pred ↓ (minPredBG), in the order of `DetermineBasalSMB`: the blend, the branch max(), the average
 * min(), the COB min() and the min() with eventual BG. Plain numbers in the BG unit; shares as percent, e.g. "43%".
 */
@Immutable
data class PredLowSource(
    val branch: PredLowBranch,
    val cob: String? = null,
    val ztUam: String? = null,
    val blend: String? = null,
    /** How ZT·UAM ↓ is made. Null when not stored. */
    val ztUamCalc: ZtUamCalc? = null,
    val carbsShare: String? = null,
    val restShare: String? = null,
    val minPred: String,
    val branchStep: PredLowStep,
    /** How the average is made. Null when a line end is not stored. */
    val average: PredLowAverage? = null,
    val avgStep: PredLowStep,
    /** min( Pred ↓ , COB above IOB ): only when that COB value made Pred ↓ lower. */
    val cobStep: PredLowStep? = null,
    /** How eventual BG is made. */
    val eventualSum: SmbEventual? = null,
    /** min( Pred ↓ , eventual ): what the needed sum uses. */
    val lowestStep: PredLowStep,
    /** How the average is made in this run, one note each. */
    val avgNotes: List<String> = emptyList()
)

/** `basal + needed × 2 = rate`. Max basal shows in the pump bar only. Plain numbers. */
@Immutable
data class TbrRate(
    /** Basal in the algorithm (profile × ratio) in U/h, e.g. "0.89". */
    val basal: String,
    /** Insulin required in U, e.g. "0.86". */
    val insulinReq: String,
    /** basal + 2 × insulinReq in U/h, after rounding, e.g. "2.61". */
    val rate: String,
    /** True when rounding makes the shown numbers not give [rate] exactly: "≈". */
    val approx: Boolean = false,
    /** The rate as asked and as given (after max basal), as rate charts. Null when the basal is not known. */
    val bars: TbrRateBars? = null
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
    /** The duration of the temp the algorithm set, e.g. "30 min". Empty when it kept the running temp. */
    val duration: String,
    /** avg( naive , IOB ↓ ), e.g. "2.4". */
    val average: String = "",
    val naiveFraction: Float = 0f,
    val minIobFraction: Float = 0f,
    val averageFraction: Float = 0f,
    val targetFraction: Float = 0f,
    /** True when the average is below target: the sign "<". */
    val belowTarget: Boolean = true,
    /** True when the SMB part set its low temp. */
    val lowTempSet: Boolean = true,
    /** Why there is no low temp although the average is below target. Empty otherwise. */
    val note: String = "",
    /** The hold back as asked and as the pump got it. Null when a value is not stored. */
    val bars: TbrRateBars? = null,
    /** The sums of the hold back. Null when no low temp was set or a value is not stored. */
    val hold: TbrHoldBack? = null
)

/**
 * A rate of 0..60 min as asked and as the pump got it: time to the right, rate as height in × basal (1 = 100 %).
 * For the SMB hold back the asked rate is 0 for the asked minutes; for "Without SMB" it is basal + 2 × needed.
 * Texts carry their units, e.g. "0.70 U · 38 min" or "2.61 U/h · 30 min".
 */
@Immutable
data class TbrRateBars(
    /** The asked minutes as 0..1 of 60 min; 0 when nothing is asked. */
    val askedFraction: Float,
    val askedMinutes: Int,
    val asked: String,
    /** The asked rate in × basal: 0 is a stop. */
    val askedRateFraction: Float = 0f,
    /** The asked minutes are past 60 min, e.g. "96 min →". Null otherwise. */
    val askedOff: String? = null,
    /** True when it was asked but not set (the SMB is under one pump step): the asked bar is grey. */
    val askedDropped: Boolean = false,
    /** The temp duration as 0..1 of 60 min; 0 when the pump got no temp. */
    val pumpFraction: Float,
    /** The temp rate in × basal: 0 is a zero temp, 2 is 200 %. */
    val pumpRateFraction: Float,
    val pump: String,
    /** Max basal in × basal, drawn as a dashed line. Null when not shown. */
    val maxRateFraction: Float? = null,
    /** True when the asked minutes are worth a tick (the hold back); the temp of "Without SMB" has none. */
    val showTick: Boolean = true,
    /** The long texts behind the short "Asked" and "Pump" labels, shown on a tap. */
    val askedInfo: String = "",
    val pumpInfo: String = "",
    /** The SMB hold back: the labels are insulin held back, in the colour of the held back sum. */
    val hold: Boolean = false,
    /** The length of the time axis in minutes: 60, or 120 for a zero temp of up to 2 h. All fractions are of it. */
    val axisMinutes: Int = 60
)

/**
 * The SMB low temp as `DetermineBasalSMB` makes it: `( target − average ) ÷ ISF = held back`,
 * `held back ÷ basal → minutes`, then under 30 min `basal × ( 30 − minutes ) ÷ 30 = rate` for 30 min, else a
 * zero temp for 30 or 60 min. Plain numbers in the BG unit, U, U/h and min.
 */
@Immutable
data class TbrHoldBack(
    val isf: String,
    val insulin: String,
    val basal: String,
    val minutes: String,
    /** The lower rate for 30 min. Null when it is a zero temp. */
    val lowRate: String? = null,
    /** The zero temp duration, e.g. "60 min". Null when it is a lower rate. */
    val zeroTemp: String? = null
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
    val storedClamped: Boolean = false,
    /** The clock time of the point, e.g. "14:35". Empty when not known. */
    val time: String = ""
)

/** A start line of the lowest values of Pred ↓, with its short [label] and its popup [info]. [uam]: the line of UAM, else of IOB and COB. */
@Immutable
data class PredictionStart(val x: Float, val label: String, val info: String, val uam: Boolean = false)


/**
 * Temp basal dialog: the predictions and the BG checks (the same as in the SMB dialog), then the insulin needed
 * and the two routes, the decision line with the state box under it, and the basal chart from 3 h ago to 2 h
 * ahead. The decision line goes where the run decided: right after the BG checks when it returned before the
 * insulin needed. All parts after the line are faded. The data shows each check; there is no written list.
 */
@Composable
fun TbrDetailsDialog(state: TbrDetailsUiState, onDismiss: () -> Unit) {
    var info by remember { mutableStateOf<PredictionInfo?>(null) }
    ChipDetailsDialog(title = stringResource(CoreUiStrings.temp_basal), lines = state.lines, onDismiss = onDismiss) {
        state.timer?.let { LoopTimer(it) }
        if (!state.tempSet && !state.cancelled) EquationNote(stringResource(UiStrings.chip_details_not_set_note))
        if (state.cancelled) EquationNote(stringResource(UiStrings.chip_details_temp_cancelled))
        state.prediction?.let { chart -> PredictionSection(chart, onInfo = { info = it }) }
        BgChecks(state.guardBar, state.delta, state.mix, state.prediction?.lowSource)
        HorizontalDivider()
        // Which route this run took, as a decision tree; a tap explains the three routes
        state.route?.let { RouteTree(it) }
        // The insulin needed, always here: the sum of the route the run took, with the BG it used
        if (state.route?.route == TbrRoute.ZERO_TEMP) state.lowGuard?.let { LowGuardNeeded(it) }
        else state.needed?.let { NeededCard(it) }
        // A check that ended the run on the basal before the route's own temp
        state.check?.let { CheckRow(it) }
        // The routes, with the decision line right after the part of the route taken
        TbrRoutes(state)
        state.basal?.let { BasalSection(it) }
        if (state.reason.isNotEmpty()) ReasonBox(state.reason)
    }
    info?.let { PredictionInfoDialog(it, state.prediction?.naive, onDismiss = { info = null }) }
}

/** The decision line with the state box under it, after the chain of a kept temp. */
@Composable
private fun TbrDecision(state: TbrDetailsUiState) {
    state.keep?.let { KeepChain(it) }
    state.state?.let {
        DecisionLine(it.title, state.decisionTone)
        StateBox(it)
    }
}

/**
 * The reference bars (profile and algorithm basal with max basal), then the three routes in the order of the code,
 * each under its name: the route taken in the basal colour with its sums and rate charts, the others grey and crossed
 * out. Above target has two parts, With SMB and Without SMB (the one not used faded). At the end all 4 basal bars.
 * The decision line comes right after the route taken (at the end without a route); all parts after it are faded.
 */
@Composable
private fun TbrRoutes(state: TbrDetailsUiState) {
    val limit = limitColor()
    val grey = notUsedColor()
    var showMaxBasal by remember { mutableStateOf(false) }
    var showBasalSum by remember { mutableStateOf(false) }
    var option by remember { mutableStateOf<Pair<String, TbrOption>?>(null) }
    val noSmbLabel = noSmbLabel()
    val withSmbLabel = stringResource(UiStrings.chip_details_with_smb)
    val basal = basalColor()
    val basalText = basalTextColor()
    val tempBasal = AapsTheme.elementColors.tempBasal
    // Profile and algorithm basal: the reference (the 100 % of both routes), at the top and again in the summary
    @Composable
    fun ReferenceRows() {
        // The profile basal is only a reference: grey, never crossed out
        state.profileBasal?.let { BarRow(stringResource(CoreUiStrings.profile), it, grey) }
        // A tap on "Algorithm" shows how the basal in the algorithm is made
        state.algorithmBasal?.let {
            BarRow(
                label = stringResource(UiStrings.chip_details_algorithm),
                bar = it,
                // As the insulin needed of the SMB dialog: a light fill with a border in the basal colour
                color = tempBasal,
                style = SegmentStyle.LIGHT,
                onLabelClick = if (state.basalSum != null) ({ showBasalSum = true }) else null,
                onLabelClickLabel = stringResource(UiStrings.chip_details_basal_how)
            )
        }
    }
    val maxLabel = if (state.maxBasal.isEmpty()) "" else stringResource(UiStrings.chip_details_max, state.maxBasal)
    val onMaxClick = if (state.maxBasalSource != null) ({ showMaxBasal = true }) else null
    val route = state.route?.route
    // A route under its name: the one taken in the basal colour with its parts, the others grey and crossed out
    @Composable
    fun RoutePart(r: TbrRoute, content: @Composable () -> Unit) {
        val used = route == r
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            SectionHeader(routeName(r), if (used) basalText else grey, struck = !used)
            if (used) content()
        }
    }
    // Part i of the routes (0 zero temp, 1 below, 2 above target, 3 the summary): faded after the decision line
    val decideAfter = route?.ordinal ?: SUMMARY_PART
    @Composable
    fun Part(i: Int, content: @Composable ColumnScope.() -> Unit) {
        AfterDecision(faded = i > decideAfter, content = content)
        if (i == decideAfter) TbrDecision(state)
    }
    // Each part: first its sums, then its picture. The 4 basal bars at the end compare the two above target parts.
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge)) {
        if (state.profileBasal != null || state.algorithmBasal != null)
            StackedBarRows(state.maxBasalFraction, limit, zeroFraction = 0f, limitLabel = maxLabel, onLimitClick = onMaxClick, onLimitClickLabel = stringResource(UiStrings.chip_details_max_basal_how)) { ReferenceRows() }
        Part(TbrRoute.ZERO_TEMP.ordinal) { RoutePart(TbrRoute.ZERO_TEMP) { state.lowGuard?.let { LowGuardMinutes(it) } } }
        Part(TbrRoute.BELOW_TARGET.ordinal) {
            HorizontalDivider()
            RoutePart(TbrRoute.BELOW_TARGET) { state.lowTemp?.let { LowTempRate(it) } }
        }
        Part(TbrRoute.ABOVE_TARGET.ordinal) {
            HorizontalDivider()
            RoutePart(TbrRoute.ABOVE_TARGET) {
            // With SMB first, then Without SMB; the part not used is faded, as the parts after the decision in the SMB dialog
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                SectionHeader(withSmbLabel, if (state.withSmb.active) basalText else grey, struck = !state.withSmb.active)
                AfterDecision(faded = !state.withSmb.active) {
                    state.smbLowTemp?.let { SmbLowTempBar(it, smbGiven = state.smbGiven.isNotEmpty()) } ?: BarTrack(segments = emptyList())
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                SectionHeader(noSmbLabel, if (state.noSmb.active) basalText else grey, struck = !state.noSmb.active)
                AfterDecision(faded = !state.noSmb.active) {
                    state.rate?.let { RateSumBar(it, state, used = state.noSmb.active, onBasalClick = if (state.basalSum != null) ({ showBasalSum = true }) else null) }
                        ?: BarTrack(segments = emptyList())
                }
            }
            }
        }
        Part(SUMMARY_PART) {
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            if (state.smbLine.isNotEmpty()) EquationNote(state.smbLine, toneColor(state.smbTone))
            state.notGiven?.let {
                Text(
                    text = stringResource(UiStrings.chip_details_not_given, it.amount),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            // The max basal label under its line, at the bottom of the bars
            StackedBarRows(
                state.maxBasalFraction,
                limit,
                zeroFraction = 0f,
                limitLabel = maxLabel,
                onLimitClick = onMaxClick,
                onLimitClickLabel = stringResource(UiStrings.chip_details_max_basal_how)
            ) {
                ReferenceRows()
                listOf(noSmbLabel to state.noSmb, withSmbLabel to state.withSmb).forEach { (label, it) ->
                    BarRow(
                        label = label,
                        // The used route is bold, the other crossed out: no "used" text, so the minutes fit
                        value = it.bar?.text ?: stringResource(UiStrings.chip_details_none_value),
                        segments = buildList {
                            val bar = it.bar ?: return@buildList
                            add(if (it.active) TrackSegment(0f, bar.fraction, tempBasal, style = SegmentStyle.LIGHT) else TrackSegment(0f, bar.fraction, grey))
                            state.notGiven?.takeIf { _ -> it.active }?.let { ng -> add(TrackSegment(state.maxBasalFraction ?: 1f, ng.requestedFraction, basal, outline = true)) }
                        },
                        onLabelClick = { option = label to it },
                        onLabelClickLabel = stringResource(UiStrings.chip_details_what_is, label),
                        emphasis = if (it.active) basalText else null,
                        struck = !it.active,
                        valueBold = it.active
                    )
                }
            }
        }
        }
    }
    state.maxBasalSource?.let { if (showMaxBasal) MaxBasalDialog(it, onDismiss = { showMaxBasal = false }) }
    state.basalSum?.let { if (showBasalSum) BasalSumDialog(it, onDismiss = { showBasalSum = false }) }
    option?.let { (title, it) ->
        InfoDialog(title, onDismiss = { option = null }) {
            it.info.forEach { line -> EquationNote(line) }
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
    }
    needed.predLow?.let { if (showPredLow) PredLowDialog(it, onDismiss = { showPredLow = false }) }
}

/**
 * How Pred ↓ is made, step by step as `DetermineBasalSMB` makes it: the blend of COB and ZT·UAM, then each max() and
 * min() as bars on one BG scale with a line at the result (the value not taken crossed out, its bar in its colour),
 * with where the average and eventual BG come from before their step. Dividers between the steps.
 */
@Composable
private fun PredLowDialog(p: PredLowSource, onDismiss: () -> Unit) {
    val cobColor = AapsTheme.generalColors.cobPrediction
    val uamColor = AapsTheme.generalColors.uamPrediction
    val cobLow = stringResource(UiStrings.chip_details_marker_lowest_name, stringResource(CoreUiStrings.cob))
    val ztUamLow = stringResource(UiStrings.chip_details_zt_uam_low)
    var devInfo by remember { mutableStateOf(false) }
    var ztUamInfo by remember { mutableStateOf(false) }
    val showZtUam = if (p.ztUamCalc != null) ({ ztUamInfo = true }) else null
    val ztUamHow = stringResource(UiStrings.chip_details_zt_uam_how)
    InfoDialog(stringResource(UiStrings.chip_details_pred_low_how), onDismiss) {
        // The result first, in one line; the steps below are for who wants to follow them
        EquationNote(stringResource(UiStrings.chip_details_pred_low_result, p.minPred))
        // 1. The blend of COB and ZT·UAM, when that branch was taken
        if (p.branch == PredLowBranch.IOB_COB_BLEND && p.blend != null && p.cob != null && p.ztUam != null) EquationBox {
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
                EquationTerm(p.ztUam, ztUamLow, uamColor, onClick = showZtUam, onClickLabel = ztUamHow)
                EquationOp(Op.APPROX)
                EquationTerm(p.blend, stringResource(UiStrings.chip_details_blend), result = true)
            }
        }
        // 2. The branch: the highest value
        PredLowStepView(p.branchStep, onZtUamClick = showZtUam)
        // 3. Where the average comes from, then the average lid
        HorizontalDivider()
        p.average?.let { PredAverageSum(it) }
        p.avgNotes.forEach { EquationNote(it) }
        PredLowStepView(p.avgStep)
        // 4. The COB lid
        p.cobStep?.let {
            HorizontalDivider()
            PredLowStepView(it)
            EquationNote(stringResource(UiStrings.chip_details_cob_max_note))
        }
        // 5. Where eventual BG comes from, then the needed sum takes the lower of Pred ↓ and eventual BG
        HorizontalDivider()
        p.eventualSum?.let { EventualSum(it, onDevClick = { devInfo = true }) }
        PredLowStepView(p.lowestStep)
        EquationNote(stringResource(UiStrings.chip_details_pred_low_note))
    }
    p.eventualSum?.let { e -> if (devInfo) DevDialog(e, onDismiss = { devInfo = false }) }
    p.ztUamCalc?.let { if (ztUamInfo) ZtUamDialog(it, onDismiss = { ztUamInfo = false }) }
}

/**
 * How ZT·UAM ↓ is made, in the case the run took: first the check that picks the case, then the sum. Opened from
 * ZT·UAM ↓ in the Pred ↓ popup.
 */
@Composable
private fun ZtUamDialog(c: ZtUamCalc, onDismiss: () -> Unit) {
    val uamColor = AapsTheme.generalColors.uamPrediction
    val ztColor = AapsTheme.generalColors.ztPrediction
    val lowColor = MaterialTheme.colorScheme.error
    val targetColor = AapsTheme.elementColors.tempTarget
    val uam = stringResource(UiStrings.chip_details_marker_lowest_name, guardCurveName(PredictionCurve.UAM))
    val zt = stringResource(UiStrings.chip_details_marker_lowest_name, guardCurveName(PredictionCurve.ZT))
    val low = stringResource(UiStrings.chip_details_low_label)
    val target = stringResource(CoreUiStrings.target_label)
    val result = stringResource(UiStrings.chip_details_zt_uam_low)
    val blended = stringResource(UiStrings.chip_details_blend)
    InfoDialog(stringResource(UiStrings.chip_details_zt_uam_how), onDismiss) {
        EquationBox {
            // 1. Which case
            EquationRow(compact = true) {
                when (c.case) {
                    ZtUamCase.BELOW_LOW -> {
                        EquationTerm(c.zt, zt, ztColor)
                        EquationOp(Op.LESS)
                        EquationTerm(c.low, low, lowColor)
                    }
                    ZtUamCase.BLEND     -> {
                        EquationTerm(c.low, low, lowColor)
                        EquationOp(Op.LESS_EQUAL)
                        EquationTerm(c.zt, zt, ztColor)
                        EquationOp(Op.LESS)
                        EquationTerm(c.target, target, targetColor)
                    }
                    ZtUamCase.ABOVE_UAM,
                    ZtUamCase.UAM       -> {
                        EquationTerm(c.zt, zt, ztColor)
                        EquationOp(Op.GREATER_EQUAL)
                        EquationTerm(c.target, target, targetColor)
                    }
                }
            }
            if (c.case == ZtUamCase.ABOVE_UAM || c.case == ZtUamCase.UAM) EquationRow(compact = true) {
                EquationTerm(c.zt, zt, ztColor)
                EquationOp(if (c.case == ZtUamCase.ABOVE_UAM) Op.GREATER else Op.LESS_EQUAL)
                EquationTerm(c.uam, uam, uamColor)
            }
            // 2. The blend toward UAM ↓
            if (c.case == ZtUamCase.BLEND) {
                EquationRow(compact = true) {
                    EquationOp(Op.OPEN)
                    EquationTerm(c.zt, zt, ztColor)
                    EquationOp(Op.MINUS)
                    EquationTerm(c.low, low, lowColor)
                    EquationOp(Op.CLOSE)
                    EquationOp(Op.DIVIDE)
                    EquationOp(Op.OPEN)
                    EquationTerm(c.target, target, targetColor)
                    EquationOp(Op.MINUS)
                    EquationTerm(c.low, low, lowColor)
                    EquationOp(Op.CLOSE)
                    EquationOp(Op.APPROX)
                    EquationTerm(c.pct, "", result = true)
                }
                EquationRow(compact = true) {
                    EquationTerm(c.uam, uam, uamColor)
                    EquationOp(Op.TIMES)
                    EquationTerm(c.pct, "")
                    EquationOp(Op.PLUS)
                    EquationTerm(c.zt, zt, ztColor)
                    EquationOp(Op.TIMES)
                    EquationTerm(c.rest, "")
                    EquationOp(Op.APPROX)
                    EquationTerm(c.blended, blended, result = true)
                }
            }
            // 3. The result
            EquationRow(compact = true) {
                if (c.case == ZtUamCase.UAM) EquationTerm(c.uam, uam, uamColor)
                else {
                    EquationOp(Op.OPEN)
                    EquationTerm(c.uam, uam, uamColor)
                    EquationOp(Op.PLUS)
                    if (c.case == ZtUamCase.BLEND) EquationTerm(c.blended, blended) else EquationTerm(c.zt, zt, ztColor)
                    EquationOp(Op.CLOSE)
                    EquationOp(Op.DIVIDE)
                    EquationOp("2")
                }
                EquationOp(if (c.approx || c.case == ZtUamCase.BLEND) Op.APPROX else Op.EQUALS)
                EquationTerm(c.result, result, uamColor, result = true)
            }
        }
    }
}

/**
 * One max() or min() of Pred ↓: its title, then the values as bars with a line at the result. The bars of the
 * prediction lines are lighter than their text, as the lines; the other values are in the text colour. A tap on
 * ZT·UAM ↓ opens [onZtUamClick].
 */
@Composable
private fun PredLowStepView(step: PredLowStep, onZtUamClick: (() -> Unit)? = null) {
    val ink = MaterialTheme.colorScheme.onSurface
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(stringResource(if (step.max) UiStrings.chip_details_max_step else UiStrings.chip_details_min_step), ink)
        StackedBarRows(step.resultFraction, ink, limitLabel = step.result, labelWeight = PRED_LABEL_WEIGHT) {
            step.bars.forEach { bar ->
                val color = predLowColor(bar.term)
                BarRow(
                    label = predLowName(bar.term),
                    value = bar.value,
                    // The bar keeps its colour; a value the step did not take is crossed out
                    segments = listOf(TrackSegment(0f, bar.fraction, if (bar.term in LINE_TERMS) color.copy(alpha = PRED_BAR_ALPHA) else color)),
                    emphasis = color,
                    struck = !bar.used,
                    onLabelClick = onZtUamClick.takeIf { bar.term == PredLowTerm.ZT_UAM },
                    onLabelClickLabel = stringResource(UiStrings.chip_details_zt_uam_how),
                    labelWeight = PRED_LABEL_WEIGHT
                )
            }
        }
    }
}

/** The colour of a value of Pred ↓: its prediction line, else the text colour. */
@Composable
private fun predLowColor(term: PredLowTerm): Color = when (term) {
    PredLowTerm.IOB              -> AapsTheme.generalColors.iobPrediction
    PredLowTerm.COB,
    PredLowTerm.COB_MAX          -> AapsTheme.generalColors.cobPrediction
    PredLowTerm.ZT_UAM           -> AapsTheme.generalColors.uamPrediction
    PredLowTerm.ZT               -> AapsTheme.generalColors.ztPrediction
    PredLowTerm.BLEND,
    PredLowTerm.GUARD,
    PredLowTerm.PRED_LOW,
    PredLowTerm.AVERAGE,
    PredLowTerm.EVENTUAL         -> MaterialTheme.colorScheme.onSurface
}

/** The short name of a value of Pred ↓. */
@Composable
private fun predLowName(term: PredLowTerm): String = when (term) {
    PredLowTerm.IOB      -> stringResource(UiStrings.chip_details_marker_lowest_name, stringResource(CoreUiStrings.iob))
    PredLowTerm.COB      -> stringResource(UiStrings.chip_details_marker_lowest_name, stringResource(CoreUiStrings.cob))
    PredLowTerm.ZT_UAM   -> stringResource(UiStrings.chip_details_zt_uam_low)
    PredLowTerm.BLEND    -> stringResource(UiStrings.chip_details_blend)
    PredLowTerm.GUARD    -> stringResource(UiStrings.chip_details_guard_label)
    PredLowTerm.PRED_LOW -> stringResource(UiStrings.chip_details_pred_low)
    PredLowTerm.AVERAGE  -> stringResource(UiStrings.chip_details_average)
    PredLowTerm.COB_MAX  -> stringResource(UiStrings.chip_details_cob_max)
    PredLowTerm.EVENTUAL -> stringResource(UiStrings.chip_details_eventual)
    PredLowTerm.ZT       -> stringResource(UiStrings.chip_details_marker_lowest_name, guardCurveName(PredictionCurve.ZT))
}

/** Where the average comes from: the line ends mixed as `DetermineBasalSMB` mixes them, then raised to ZT ↓. */
@Composable
private fun PredAverageSum(a: PredLowAverage) {
    val average = stringResource(UiStrings.chip_details_average)
    EquationBox {
        Text(stringResource(UiStrings.chip_details_avg_from), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth())
        EquationRow(compact = true) {
            if (a.half) EquationOp(Op.OPEN)
            val shares = listOf(a.carbsShare to UiStrings.chip_details_carbs_left_label, a.restShare to UiStrings.chip_details_rest_label)
            a.parts.forEachIndexed { i, (curve, value) ->
                if (i > 0) EquationOp(Op.PLUS)
                shares.getOrNull(i)?.first?.let {
                    EquationTerm(it, stringResource(shares[i].second))
                    EquationOp(Op.TIMES)
                }
                EquationTerm(value, stringResource(UiStrings.chip_details_marker_end_name, guardCurveName(curve)), guardCurveColor(curve))
            }
            if (a.half) {
                EquationOp(Op.CLOSE)
                EquationOp(Op.DIVIDE)
                EquationOp("2")
            }
            EquationOp(if (a.approx || a.carbsShare != null) Op.APPROX else Op.EQUALS)
            EquationTerm(a.value, average, result = a.raise == null)
        }
    }
    // Raised to the lowest ZT value when that is higher
    a.raise?.let { PredLowStepView(it) }
}

/** The bars of the prediction lines in Pred ↓ are lighter than their text, as the lines. */
private const val PRED_BAR_ALPHA = 0.7f

/** The values of Pred ↓ that come from a prediction line. */
private val LINE_TERMS = setOf(PredLowTerm.IOB, PredLowTerm.COB, PredLowTerm.COB_MAX, PredLowTerm.ZT_UAM, PredLowTerm.ZT)

/** Room for "COB above IOB". */
private const val PRED_LABEL_WEIGHT = 1.4f

/**
 * The rate without SMB as two rate charts: asked (basal + 2 × needed) and what the pump gets (up to max basal).
 * A tap on "Asked" shows the sum, a tap on "Basal" where the basal comes from.
 */
@Composable
private fun RateSumBar(rate: TbrRate, state: TbrDetailsUiState, used: Boolean, onBasalClick: (() -> Unit)?) {
    val tempBasal = if (used) AapsTheme.elementColors.tempBasal else notUsedColor()
    val limit = limitColor()
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        // First the sum, then asked (basal + 2 × needed) and what the pump gets (up to max basal), as the With SMB route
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
                    result = true
                )
                // No arrow down to max basal here: the pump bar below stops at the max line when max basal cuts the rate
            }
        }
        rate.bars?.let { RateBars(it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            LegendItem(
                text = stringResource(UiStrings.chip_details_name_value, stringResource(CoreUiStrings.basal), rate.basal),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = SwatchStyle.DASHED_LINE,
                onClick = onBasalClick,
                onClickLabel = stringResource(UiStrings.chip_details_basal_how)
            )
            if (state.maxBasal.isNotEmpty() && rate.bars?.maxRateFraction != null) LegendItem(stringResource(UiStrings.chip_details_max, state.maxBasal), limit, SwatchStyle.LINE)
        }
    }
}

/**
 * Step 3, SMB path: naive, IOB ↓, their average and the target on one BG line. The gap from the average up
 * to the target is what the loop holds back as a low temp.
 */
@Composable
private fun SmbLowTempBar(low: TbrSmbLowTemp, smbGiven: Boolean) {
    // First the BG line the sums are made from, then the sums and the rate charts
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SmbAverageLine(low)
        low.hold?.let { HoldBackSums(it, low) }
        low.bars?.let { RateBars(it) }
        if (low.note.isNotEmpty()) EquationNote(low.note)
        if (smbGiven && low.lowTempSet) EquationNote(stringResource(UiStrings.chip_details_smb_holds_basal))
    }
}

/**
 * The rate of 0..60 min as two charts, asked and what the pump got: time to the right, the rate as height in % of
 * the basal (a % axis on the left, a dashed line at 100 %), so the area is insulin. Filled = basal given, hollow
 * dashed = basal held back (below 100 %). A tick at the asked minutes, a red line along the bottom of a zero temp,
 * max basal dashed. The labels are short; a tap shows the long text.
 */
@Composable
private fun RateBars(bars: TbrRateBars) {
    val askedColor = if (bars.askedDropped) notUsedColor() else AapsTheme.elementColors.tempBasal
    val pumpColor = AapsTheme.elementColors.tempBasal
    val label = MaterialTheme.typography.labelSmall
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    // The hold back in the colour of its sum ("held back"), so it is clear which is which
    val ink = if (bars.hold) AapsTheme.elementColors.insulin else MaterialTheme.colorScheme.onSurface
    // One height scale for both: 100 % at the top, or room for the highest rate and max basal
    val highest = maxOf(1f, bars.askedRateFraction, bars.pumpRateFraction, bars.maxRateFraction ?: 0f)
    val top = if (highest > 1f) highest * RATE_HEADROOM else 1f
    val tick = bars.askedFraction.takeIf { bars.showTick && bars.askedMinutes > 0 && bars.askedOff == null }
    // % axis: 0, 100 and max basal when it is above 100 %
    val axis = listOfNotNull(0f, 1f, bars.maxRateFraction?.takeIf { it > 1f })
    val axisLabels = axis.map { stringResource(CoreUiStrings.units_format_percent, (it * FULL_PERCENT).roundToInt()) }
    val measurer = rememberTextMeasurer()
    val gutter = with(LocalDensity.current) { (axisLabels.maxOf { measurer.measure(it, label).size.width }.toDp()) + AapsSpacing.small }
    var info by remember { mutableStateOf<String?>(null) }
    val askedTitle = stringResource(UiStrings.chip_details_asked)
    val pumpTitle = stringResource(CoreUiStrings.pump)
    @Composable
    fun Title(title: String, value: String, more: String, color: Color, end: String? = null) {
        Row(modifier = Modifier.fillMaxWidth().padding(start = gutter)) {
            Text(
                stringResource(InterfacesStrings.confirmation_line, title, value),
                style = label,
                color = color,
                textDecoration = if (more.isNotEmpty()) TextDecoration.Underline else null,
                modifier = Modifier
                    .weight(1f)
                    .then(if (more.isNotEmpty()) Modifier.clickable(onClickLabel = stringResource(UiStrings.chip_details_what_is, title), role = Role.Button, onClick = { info = title }) else Modifier)
            )
            end?.let { Text(it, style = label, color = color) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraSmall)) {
        Title(askedTitle, bars.asked, bars.askedInfo, if (bars.askedDropped) quiet else ink, bars.askedOff)
        RateBar(until = bars.askedFraction, rate = bars.askedRateFraction, top = top, color = askedColor, tick = tick, maxRate = bars.maxRateFraction, axis = axis, axisLabels = axisLabels, gutter = gutter)
        Title(pumpTitle, bars.pump, bars.pumpInfo, ink)
        RateBar(until = bars.pumpFraction, rate = bars.pumpRateFraction, top = top, color = pumpColor, tick = tick, maxRate = bars.maxRateFraction, zeroColor = MaterialTheme.colorScheme.error, axis = axis, axisLabels = axisLabels, gutter = gutter)
        Row(modifier = Modifier.fillMaxWidth().padding(start = gutter)) {
            Text(HOLD_AXIS_START, style = label, color = quiet)
            Text(stringResource(CoreUiStrings.format_mins, bars.axisMinutes / 2), style = label, color = quiet, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text(stringResource(CoreUiStrings.format_mins, bars.axisMinutes), style = label, color = quiet)
        }
    }
    info?.let { title ->
        InfoDialog(title, onDismiss = { info = null }) { EquationNote(if (title == askedTitle) bars.askedInfo else bars.pumpInfo) }
    }
}

/**
 * One rate chart: from 0 to [until] (0..1 of 60 min) the rate is [rate] × basal, after it the basal. The height is
 * 0..[top] × basal, with the % labels [axisLabels] at [axis] in the [gutter] on the left. The given part is filled
 * from the bottom, the held back part (up to the basal) is hollow.
 */
@Composable
private fun RateBar(
    until: Float,
    rate: Float,
    top: Float,
    color: Color,
    tick: Float?,
    maxRate: Float?,
    axis: List<Float>,
    axisLabels: List<String>,
    gutter: Dp,
    zeroColor: Color? = null
) {
    val track = MaterialTheme.colorScheme.surfaceContainerLow
    val ink = MaterialTheme.colorScheme.onSurface
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val limit = limitColor()
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = quiet)
    val layouts = axisLabels.map { measurer.measure(it, labelStyle) }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(RATE_BAR_HEIGHT)
    ) {
        val left = gutter.toPx()
        val w = size.width - left
        val h = size.height
        fun y(r: Float) = h * (1 - (r / top).coerceIn(0f, 1f))
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
        // The % axis, each label centred on its height and kept inside the chart. The highest first: a label that
        // would touch one already drawn is left out (0 % goes first, max basal and 100 % stay)
        val drawn = mutableListOf<ClosedFloatingPointRange<Float>>()
        axis.indices.sortedByDescending { axis[it] }.forEach { i ->
            val layout = layouts[i]
            val ly = (y(axis[i]) - layout.size.height / 2f).coerceIn(0f, h - layout.size.height)
            val span = ly..(ly + layout.size.height)
            if (drawn.none { it.start < span.endInclusive && span.start < it.endInclusive }) {
                drawn.add(span)
                drawText(layout, topLeft = Offset(left - layout.size.width - 4.dp.toPx(), ly))
            }
        }
        drawRoundRect(track, Offset(left, 0f), Size(w, h), CornerRadius(4.dp.toPx()))
        val split = left + w * until.coerceIn(0f, 1f)
        val basalY = y(1f)
        // As the basal of the main graph: a light fill with a solid line on top
        val lineWidth = 2.dp.toPx()
        val rateY = y(rate)
        // Full basal after the temp
        if (split < size.width) {
            drawRect(color.copy(alpha = HOLD_FILL_ALPHA), Offset(split, basalY), Size(size.width - split, h - basalY))
            drawLine(color, Offset(split, basalY), Offset(size.width, basalY), lineWidth)
        }
        if (split > left) {
            // The rate of the temp, filled from the bottom
            if (rate > 0f) drawRect(color.copy(alpha = HOLD_FILL_ALPHA), Offset(left, rateY), Size(split - left, h - rateY))
            drawLine(color, Offset(left, rateY), Offset(split, rateY), lineWidth)
            if (split < size.width) drawLine(color, Offset(split, rateY), Offset(split, basalY), lineWidth)
            // Below the basal: the held back part is hollow
            val stroke = 1.5.dp.toPx()
            if (rate < 1f && rateY - basalY > stroke)
                drawRect(color, Offset(left + stroke / 2, basalY + stroke / 2), Size(split - left - stroke, rateY - basalY - stroke), style = Stroke(stroke, pathEffect = dash))
            // A zero temp: a red line along the bottom, as in the low glucose suspend bar
            if (zeroColor != null && rate == 0f) {
                val line = 3.dp.toPx()
                drawRect(zeroColor, Offset(left, h - line), Size(split - left, line))
            }
        }
        // 100 % = the basal, dashed; max basal a solid line, so the two do not look alike
        drawLine(quiet, Offset(left, basalY), Offset(size.width, basalY), 1.dp.toPx(), pathEffect = dash)
        maxRate?.let { m -> drawLine(limit, Offset(left, y(m)), Offset(size.width, y(m)), 1.5.dp.toPx()) }
        tick?.let { drawLine(ink, Offset(left + w * it, 0f), Offset(left + w * it, h), 2.dp.toPx()) }
    }
}

/** The rate charts: their height, the strength of the given part, room above the highest rate and the axes. */
private val RATE_BAR_HEIGHT = 96.dp
private const val HOLD_FILL_ALPHA = 0.35f
private const val RATE_HEADROOM = 1.1f
private const val FULL_PERCENT = 100
private const val HOLD_AXIS_START = "0"

/**
 * How the SMB low temp is made: `( target − average ) ÷ ISF = held back`, `held back ÷ basal → minutes`, then
 * `basal × ( 30 − minutes ) ÷ 30 = rate` for 30 min, or a zero temp.
 */
@Composable
private fun HoldBackSums(hold: TbrHoldBack, low: TbrSmbLowTemp) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val insulin = AapsTheme.elementColors.insulin
    val heldBack = stringResource(UiStrings.chip_details_held_back_label)
    val minutes = stringResource(UiStrings.chip_details_minutes_label)
    EquationBox {
        EquationRow(compact = true) {
            EquationOp(Op.OPEN)
            EquationTerm(low.target, stringResource(CoreUiStrings.target_label), AapsTheme.elementColors.tempTarget)
            EquationOp(Op.MINUS)
            EquationTerm(low.average, stringResource(UiStrings.chip_details_average))
            EquationOp(Op.CLOSE)
            EquationOp(Op.DIVIDE)
            EquationTerm(hold.isf, stringResource(CoreUiStrings.isf_short), isfTextColor())
            EquationOp(Op.EQUALS)
            EquationTerm(hold.insulin, heldBack, insulin, result = true)
        }
        EquationRow(compact = true) {
            EquationTerm(hold.insulin, heldBack, insulin)
            EquationOp(Op.DIVIDE)
            EquationTerm(hold.basal, stringResource(CoreUiStrings.basal), tempBasal)
            EquationOp(Op.ARROW)
            EquationTerm(hold.minutes, minutes, result = true)
        }
        EquationRow(compact = true) {
            hold.lowRate?.let { rate ->
                EquationTerm(hold.basal, stringResource(CoreUiStrings.basal), tempBasal)
                EquationOp(Op.TIMES)
                EquationOp(Op.OPEN)
                EquationTerm(HOLD_BACK_MINUTES, "")
                EquationOp(Op.MINUS)
                EquationTerm(hold.minutes, minutes)
                EquationOp(Op.CLOSE)
                EquationOp(Op.DIVIDE)
                EquationTerm(HOLD_BACK_MINUTES, "")
                EquationOp(Op.EQUALS)
                EquationTerm(rate, low.duration, tempBasal, result = true)
            }
            hold.zeroTemp?.let {
                EquationTerm(hold.minutes, minutes)
                EquationOp(Op.ARROW)
                EquationTerm(it, stringResource(UiStrings.chip_details_zero_temp), tempBasal, result = true)
            }
        }
    }
}

/** The 30 min of the SMB low temp sum. A plain number, the same in every language. */
private const val HOLD_BACK_MINUTES = "30"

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
                    EquationTerm(sum.profile, stringResource(CoreUiStrings.profile), notUsedColor())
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

/** Zero temp route, the needed sum: the guard (or BG) below the low limit, `( target − guard ) ÷ ISF = U to make up`. */
@Composable
private fun LowGuardNeeded(low: TbrLowGuard) {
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
    }
}

/** Zero temp route, the temp: U to make up ÷ basal → minutes in steps of 30, then asked and pump as rate charts. */
@Composable
private fun LowGuardMinutes(low: TbrLowGuard) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    EquationBox {
        // 60 × U ÷ basal = minutes, then in steps of 30, from 30 to 120 min
        EquationRow {
            EquationTerm(low.worstCase, stringResource(UiStrings.chip_details_to_make_up), AapsTheme.elementColors.insulin)
            if (low.basal.isNotEmpty()) {
                EquationOp(Op.DIVIDE)
                EquationTerm(low.basal, stringResource(CoreUiStrings.basal), tempBasal)
            }
            EquationOp(Op.ARROW)
            EquationTerm(low.duration, stringResource(UiStrings.chip_details_zero_temp), tempBasal, result = true)
        }
        EquationNote(stringResource(UiStrings.chip_details_zero_temp_steps))
    }
    low.bars?.let { RateBars(it) }
}

/** The check that ended the run on the basal, then the temp it set or asked for. */
@Composable
private fun CheckRow(check: TbrCheck) {
    val delta = AapsTheme.generalColors.bgDelta
    val tempBasal = AapsTheme.elementColors.tempBasal
    EquationBox {
        // How Δ min is made, for the two delta checks
        check.pick?.let { DeltaPickRow(it) }
        EquationRow(compact = true) {
            when (check.kind) {
                TbrCheckKind.NAIVE_40    -> {
                    EquationTerm(check.left, stringResource(UiStrings.chip_details_naive))
                    EquationOp(Op.LESS)
                    EquationTerm(check.right, "")
                }
                TbrCheckKind.RISING, TbrCheckKind.DELTA_BELOW -> {
                    EquationTerm(check.left, stringResource(UiStrings.chip_details_min_delta_label), delta)
                    EquationOp(if (check.kind == TbrCheckKind.RISING) Op.GREATER else Op.LESS)
                    EquationTerm(check.right, stringResource(UiStrings.chip_details_expected_delta_label))
                }
                TbrCheckKind.IN_RANGE    -> {
                    EquationOp(Op.MIN_OPEN)
                    EquationTerm(check.left, stringResource(UiStrings.chip_details_eventual), struck = check.leftUsed == false)
                    EquationOp(Op.COMMA)
                    EquationTerm(check.left2, stringResource(UiStrings.chip_details_pred_low), struck = check.leftUsed == true)
                    EquationOp(Op.CLOSE)
                    EquationOp(Op.LESS)
                    EquationTerm(check.right, stringResource(UiStrings.chip_details_max_bg), AapsTheme.elementColors.tempTarget)
                }
                TbrCheckKind.IOB_MAX     -> {
                    EquationTerm(check.left, stringResource(CoreUiStrings.iob), iobColor())
                    EquationOp(Op.GREATER)
                    EquationTerm(check.right, stringResource(UiStrings.chip_details_max_iob), limit = true)
                }
            }
            if (check.result.isNotEmpty()) {
                EquationOp(Op.ARROW)
                EquationTerm(check.result, stringResource(CoreUiStrings.temp_basal), tempBasal, result = true)
            }
        }
    }
}

/** The running temp was kept: asked → running at the time of the run, then the rule that kept it. */
@Composable
private fun KeepChain(keep: TbrKeep) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    EquationBox {
        EquationRow(compact = true) {
            if (keep.asked.isNotEmpty()) {
                EquationTerm(keep.asked, stringResource(UiStrings.chip_details_asked), tempBasal)
                EquationOp(Op.ARROW)
            }
            EquationTerm(keep.running, stringResource(UiStrings.chip_details_running_at, keep.runAt), tempBasal, result = true)
        }
        EquationNote(keep.rule)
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
            EquationTerm(low.rate, stringResource(CoreUiStrings.units_insulin_rate))
            EquationOp(Op.ARROW)
            EquationTerm(low.result, stringResource(if (low.zeroTemp) UiStrings.chip_details_zero_temp else CoreUiStrings.temp_basal), tempBasal, result = true)
        }
        if (low.zeroTemp) EquationNote(stringResource(UiStrings.chip_details_zero_temp_below_0))
    }
    low.bars?.let { RateBars(it) }
}

/** The short name of a route. */
@Composable
private fun routeName(route: TbrRoute): String = stringResource(
    when (route) {
        TbrRoute.ZERO_TEMP    -> UiStrings.chip_details_route_zero
        TbrRoute.BELOW_TARGET -> UiStrings.chip_details_route_below
        TbrRoute.ABOVE_TARGET -> UiStrings.chip_details_route_above
    }
)

/**
 * The route as a decision tree: the questions in the order `DetermineBasalSMB` asks them, each with its values, and
 * where each answer leads. The path this run took is in the basal colour, the rest grey. A tap explains the routes.
 */
@Composable
private fun RouteTree(route: TbrRouteState) {
    var open by remember { mutableStateOf(false) }
    val tint = AapsTheme.elementColors.tempBasal
    val grey = MaterialTheme.colorScheme.onSurfaceVariant
    val none = stringResource(UiStrings.chip_details_none_value)
    val zero = route.route == TbrRoute.ZERO_TEMP
    val below = route.route == TbrRoute.BELOW_TARGET
    val above = route.route == TbrRoute.ABOVE_TARGET
    val withSmb = stringResource(UiStrings.chip_details_with_smb)
    val noSmb = noSmbLabel()
    val name = routeName(route.route)
    val title = if (above) stringResource(UiStrings.chip_details_route_part, name, if (route.withSmb) withSmb else noSmb) else name
    @Composable
    fun Node(text: String, on: Boolean, bold: Boolean = false) =
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (on) tint else grey, fontWeight = if (bold && on) FontWeight.Bold else null)
    /** A question, and its yes branch to [target]. [asked]: the run came to this question. */
    @Composable
    fun Question(question: String, asked: Boolean, yes: Boolean, target: String) =
        Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium), verticalAlignment = Alignment.CenterVertically) {
            Node(question.ifEmpty { none }, asked)
            Node(stringResource(UiStrings.chip_details_route_yes), yes)
            Node(target, yes, bold = true)
        }
    @Composable
    fun No(on: Boolean) = Box(modifier = Modifier.padding(start = AapsSpacing.large)) { Node(stringResource(UiStrings.chip_details_route_no_down), on) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(tint.copy(alpha = GUARD_BOX_ALPHA))
            .clickable(role = Role.Button, onClickLabel = stringResource(UiStrings.chip_details_route_how), onClick = { open = true })
            .padding(AapsSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)
    ) {
        Text(
            stringResource(UiStrings.chip_details_route_title, title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = tint,
            textDecoration = TextDecoration.Underline
        )
        Question(route.lowQuestion, asked = true, yes = zero, target = routeName(TbrRoute.ZERO_TEMP))
        No(!zero)
        Question(route.eventualQuestion, asked = !zero, yes = below, target = routeName(TbrRoute.BELOW_TARGET))
        No(above)
        // Above target splits on SMB
        Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            Node(routeName(TbrRoute.ABOVE_TARGET), above, bold = true)
            Node(stringResource(UiStrings.chip_details_route_question_smb), above)
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                    Node(stringResource(UiStrings.chip_details_route_yes), above && route.withSmb)
                    Node(withSmb, above && route.withSmb, bold = true)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                    Node(stringResource(UiStrings.chip_details_route_no_side), above && !route.withSmb)
                    Node(noSmb, above && !route.withSmb, bold = true)
                }
            }
        }
    }
    if (open) InfoDialog(stringResource(UiStrings.chip_details_route_how), onDismiss = { open = false }) {
        EquationNote(stringResource(UiStrings.chip_details_route_order))
        listOf(
            TbrRoute.ZERO_TEMP to UiStrings.chip_details_route_zero_info,
            TbrRoute.BELOW_TARGET to UiStrings.chip_details_route_below_info,
            TbrRoute.ABOVE_TARGET to UiStrings.chip_details_route_above_info
        ).forEach { (r, text) ->
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                SectionHeader(routeName(r), if (r == route.route) tint else grey)
                EquationNote(stringResource(text))
            }
        }
    }
}

/** The part index of the 4-bar summary, after the three routes. */
private const val SUMMARY_PART = 3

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
                    // min() takes the lowest, the others are crossed out (equal values: all kept)
                    EquationTerm(source.allowed, "", struck = source.allowed != source.result)
                    EquationOp(Op.COMMA)
                    EquationTerm(source.fromDaily, "", struck = source.fromDaily != source.result)
                    EquationOp(Op.COMMA)
                    EquationTerm(source.fromCurrent, "", struck = source.fromCurrent != source.result)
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
    var showFactor by remember { mutableStateOf(false) }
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
            EquationTerm(
                value = it,
                label = stringResource(UiStrings.chip_details_delta_factor),
                onClick = needed.deltaFactorSum?.let { { showFactor = true } },
                onClickLabel = stringResource(UiStrings.chip_details_delta_factor_how)
            )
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
    needed.deltaFactorSum?.let { if (showFactor) DeltaFactorDialog(it, onDismiss = { showFactor = false }) }
}

/** `( target − ( naive + dev ) ) ÷ 24 = to target`, then `BGI + to target = expected Δ`. Nothing when a value is not stored. */
@Composable
internal fun ExpectedDeltaRows(sum: DeltaFactorSum) {
    val bgi = sum.bgi ?: return
    val target = sum.target ?: return
    val eventual = sum.eventual ?: return
    val toTarget = sum.toTarget ?: return
    val toTargetLabel = stringResource(UiStrings.chip_details_to_target_label)
    // ( target − ( naive + dev ) ) ÷ 24 = to target
    EquationRow(compact = true) {
        EquationOp(Op.OPEN)
        EquationTerm(target, stringResource(CoreUiStrings.target_label), AapsTheme.elementColors.tempTarget)
        EquationOp(Op.MINUS)
        EquationTerm(eventual, stringResource(UiStrings.chip_details_naive_plus_dev_label))
        EquationOp(Op.CLOSE)
        EquationOp(Op.DIVIDE)
        EquationOp(EXPECTED_STEPS_TEXT)
        EquationOp(if (sum.toTargetApprox) Op.APPROX else Op.EQUALS)
        EquationTerm(toTarget, toTargetLabel)
    }
    // BGI + to target = Δ expected
    EquationRow(compact = true) {
        EquationTerm(bgi, stringResource(UiStrings.chip_details_bgi), iobColor())
        EquationOp(Op.PLUS)
        EquationTerm(toTarget, toTargetLabel)
        EquationOp(if (sum.expectedApprox) Op.APPROX else Op.EQUALS)
        EquationTerm(sum.expected, stringResource(UiStrings.chip_details_expected_delta_label), AapsTheme.generalColors.bgDelta, result = true)
    }
}

/** How the delta factor is made: expected Δ, then Δ min, then Δ min ÷ expected Δ. */
@Composable
private fun DeltaFactorDialog(sum: DeltaFactorSum, onDismiss: () -> Unit) {
    val delta = AapsTheme.generalColors.bgDelta
    val expectedLabel = stringResource(UiStrings.chip_details_expected_delta_label)
    InfoDialog(stringResource(UiStrings.chip_details_delta_factor_how), onDismiss) {
        EquationBox {
            ExpectedDeltaRows(sum)
            sum.deltas?.let { DeltaPickRow(it) }
            EquationRow(compact = true) {
                EquationTerm(sum.minDelta, stringResource(UiStrings.chip_details_min_delta_label), delta)
                EquationOp(Op.DIVIDE)
                EquationTerm(sum.expected, expectedLabel, delta)
                EquationOp(if (sum.approx) Op.APPROX else Op.EQUALS)
                EquationTerm(sum.factor, stringResource(UiStrings.chip_details_delta_factor), result = true)
            }
            EquationNote(stringResource(UiStrings.chip_details_delta_factor_info))
        }
    }
}

/** The 24 five-minute steps of 2 h in the expected delta sum. */
private const val EXPECTED_STEPS_TEXT = "24"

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

/** The arrow of a marker kind in the key: "→" for the end, "↓" for a lowest value. */
private fun MarkerKind.arrow(): TextRef = when (this) {
    MarkerKind.EVENTUAL -> UiStrings.chip_details_key_end
    else                -> UiStrings.chip_details_key_low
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
                    MaterialTheme.colorScheme.onSurface,
                    info = stringResource(UiStrings.chip_details_prediction_key) + "\n\n" + stringResource(UiStrings.chip_details_curve_missing)
                )
            }
            if (chart.full != null) CompactToggle(stringResource(UiStrings.chip_details_full_range), selected = fullRange, onClick = { fullRange = !fullRange })
        }
        // The keys sit in shaded boxes that touch the chart, above and under it
        val keyShade = MaterialTheme.colorScheme.surfaceContainer
        val corner = MaterialTheme.shapes.small
        Column {
            // Row 1: the marker symbols with only their arrow, each with its explanation on a tap
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(keyShade, corner.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize))
                    .padding(AapsSpacing.small)
            ) {
                MarkerKind.entries.forEach { kind ->
                    val name = stringResource(kind.texts().first)
                    LegendItem(stringResource(kind.arrow()), quiet, kind.swatch(), onClick = { legend = kind }, onClickLabel = stringResource(UiStrings.chip_details_what_is, name))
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
                shape = RectangleShape,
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
            Column(
                verticalArrangement = Arrangement.spacedBy(AapsSpacing.small),
                modifier = Modifier
                    .fillMaxWidth()
                    .background(keyShade, corner.copy(topStart = ZeroCornerSize, topEnd = ZeroCornerSize))
                    .padding(AapsSpacing.small)
            ) {
                // Row 2: the lines of the chart, each with its explanation
                FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                    // The values only: the colours say which line is which, a tap explains it
                    if (shown.lowY != null) LegendItem(shown.low, lowColor, SwatchStyle.DASHED_LINE, onClick = { showLow = true }, onClickLabel = stringResource(UiStrings.chip_details_low_how))
                    LegendItem(shown.target, target, SwatchStyle.DASHED_LINE, onClick = { showTarget = true }, onClickLabel = stringResource(UiStrings.chip_details_what_is, stringResource(CoreUiStrings.target_label)))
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

/**
 * One marker in the list of a tap: "COB ↓ 6.9" or "COB → 16.2" in the colour of its line, as in the other parts
 * of the dialogs, then what the mark is and what to know about where it is drawn.
 */
@Composable
private fun MarkerDetails(m: PredictionMarker, colors: Map<PredictionCurve, Color>) {
    EquationBox {
        listOfNotNull(m.curve, m.second).forEach { curve ->
            val name = stringResource(curveName(curve))
            Text(
                text = if (m.kind == MarkerKind.EVENTUAL) stringResource(UiStrings.chip_details_marker_end_value, name, m.value)
                else stringResource(UiStrings.chip_details_marker_lowest, name, m.value),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = colors.getValue(curve)
            )
        }
        EquationNote(stringResource(m.kind.texts().second))
        if (m.time.isNotEmpty()) EquationNote(stringResource(UiStrings.chip_details_marker_time, m.time))
        // The start time of "lowest after start" is only in its name
        if (m.kind == MarkerKind.LOWEST_AFTER_START && m.name.isNotEmpty()) EquationNote(m.name)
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
        SectionHeader(stringResource(UiStrings.chip_details_basal_window), MaterialTheme.colorScheme.onSurfaceVariant, unit = stringResource(CoreUiStrings.units_insulin_rate))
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
            description = if (chart.newTempY == null) stringResource(UiStrings.chip_details_basal_window) else stringResource(UiStrings.a11y_basal_window, chart.newTempRate, chart.newTempDuration),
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
