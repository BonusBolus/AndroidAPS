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
import app.aaps.core.interfaces.overview.IsfStep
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
import androidx.compose.foundation.layout.width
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
import androidx.compose.runtime.CompositionLocalProvider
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
internal const val GUARD_BOX_ALPHA = 0.12f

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
    /** The temp of this run on the same scale, e.g. "0.00 · 30m": set, or kept (the running temp). Null when cancelled or not known. */
    val tempBar: BarValue? = null,
    /** Whether the temp was really set on the pump, or only suggested (open loop, loop paused, old result). */
    val tempSet: Boolean = false,
    /** The loop cancelled the temp basal: the profile basal runs. */
    val cancelled: Boolean = false,
    /** Where max basal is on the same scale, 0..1. */
    val maxBasalFraction: Float? = null,
    /** Max basal with unit, e.g. "2.0 U/h". */
    val maxBasal: String = "",
    /** Where the basal in the algorithm comes from: profile basal × ratio. Null when not known. */
    val basalSum: TbrBasalSum? = null,
    /** The BG predictions of this loop run. Null when there are none. */
    val prediction: PredictionChart? = null,
    /** What the temp basal of this run is, and why: the box in the decision line. */
    val state: StateBoxState? = null,
    /** After which part the run decided: the decision line goes there and the parts after it are faded. */
    val decisionAt: TbrDecisionAt = TbrDecisionAt.TOP,
    /** The BG checks, as in the SMB dialog: the guard line and the delta rows. Null when not stored. */
    val guardBar: SmbGuardBar? = null,
    val delta: DeltaCheck? = null,
    val mix: SmbGuardMix? = null,
    /** BG below the low limit, but no zero temp because IOB is very low and BG rises. Null otherwise. */
    val lowGuardSkip: TbrLowGuardSkip? = null,
    /** IOB against max IOB as a bar. Null when not stored. */
    val iobBar: TbrIobBar? = null,
    /** The SMB average line: avg( naive , IOB ↓ ) against the target. Null when the SMB part did not run. */
    val smbLowTemp: TbrSmbLowTemp? = null,
    /** How the temp was worked out in this situation. Null without a run that the dialog can explain. */
    val calc: TbrCalc? = null,
    /** How the ISF of this run is made, shown when an ISF value is tapped. Null when not known. */
    val isf: TbrIsfSource? = null,
    /** The temp as asked and as the pump got it. Null when not known. */
    val rateBars: TbrRateBars? = null,
    /** The basal of the last hours and the new temp. Null when there is no basal history. */
    val basal: BasalChart? = null,
    /** The reason the algorithm gave, shown when no block explains the result. Empty otherwise. */
    val reason: String = "",
    /** The rate asked for was above max basal: the part that is not given. Null otherwise. */
    val notGiven: TbrNotGiven? = null,
    /** Where max basal comes from, shown when the max basal value is tapped. Master only, null otherwise. */
    val maxBasalSource: MaxBasalSource? = null,
    /** The colour of the decision line: red zero temp, blue any other rate, grey nothing known. */
    val decisionTone: DecisionTone = DecisionTone.NEUTRAL,
    /** The ISF the run used: variable with dynamic ISF, else profile. Every ISF value of the dialog shows it. */
    val isfKind: IsfKind = IsfKind.PROFILE,
    /** Variable ISF against the profile ISF, for its arrow. */
    val isfStep: IsfStep = IsfStep.SAME
)

/** The colour of a state box: green (allowed), red (blocked, low stop), the temp basal colour (a temp) or grey. */
enum class StateTone { GOOD, BAD, ACTIVE, NEUTRAL }

/** A state box: what happened ([title]) and why ([reason], may be empty). */
@Immutable
data class StateBoxState(val title: String, val reason: String, val tone: StateTone)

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

/** The route this run took ([route]), and [withSmb] whether SMB was on in this run. Sets which min delta notes apply. */
@Immutable
data class TbrRouteState(val route: TbrRoute, val withSmb: Boolean)

/**
 * Low glucose suspend: `guard < low`, `( target − guard ) ÷ ISF = U to make up`, which sets how long the zero temp
 * lasts (see [TbrMinutesSteps]). Plain numbers in the BG unit and U.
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
    val worstCase: String
)

/** A check of the temp basal part of `DetermineBasalSMB`, see [TbrCheck]. */
enum class TbrCheckKind { NAIVE_40, RISING, DELTA_BELOW, IN_RANGE, IOB_MAX }

/**
 * `left < right` (or `>`), as the check of [kind]: naive < 40, Δ min > Δ expected, Δ min < Δ expected,
 * `min( eventual , Pred ↓ ) < max BG` ([left2] is Pred ↓), IOB > max IOB. [holds] false turns the sign round
 * (e.g. `≥`). [pick] how Δ min is made, for the two delta checks. Plain numbers in their units.
 */
@Immutable
data class TbrCheck(
    val kind: TbrCheckKind, val left: String, val left2: String = "", val right: String, val pick: DeltaPick? = null,
    /** In `min( left , left2 )`: which one min() took; null = both (equal) or no min(). */
    val leftUsed: Boolean? = null,
    /** True when the check is true for this run, e.g. IOB is above max IOB. */
    val holds: Boolean = true,
    /** What the right value is, shown on a tap on it (max BG). Empty when there is no popup. */
    val rightInfo: String = ""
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
    /** Δ min against Δ expected as bars, as in the min delta popup. Null when the deltas are not stored: then only the sums. */
    val deltaFactorBars: DeltaPopup? = null,
    /** True when eventual BG is lower than Pred ↓, so the sum uses eventual BG. */
    val lowestIsEventual: Boolean = false,
    /** How Pred ↓ is made, shown on a tap. Null when not known. */
    val predLow: PredLowSource? = null,
    /** How eventual BG is made, shown on a tap on eventual on the low path. Null when not known. */
    val eventualSum: SmbEventual? = null,
    /** IOB and max IOB in U, e.g. "1.20" and "3.00", for the max IOB row. Empty when max IOB did not cut it. */
    val iob: String = "",
    val maxIob: String = "",
    /** How the ISF is made, shown on a tap on the ISF. Null when not known. */
    val isfSource: TbrIsfSource? = null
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

/**
 * One value of a [PredLowStep]: its text, where it is on the BG scale of the steps (0..1), and whether the step took
 * it. [origin]: the value it came from, whose colour its bar takes, e.g. the line that set Pred ↓ in the step before.
 */
@Immutable
data class PredLowBar(val term: PredLowTerm, val value: String, val fraction: Float, val used: Boolean, val origin: PredLowTerm? = null)

/**
 * `max( … )` or `min( … )` of Pred ↓ as bars, with a line at the [result]. Plain numbers in the BG unit. [resultTerm]:
 * the name the result gets ("7.2 → Pred ↓"); [final]: the value the next part uses, in a faint green box.
 */
@Immutable
data class PredLowStep(
    val max: Boolean,
    val bars: List<PredLowBar>,
    val result: String,
    val resultFraction: Float,
    val resultTerm: PredLowTerm? = null,
    val final: Boolean = false,
    /** The 0 line when a value is below 0, else 0 (the bars start at the left end). */
    val zero: Float = 0f
) {
    /** The value the result came from: the origin of the bar the step took. */
    val origin: PredLowTerm? get() = bars.firstOrNull { it.used }?.let { it.origin ?: it.term }
}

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
    val lowestStep: PredLowStep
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
    val note: String = ""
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
    val axisMinutes: Int = 60,
    /** The right axis: a height in × basal and its rate in U/h as a plain number, e.g. 1 to "0.89". Empty: no axis. */
    val rateAxis: List<Pair<Float, String>> = emptyList()
)

/**
 * The SMB hold back as `DetermineBasalSMB` makes it: `( target − average ) ÷ ISF = held back` (the minutes follow in
 * [TbrMinutesSteps]), then under 30 min [lowRate]. Plain numbers in the BG unit and U.
 */
@Immutable
data class TbrHoldBack(
    val target: String,
    val average: String,
    val isf: String,
    val insulin: String,
    /** The lower rate for 30 min, under 30 min held back. Null when it is a zero temp. */
    val lowRate: TbrLowRate? = null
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
 * Temp basal dialog. First the data in the order of the code: the predictions, the guard, the delta rows, in range,
 * IOB against max IOB and (SMB on) the SMB average line. The decision line, with its box, goes right after the part
 * where the run decided; the parts after it are faded. Then the calculation of this situation, the temp as asked
 * and as the pump got it, the profile, algorithm and temp basal bars, and the basal chart from 3 h ago to 2 h ahead.
 */
@Composable
fun TbrDetailsDialog(state: TbrDetailsUiState, onDismiss: () -> Unit) =
    CompositionLocalProvider(LocalRunIsfKind provides state.isfKind, LocalRunIsfStep provides state.isfStep) { TbrDetailsContent(state, onDismiss) }

@Composable
private fun TbrDetailsContent(state: TbrDetailsUiState, onDismiss: () -> Unit) {
    var info by remember { mutableStateOf<PredictionInfo?>(null) }
    ChipDetailsDialog(title = stringResource(CoreUiStrings.temp_basal), lines = state.lines, onDismiss = onDismiss) {
        state.timer?.let { LoopTimer(it) }
        if (!state.tempSet && !state.cancelled) EquationNote(stringResource(UiStrings.chip_details_not_set_note))
        if (state.cancelled) EquationNote(stringResource(UiStrings.chip_details_temp_cancelled))
        // TOP: before the predictions; else the ordinal + 1 is the number of parts of the code before the line
        val split = if (state.decisionAt == TbrDecisionAt.TOP) 0 else state.decisionAt.ordinal + 1
        // The checks, with their place in the code: those the run did go through are above the decision line
        val checks: List<Pair<Int, @Composable () -> Unit>> = listOf(
            0 to { state.prediction?.let { chart -> PredictionSection(chart, onInfo = { info = it }) } },
            1 to {
                state.guardBar?.let { GuardChecks(it, state.mix, state.prediction?.lowSource) }
                state.lowGuardSkip?.let { LowGuardSkipRows(it) }
            },
            2 to {
                Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
                    state.delta?.let { DeltaChecks(it, divider = state.guardBar != null) }
                    // Close under the BG change: in the code IOB comes after in range (SMB off only), so grey when
                    // the run decided before it
                    state.iobBar?.let { IobBarCheck(it, used = IOB_PART < split) }
                }
            }
        )
        // The part of the SMB route (the SMB line): under the decision line. In range is only in the calculation
        val route: List<Pair<Int, @Composable () -> Unit>> = listOf(
            5 to { state.smbLowTemp?.let { SmbHoldBackLine(it) } }
        )
        checks.filter { it.first < split }.forEach { it.second() }
        state.state?.let { DecisionLine(it.title, it.reason, state.decisionTone) }
        route.filter { it.first < split }.forEach { it.second() }
        val notReached = (checks + route).filter { it.first >= split }
        if (notReached.isNotEmpty()) AfterDecision(faded = true) { notReached.forEach { it.second() } }
        // The calculation starts with its own line; without it a divider
        if (state.calc == null) HorizontalDivider()
        // How the temp was worked out in this situation, then what was asked and what the pump got
        state.calc?.let { TbrCalculation(it, state.isf, state.basalSum, state.maxBasalSource, state.mix) }
        state.rateBars?.let { RateBars(it) }
        RateSummary(state)
        state.basal?.let { BasalSection(it) }
        if (state.reason.isNotEmpty()) ReasonBox(state.reason)
    }
    info?.let { PredictionInfoDialog(it, state.prediction?.naive, onDismiss = { info = null }) }
}

/**
 * IOB against max IOB as one bar, as in the SMB dialog: a check mark when IOB is not above max IOB, else a cross.
 * Not [used] (the run decided before it): title and bar grey, the mark keeps its colour.
 */
@Composable
private fun IobBarCheck(bar: TbrIobBar, used: Boolean) {
    val iob = iobColor()
    var info by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(stringResource(UiStrings.chip_details_max_iob), if (used) iob else notUsedColor(), passed = !bar.above)
        AfterDecision(faded = !used) {
            StackedBarRows(
                bar.maxFraction, limitColor(bar.above), zeroFraction = bar.zero, limitLabel = bar.max,
                onLimitClick = { info = true }, onLimitClickLabel = stringResource(UiStrings.chip_details_what_is, stringResource(UiStrings.chip_details_max_iob))
            ) {
                BarRow(
                    label = stringResource(CoreUiStrings.iob),
                    value = bar.iob,
                    segments = listOf(
                        if (bar.iobFraction >= bar.zero) TrackSegment(bar.zero, bar.iobFraction, iob)
                        else TrackSegment(bar.iobFraction, bar.zero, iob, style = SegmentStyle.NEGATIVE)
                    ),
                    emphasis = iob
                )
            }
        }
    }
    if (info) MaxIobDialog(bar.maxInfo, onDismiss = { info = false })
}

/** What max IOB is: [text] names the setting and its value. Opened from the max IOB line of the SMB and temp basal dialogs. */
@Composable
internal fun MaxIobDialog(text: String, onDismiss: () -> Unit) {
    InfoDialog(stringResource(UiStrings.chip_details_max_iob), onDismiss = onDismiss) { EquationNote(text) }
}

/** The place of the IOB check in the code (after in range): reached when it is below the split of the decision line. */
private val IOB_PART = TbrDecisionAt.IOB.ordinal

/** IOB and max IOB on one scale (0..1, below 0 striped left of [zero]); [above]: IOB is above max IOB. Texts in U. */
@Immutable
data class TbrIobBar(val iob: String, val max: String, val zero: Float, val iobFraction: Float, val maxFraction: Float, val above: Boolean, val maxInfo: String = "")

/** SMB on: the SMB average line against the target, with why no basal is held back when the average is below it. */
@Composable
private fun SmbHoldBackLine(low: TbrSmbLowTemp) {
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        SoftDivider()
        SectionHeader(stringResource(UiStrings.chip_details_with_smb), MaterialTheme.colorScheme.onSurface)
        SmbAverageLine(low)
        if (low.note.isNotEmpty()) EquationNote(low.note)
    }
}

/**
 * The profile basal (grey: only a reference), the basal in the algorithm and the temp of this run on one rate scale
 * with the max basal line. The part above max basal that is not given is a hollow part of the temp bar.
 */
@Composable
private fun RateSummary(state: TbrDetailsUiState) {
    if (state.profileBasal == null && state.algorithmBasal == null && state.tempBar == null) return
    var showMaxBasal by remember { mutableStateOf(false) }
    var showBasalSum by remember { mutableStateOf(false) }
    val grey = notUsedColor()
    val tempBasal = AapsTheme.elementColors.tempBasal
    val basal = basalColor()
    val maxLabel = if (state.maxBasal.isEmpty()) "" else stringResource(UiStrings.chip_details_max, state.maxBasal)
    StackedBarRows(
        state.maxBasalFraction,
        limitColor(),
        zeroFraction = 0f,
        limitLabel = maxLabel,
        onLimitClick = if (state.maxBasalSource != null) ({ showMaxBasal = true }) else null,
        onLimitClickLabel = stringResource(UiStrings.chip_details_max_basal_how)
    ) {
        state.profileBasal?.let { BarRow(stringResource(CoreUiStrings.profile), it, grey) }
        // A tap on "Algorithm" shows how the basal in the algorithm is made
        state.algorithmBasal?.let {
            BarRow(
                label = stringResource(UiStrings.chip_details_algorithm),
                bar = it,
                color = tempBasal,
                style = SegmentStyle.LIGHT,
                onLabelClick = if (state.basalSum != null) ({ showBasalSum = true }) else null,
                onLabelClickLabel = stringResource(UiStrings.chip_details_basal_how)
            )
        }
        BarRow(
            label = stringResource(CoreUiStrings.temp_basal),
            value = state.tempBar?.text ?: stringResource(UiStrings.chip_details_none_value),
            segments = buildList {
                val bar = state.tempBar ?: return@buildList
                add(TrackSegment(0f, bar.fraction, tempBasal))
                state.notGiven?.let { ng -> add(TrackSegment(state.maxBasalFraction ?: 1f, ng.requestedFraction, basal, outline = true)) }
            },
            emphasis = basalTextColor(),
            valueBold = true
        )
    }
    state.notGiven?.let {
        Text(
            text = stringResource(UiStrings.chip_details_not_given, it.amount),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    state.maxBasalSource?.let { if (showMaxBasal) MaxBasalDialog(it, onDismiss = { showMaxBasal = false }) }
    state.basalSum?.let { if (showBasalSum) BasalSumDialog(it, onDismiss = { showBasalSum = false }) }
}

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

/**
 * The insulin needed with its notes. A tap on the BG value shows how it is made: the lowest BG (Pred ↓ and eventual
 * BG), or on the low path eventual BG. The same in the SMB and the temp basal dialog.
 */
@Composable
internal fun NeededCard(needed: TbrNeeded) {
    var showSource by remember { mutableStateOf(false) }
    val canShow = needed.predLow != null || needed.eventualSum != null
    EquationBox {
        NeededRow(needed, onLowestClick = if (canShow) ({ showSource = true }) else null)
        if (needed.deltaFactor != null) EquationNote(stringResource(UiStrings.chip_details_delta_factor_note))
    }
    if (showSource) {
        val close = { showSource = false }
        needed.predLow?.let { PredLowDialog(it, onDismiss = close) } ?: needed.eventualSum?.let { EventualDialog(it, onDismiss = close) }
    }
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
    val cobLow = stringResource(UiStrings.chip_details_marker_lowest_after_name, stringResource(CoreUiStrings.cob))
    val ztUamLow = stringResource(UiStrings.chip_details_zt_uam_low)
    var devInfo by remember { mutableStateOf(false) }
    var ztUamInfo by remember { mutableStateOf(false) }
    val showZtUam = if (p.ztUamCalc != null) ({ ztUamInfo = true }) else null
    val ztUamHow = stringResource(UiStrings.chip_details_zt_uam_how)
    val ink = MaterialTheme.colorScheme.onSurface
    InfoDialog(stringResource(UiStrings.chip_details_lowest_how), onDismiss) {
        // The value the sum uses first: the lower of Pred ↓ and eventual BG; how each is made below
        SectionHeader(stringResource(UiStrings.chip_details_lowest_used), ink)
        PredLowStepView(p.lowestStep)
        HorizontalDivider()
        SectionHeader(stringResource(UiStrings.chip_details_pred_low_section), ink)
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
        // 2. Where the average comes from, without text
        p.average?.let { PredAverageSum(it) }
        // 3. The steps that make Pred ↓: the branch, the average lid and the COB lid, no dividers
        PredLowStepView(p.branchStep, onZtUamClick = showZtUam)
        PredLowStepView(p.avgStep)
        p.cobStep?.let { PredLowStepView(it) }
        // 5. Where eventual BG comes from
        p.eventualSum?.let {
            HorizontalDivider()
            EventualSum(it, onDevClick = { devInfo = true })
        }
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
    // UAM after its start time, ZT over the whole line
    val uam = stringResource(UiStrings.chip_details_marker_lowest_after_name, guardCurveName(PredictionCurve.UAM))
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
        val resultLabel = step.resultTerm?.let { stringResource(UiStrings.chip_details_step_result, step.result, predLowName(it)) } ?: step.result
        val z = step.zero
        StackedBarRows(step.resultFraction, ink, limitLabel = resultLabel, limitUsed = step.final, labelWeight = PRED_LABEL_WEIGHT, zeroFraction = z.takeIf { it > 0f }) {
            step.bars.forEach { bar ->
                // The bar takes the colour of the value it came from; the text keeps its own
                val from = bar.origin ?: bar.term
                val color = predLowColor(bar.term)
                val barColor = predLowColor(from)
                BarRow(
                    label = predLowName(bar.term),
                    value = bar.value,
                    // The bar keeps its colour; a value the step did not take is crossed out
                    segments = listOf(
                        (if (from in LINE_TERMS) barColor.copy(alpha = PRED_BAR_ALPHA) else barColor).let { c ->
                            // Below 0: from the 0 line to the left, striped
                            if (bar.fraction >= z) TrackSegment(z, bar.fraction, c) else TrackSegment(bar.fraction, z, c, style = SegmentStyle.NEGATIVE)
                        }
                    ),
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
    PredLowTerm.IOB      -> stringResource(UiStrings.chip_details_marker_lowest_after_name, stringResource(CoreUiStrings.iob))
    PredLowTerm.COB      -> stringResource(UiStrings.chip_details_marker_lowest_after_name, stringResource(CoreUiStrings.cob))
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
    // The U/h axis on the right, with the unit under it
    val rateUnit = stringResource(CoreUiStrings.units_insulin_rate)
    val rightGutter = if (bars.rateAxis.isEmpty()) 0.dp
    else with(LocalDensity.current) { ((bars.rateAxis.map { it.second } + rateUnit).maxOf { measurer.measure(it, label).size.width }.toDp()) + AapsSpacing.small }
    var info by remember { mutableStateOf<String?>(null) }
    val askedTitle = stringResource(UiStrings.chip_details_asked)
    val pumpTitle = stringResource(CoreUiStrings.pump)
    @Composable
    fun Title(title: String, value: String, more: String, color: Color, end: String? = null) {
        Row(modifier = Modifier.fillMaxWidth().padding(start = gutter, end = rightGutter)) {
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
        RateBar(
            until = bars.askedFraction, rate = bars.askedRateFraction, top = top, color = askedColor, tick = tick, maxRate = bars.maxRateFraction,
            axis = axis, axisLabels = axisLabels, gutter = gutter, rateAxis = bars.rateAxis, rightGutter = rightGutter
        )
        Title(pumpTitle, bars.pump, bars.pumpInfo, ink)
        RateBar(
            until = bars.pumpFraction, rate = bars.pumpRateFraction, top = top, color = pumpColor, tick = tick, maxRate = bars.maxRateFraction,
            zeroColor = MaterialTheme.colorScheme.error, axis = axis, axisLabels = axisLabels, gutter = gutter, rateAxis = bars.rateAxis, rightGutter = rightGutter
        )
        Row(modifier = Modifier.fillMaxWidth().padding(start = gutter)) {
            Text(HOLD_AXIS_START, style = label, color = quiet)
            Text(stringResource(CoreUiStrings.format_mins, bars.axisMinutes / 2), style = label, color = quiet, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
            Text(stringResource(CoreUiStrings.format_mins, bars.axisMinutes), style = label, color = quiet)
            if (bars.rateAxis.isNotEmpty()) Text(rateUnit, style = label, color = quiet, textAlign = TextAlign.End, modifier = Modifier.width(rightGutter))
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
    zeroColor: Color? = null,
    rateAxis: List<Pair<Float, String>> = emptyList(),
    rightGutter: Dp = 0.dp
) {
    val track = MaterialTheme.colorScheme.surfaceContainerLow
    val ink = MaterialTheme.colorScheme.onSurface
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val limit = limitColor()
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = quiet)
    val layouts = axisLabels.map { measurer.measure(it, labelStyle) }
    val rateLayouts = rateAxis.map { measurer.measure(it.second, labelStyle) }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(RATE_BAR_HEIGHT)
    ) {
        val left = gutter.toPx()
        val right = size.width - rightGutter.toPx()
        val w = right - left
        val h = size.height
        fun y(r: Float) = h * (1 - (r / top).coerceIn(0f, 1f))
        val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.dp.toPx()))
        // The U/h axis on the right, the same rule: a label that would touch one already drawn is left out
        val rateDrawn = mutableListOf<ClosedFloatingPointRange<Float>>()
        rateAxis.indices.sortedByDescending { rateAxis[it].first }.forEach { i ->
            val layout = rateLayouts[i]
            val ly = (y(rateAxis[i].first) - layout.size.height / 2f).coerceIn(0f, h - layout.size.height)
            val span = ly..(ly + layout.size.height)
            if (rateDrawn.none { it.start < span.endInclusive && span.start < it.endInclusive }) {
                rateDrawn.add(span)
                drawText(layout, topLeft = Offset(right + 4.dp.toPx(), ly))
            }
        }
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
        if (split < right) {
            drawRect(color.copy(alpha = HOLD_FILL_ALPHA), Offset(split, basalY), Size(right - split, h - basalY))
            drawLine(color, Offset(split, basalY), Offset(right, basalY), lineWidth)
        }
        if (split > left) {
            // The rate of the temp, filled from the bottom
            if (rate > 0f) drawRect(color.copy(alpha = HOLD_FILL_ALPHA), Offset(left, rateY), Size(split - left, h - rateY))
            drawLine(color, Offset(left, rateY), Offset(split, rateY), lineWidth)
            if (split < right) drawLine(color, Offset(split, rateY), Offset(split, basalY), lineWidth)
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
        drawLine(quiet, Offset(left, basalY), Offset(right, basalY), 1.dp.toPx(), pathEffect = dash)
        maxRate?.let { m -> drawLine(limit, Offset(left, y(m)), Offset(right, y(m)), 1.5.dp.toPx()) }
        tick?.let { drawLine(ink, Offset(left + w * it, 0f), Offset(left + w * it, h), 2.dp.toPx()) }
    }
}

/** The rate charts: their height, the strength of the given part, room above the highest rate and the axes. */
private val RATE_BAR_HEIGHT = 96.dp
private const val HOLD_FILL_ALPHA = 0.35f
private const val RATE_HEADROOM = 1.1f
private const val FULL_PERCENT = 100
private const val HOLD_AXIS_START = "0"

/** `profile basal × ratio = basal in algorithm`, opened from the "Algorithm" bar. */
@Composable
internal fun BasalSumDialog(sum: TbrBasalSum, onDismiss: () -> Unit) {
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

/** Low glucose suspend, the needed sum: the guard (or BG) below the low limit, `( target − guard ) ÷ ISF = U to make up`. */
@Composable
internal fun LowGuardNeeded(low: TbrLowGuard, onIsfClick: (() -> Unit)? = null, onGuardClick: (() -> Unit)? = null) {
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
            EquationTerm(low.guard, stringResource(UiStrings.chip_details_guard_label), onClick = onGuardClick, onClickLabel = stringResource(UiStrings.chip_details_guard_calc))
            EquationOp(Op.CLOSE)
            EquationOp(Op.DIVIDE)
            IsfTerm(low.isf, onClick = onIsfClick, onClickLabel = stringResource(UiStrings.chip_details_isf_how))
            EquationOp(Op.EQUALS)
            EquationTerm(low.worstCase, stringResource(UiStrings.chip_details_to_make_up), AapsTheme.elementColors.insulin, result = true)
        }
    }
}

/**
 * A check of the temp basal part, e.g. `Δ min > Δ expected`. When the check is not true for this run ([TbrCheck.holds]
 * false) the sign is turned round. A tap on max BG says what it is.
 */
@Composable
internal fun CheckRow(check: TbrCheck, boxed: Boolean = true) {
    val delta = AapsTheme.generalColors.bgDelta
    var showRight by remember { mutableStateOf(false) }
    // Not boxed: rows only, inside the one box of the calculation
    MaybeBox(boxed) {
        // How Δ min is made, for the two delta checks
        check.pick?.let { DeltaPickRow(it) }
        EquationRow(compact = true) {
            when (check.kind) {
                TbrCheckKind.NAIVE_40    -> {
                    EquationTerm(check.left, stringResource(UiStrings.chip_details_naive))
                    EquationOp(if (check.holds) Op.LESS else Op.GREATER_EQUAL)
                    EquationTerm(check.right, "")
                }
                TbrCheckKind.RISING      -> {
                    EquationTerm(check.left, stringResource(UiStrings.chip_details_min_delta_label), delta)
                    EquationOp(if (check.holds) Op.GREATER else Op.LESS_EQUAL)
                    EquationTerm(check.right, stringResource(UiStrings.chip_details_expected_delta_label))
                }
                TbrCheckKind.DELTA_BELOW -> {
                    EquationTerm(check.left, stringResource(UiStrings.chip_details_min_delta_label), delta)
                    EquationOp(if (check.holds) Op.LESS else Op.GREATER_EQUAL)
                    EquationTerm(check.right, stringResource(UiStrings.chip_details_expected_delta_label))
                }
                TbrCheckKind.IN_RANGE    -> {
                    EquationOp(Op.MIN_OPEN)
                    EquationTerm(check.left, stringResource(UiStrings.chip_details_eventual), struck = check.leftUsed == false)
                    EquationOp(Op.COMMA)
                    EquationTerm(check.left2, stringResource(UiStrings.chip_details_pred_low), struck = check.leftUsed == true)
                    EquationOp(Op.CLOSE)
                    EquationOp(if (check.holds) Op.LESS else Op.GREATER_EQUAL)
                    EquationTerm(
                        value = check.right,
                        label = stringResource(UiStrings.chip_details_max_bg),
                        color = AapsTheme.elementColors.tempTarget,
                        onClick = if (check.rightInfo.isNotEmpty()) ({ showRight = true }) else null,
                        onClickLabel = stringResource(UiStrings.chip_details_what_is, stringResource(UiStrings.chip_details_max_bg))
                    )
                }
                TbrCheckKind.IOB_MAX     -> {
                    EquationTerm(check.left, stringResource(CoreUiStrings.iob), iobColor())
                    EquationOp(if (check.holds) Op.GREATER else Op.LESS_EQUAL)
                    EquationTerm(check.right, stringResource(UiStrings.chip_details_max_iob), limit = true)
                }
            }
        }
    }
    if (showRight) InfoDialog(stringResource(UiStrings.chip_details_max_bg), onDismiss = { showRight = false }) { EquationNote(check.rightInfo) }
}

/** The running temp was kept: asked → running at the time of the run, then the rule that kept it. */
@Composable
internal fun KeepChain(keep: TbrKeep) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    // The rule first, in a grey block, then what was asked and what kept running
    StepInfoBox(keep.rule)
    EquationBox {
        EquationRow(compact = true) {
            if (keep.asked.isNotEmpty()) {
                EquationTerm(keep.asked, stringResource(UiStrings.chip_details_asked), tempBasal)
                EquationOp(Op.ARROW)
            }
            EquationTerm(keep.running, stringResource(UiStrings.chip_details_running_at, keep.runAt), tempBasal, result = true)
        }
    }
}

/** [EquationBox] when [boxed], else the same column without its line. */
@Composable
private fun MaybeBox(boxed: Boolean, content: @Composable ColumnScope.() -> Unit) {
    if (boxed) EquationBox(content)
    else Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.large),
        horizontalAlignment = Alignment.CenterHorizontally,
        content = content
    )
}

/** How max basal is made: one row per candidate, the smallest one is used. */
@Composable
internal fun MaxBasalDialog(source: MaxBasalSource, onDismiss: () -> Unit) {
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
    var showIsf by remember { mutableStateOf(false) }
    EquationRow(compact = needed.lowPath) {
        EquationOp(if (needed.lowPath) Op.TIMES_2_OPEN else Op.OPEN)
        EquationTerm(
            value = needed.lowest,
            label = stringResource(if (needed.lowestIsEventual) UiStrings.chip_details_eventual else UiStrings.chip_details_pred_low),
            onClick = onLowestClick,
            onClickLabel = stringResource(if (needed.lowPath) UiStrings.chip_details_eventual_how else UiStrings.chip_details_lowest_how)
        )
        EquationOp(Op.MINUS)
        EquationTerm(needed.target, stringResource(CoreUiStrings.target_label), AapsTheme.elementColors.tempTarget)
        EquationOp(Op.CLOSE)
        EquationOp(Op.DIVIDE)
        IsfTerm(
            value = needed.isf,
            onClick = needed.isfSource?.let { { showIsf = true } },
            onClickLabel = stringResource(UiStrings.chip_details_isf_how)
        )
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
    }
    // Max IOB cut the insulin needed: its own row, `min( needed , max IOB − IOB ) = needed`
    needed.maxIobCap?.let { cap ->
        EquationRow(compact = true) {
            EquationOp(Op.MIN_OPEN)
            EquationTerm(needed.insulinReq, stringResource(UiStrings.chip_details_needed), AapsTheme.elementColors.insulin, struck = true)
            EquationOp(Op.COMMA)
            if (needed.maxIob.isNotEmpty() && needed.iob.isNotEmpty()) {
                EquationTerm(needed.maxIob, stringResource(UiStrings.chip_details_max_iob), limit = true)
                EquationOp(Op.MINUS)
                EquationTerm(needed.iob, stringResource(CoreUiStrings.iob), iobColor())
            } else EquationTerm(cap, stringResource(UiStrings.chip_details_max_iob), limit = true)
            EquationOp(Op.CLOSE)
            EquationOp(Op.EQUALS)
            EquationTerm(cap, stringResource(UiStrings.chip_details_needed), AapsTheme.elementColors.insulin, result = true)
        }
    }
    needed.deltaFactorSum?.let { if (showFactor) DeltaFactorDialog(it, needed.deltaFactorBars, onDismiss = { showFactor = false }) }
    needed.isfSource?.let { if (showIsf) IsfSourceDialog(it, onDismiss = { showIsf = false }) }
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

/** How the delta factor is made: Δ min, Δ expected and the two against each other as bars ([bars]), then Δ min ÷ Δ expected. Without [bars] only the sums. */
@Composable
private fun DeltaFactorDialog(sum: DeltaFactorSum, bars: DeltaPopup?, onDismiss: () -> Unit) {
    val delta = AapsTheme.generalColors.bgDelta
    val expectedLabel = stringResource(UiStrings.chip_details_expected_delta_label)
    InfoDialog(stringResource(UiStrings.chip_details_delta_factor_how), onDismiss) {
        bars?.let { DeltaPopupView(it, delta) }
        EquationBox {
            if (bars == null) {
                ExpectedDeltaRows(sum)
                sum.deltas?.let { DeltaPickRow(it) }
            }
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

/** The arrow of a marker kind in the key: "→" for the end, "↓" for the lowest value, "⏱↓" for the lowest after the start time. */
private fun MarkerKind.arrow(): TextRef = when (this) {
    MarkerKind.EVENTUAL           -> UiStrings.chip_details_key_end
    MarkerKind.LOWEST             -> UiStrings.chip_details_key_low
    MarkerKind.LOWEST_AFTER_START -> UiStrings.chip_details_key_low_after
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
            val text = when (m.kind) {
                MarkerKind.EVENTUAL           -> UiStrings.chip_details_marker_end_value
                MarkerKind.LOWEST             -> UiStrings.chip_details_marker_lowest
                MarkerKind.LOWEST_AFTER_START -> UiStrings.chip_details_marker_lowest_after
            }
            Text(
                text = withClock(stringResource(text, name, m.value)),
                inlineContent = clockContent(colors.getValue(curve)),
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
        IsfTerm(naive.isf)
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
