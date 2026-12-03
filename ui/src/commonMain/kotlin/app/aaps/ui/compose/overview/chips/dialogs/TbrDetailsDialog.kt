package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
    /** The temp basal rate after the constraints, in U/h, e.g. "1.17". Null when none was asked for. */
    val tempBasal: BarValue? = null,
    /** Whether [tempBasal] was really set on the pump, or only suggested (open loop, loop paused, old result). */
    val tempSet: Boolean = false,
    /** The loop cancelled the temp basal: the profile basal runs. No temp bar then. */
    val cancelled: Boolean = false,
    /** SMB low temp path without an SMB in this run (interval not passed, or the SMB was 0). */
    val lowTempWithoutSmb: Boolean = false,
    /** SMB path only: the rate it would have been without the SMB, in U/h. Null on every other path. */
    val noSmbRate: BarValue? = null,
    /** Where max basal is on the same scale, 0..1. */
    val maxBasalFraction: Float? = null,
    /** Max basal with unit, e.g. "2.0 U/h". */
    val maxBasal: String = "",
    /** Where the basal in the algorithm comes from: profile basal × ratio. Null when not known. */
    val basalSum: TbrBasalSum? = null,
    /** The BG predictions of this loop run. Null when there are none. */
    val prediction: PredictionChart? = null,
    /** Step 1: the insulin needed. Set on the high temp path and the SMB path, null on the others. */
    val needed: TbrNeeded? = null,
    /** Step 2: the rate from the insulin needed. Set on the high temp path and the SMB path. */
    val rate: TbrRate? = null,
    /** Step 3, SMB path only: why the loop holds basal back, and the low temp it set. */
    val smbLowTemp: TbrSmbLowTemp? = null,
    /** The low BG guard: shown as one line under the steps. Null when it is not shown. */
    val guard: TbrGuard? = null,
    /** The zero temp of low glucose suspend. Null on every other path. */
    val lowGuard: TbrLowGuard? = null,
    /** The low temp when eventual BG is below min BG. Null on every other path. */
    val lowTemp: TbrLowTemp? = null,
    /** The basal of the last hours and the new temp. Null when there is no basal history. */
    val basal: BasalChart? = null,
    /** The reason the algorithm gave, shown when no sum explains the result. Empty otherwise. */
    val reason: String = "",
    /** The rate asked for was above max basal: the part that is not given. Null otherwise. */
    val notGiven: TbrNotGiven? = null,
    /** The SMB really given in this run, with unit, e.g. "0.30 U". Empty when none was given. */
    val smbGiven: String = "",
    /** Where max basal comes from, shown when the max basal value is tapped. Master only, null otherwise. */
    val maxBasalSource: MaxBasalSource? = null,
    /** One short line for each part that is not shown, and why, e.g. "No SMB in this run." */
    val barNotes: List<String> = emptyList()
)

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

/** "Guard x > low y → no stop for low BG". Plain numbers in the BG unit. */
@Immutable
data class TbrGuard(
    /** The lowest BG of the guard (minGuardBG), e.g. "6.4". */
    val guardBg: String,
    /** The low limit it is compared with, e.g. "3.5". */
    val low: String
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
    /** Current basal in U/h, e.g. "0.60". Empty on a client. */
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

/** `( lowest BG − target ) ÷ ISF = needed`. Plain numbers in the BG unit and U. */
@Immutable
data class TbrNeeded(
    /** min(minPredBG, eventualBG) in the BG unit, e.g. "9.6". */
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
    val maxIobCap: String? = null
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
    /** The low temp rate in U/h, e.g. "0.00". */
    val rate: String,
    /** Its duration, e.g. "30 min". */
    val duration: String,
    /** avg( naive , IOB ↓ ), e.g. "2.4". */
    val average: String = "",
    val naiveFraction: Float = 0f,
    val minIobFraction: Float = 0f,
    val averageFraction: Float = 0f,
    val targetFraction: Float = 0f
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
    /** Marked points of the curves: COB lowest and eventual, the end of IOB, ZT and UAM. */
    val markers: List<PredictionMarker>,
    /** Time labels, e.g. "now", "+1h" … "+4h". The last one is also read by the screen reader. */
    val xTicks: List<ScaleTick>,
    /** BG labels, e.g. "4", "10", "16". */
    val yTicks: List<ScaleTick>,
    /** Target, plain number in the BG unit, e.g. "4.8". */
    val target: String,
    /** Lowest predicted BG (minPredBG), e.g. "9.6". */
    val lowest: String,
    /** Eventual BG, e.g. "16.0". */
    val eventual: String,
    /** The naive eventual BG: a marker and a popup with how it is made. Null when it is not shown. */
    val naive: NaiveEventual? = null,
    /** Height of the low BG limit the guard is compared with, 0..1, and its value. Null when not known. */
    val lowY: Float? = null,
    val low: String = ""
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
    val value: String
)

/** Which prediction a curve or marker belongs to; picks its colour. */
enum class PredictionCurve { IOB, ZT, COB, UAM }

/** One marked point of a prediction curve: its lowest value (ring, "↓") or its last value (dot, "→"). */
@Immutable
data class PredictionMarker(
    val point: ChartPoint,
    /** The BG, plain number in the BG unit, e.g. "9.6". */
    val value: String,
    val lowest: Boolean,
    val curve: PredictionCurve
)

/** Temp basal dialog: the basal bars, the predictions, the steps of the path the loop took and the basal chart. */
@Composable
fun TbrDetailsDialog(state: TbrDetailsUiState, onDismiss: () -> Unit) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val limit = MaterialTheme.colorScheme.error
    val smbPath = state.smbLowTemp != null
    var info by remember { mutableStateOf<PredictionInfo?>(null) }
    var showMaxBasal by remember { mutableStateOf(false) }
    var showBasalSum by remember { mutableStateOf(false) }
    var showWithSmb by remember { mutableStateOf(false) }
    var showSameAsSmb by remember { mutableStateOf(false) }
    ChipDetailsDialog(title = stringResource(CoreUiStrings.temp_basal), lines = state.lines, onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            state.profileBasal?.let { BarRow(stringResource(CoreUiStrings.profile), it, tempBasal.copy(alpha = PROFILE_ALPHA), state.maxBasalFraction, limit) }
            // A tap on "Algorithm" shows how the basal in the algorithm is made
            state.algorithmBasal?.let {
                BarRow(
                    label = stringResource(UiStrings.chip_details_algorithm),
                    bar = it,
                    color = tempBasal.copy(alpha = ALGORITHM_ALPHA),
                    markerFraction = state.maxBasalFraction,
                    markerColor = limit,
                    onLabelClick = if (state.basalSum != null) ({ showBasalSum = true }) else null,
                    onLabelClickLabel = stringResource(UiStrings.chip_details_basal_how)
                )
            }
            val noSmb = state.noSmbRate
            val notGiven = state.notGiven
            /** A rate bar; the part above max basal that is not given is an empty dashed box in the bar colour. */
            @Composable
            fun RateBar(label: String, bar: BarValue, color: Color) =
                if (notGiven == null) BarRow(label, bar, color, state.maxBasalFraction, limit)
                else BarRow(
                    label = label,
                    value = bar.text,
                    segments = listOf(
                        TrackSegment(0f, bar.fraction, color),
                        TrackSegment(state.maxBasalFraction ?: 1f, notGiven.requestedFraction, color, outline = true)
                    ),
                    markerFraction = state.maxBasalFraction,
                    markerColor = limit
                )
            val tempLabel = stringResource(
                when {
                    !state.tempSet          -> UiStrings.chip_details_suggested
                    state.lowTempWithoutSmb -> UiStrings.chip_details_low_temp_after_smb
                    noSmb != null           -> UiStrings.chip_details_with_smb
                    else                    -> UiStrings.chip_details_temp
                }
            )
            if (noSmb != null) {
                RateBar(stringResource(UiStrings.chip_details_no_smb), noSmb, MaterialTheme.colorScheme.outline)
                // A tap on "With SMB" explains why the temp is low while an SMB goes out
                state.tempBasal?.let {
                    BarRow(
                        label = tempLabel,
                        bar = it,
                        color = tempBasal,
                        markerFraction = state.maxBasalFraction,
                        markerColor = limit,
                        onLabelClick = { showWithSmb = true },
                        onLabelClickLabel = stringResource(UiStrings.chip_details_with_smb_how)
                    )
                }
            } else {
                state.tempBasal?.let { RateBar(tempLabel, it, tempBasal) }
            }
            if (state.cancelled) EquationNote(stringResource(UiStrings.chip_details_temp_cancelled))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                MaxBasalText(state) { showMaxBasal = true }
                notGiven?.let {
                    Text(
                        text = stringResource(UiStrings.chip_details_not_given, it.amount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End
                    )
                }
            }
            if (notGiven != null && noSmb == null) EquationNote(stringResource(UiStrings.chip_details_no_smb_line))
            state.barNotes.forEach { EquationNote(it) }
        }
        state.prediction?.let { chart -> PredictionSection(chart, onInfo = { info = it }) }
        state.lowGuard?.let { LowGuardSteps(it) }
        state.lowTemp?.let { LowTempSteps(it) }
        val needed = state.needed
        val rate = state.rate
        if (needed != null) {
            EquationBox {
                // On the SMB path a tap on "Needed" tells it is the same insulin as the SMB
                NeededRow(needed, onNeededClick = if (smbPath && state.smbGiven.isNotEmpty()) ({ showSameAsSmb = true }) else null)
                rate?.let { RateSumBar(it, state, smbPath, onBasalClick = if (state.basalSum != null) ({ showBasalSum = true }) else null) }
                state.smbLowTemp?.let { SmbLowTempBar(it, smbGiven = state.smbGiven.isNotEmpty()) }
                state.guard?.let { GuardRow(it.guardBg, it.low, allowed = true, result = stringResource(UiStrings.chip_details_no_low_stop)) }
            }
        }
        if (state.reason.isNotEmpty()) ReasonBox(state.reason)
        state.basal?.let { BasalSection(it) }
    }
    info?.let { PredictionInfoDialog(it, state.prediction?.naive, onDismiss = { info = null }) }
    state.maxBasalSource?.let { if (showMaxBasal) MaxBasalDialog(it, onDismiss = { showMaxBasal = false }) }
    state.basalSum?.let { if (showBasalSum) BasalSumDialog(it, onDismiss = { showBasalSum = false }) }
    if (showWithSmb) {
        InfoDialog(stringResource(UiStrings.chip_details_with_smb), onDismiss = { showWithSmb = false }) {
            if (state.notGiven != null || state.rate?.cappedAt != null) EquationNote(stringResource(UiStrings.chip_details_no_smb_line))
            if (state.smbGiven.isNotEmpty()) EquationNote(stringResource(UiStrings.chip_details_with_smb_line, state.smbGiven))
            EquationNote(stringResource(UiStrings.chip_details_smb_holds_basal))
        }
    }
    state.needed?.let { needed ->
        if (showSameAsSmb) InfoDialog(stringResource(UiStrings.chip_details_needed), onDismiss = { showSameAsSmb = false }) {
            EquationNote(stringResource(UiStrings.chip_details_same_as_smb, needed.insulinReqText))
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
        color = MaterialTheme.colorScheme.error,
        textDecoration = if (source != null) TextDecoration.Underline else null,
        modifier = if (source != null) Modifier.clickable(role = Role.Button, onClickLabel = stringResource(UiStrings.chip_details_max_basal_how), onClick = onClick) else Modifier
    )
}

/**
 * Step 2 as one bar: the basal, then 2 × needed on top, the max basal line and the part above it that is
 * not given as an empty dashed box. A tap on "Rate" shows the sum, a tap on "Basal" where the basal comes from.
 */
@Composable
private fun RateSumBar(rate: TbrRate, state: TbrDetailsUiState, smbPath: Boolean, onBasalClick: (() -> Unit)?) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val limit = MaterialTheme.colorScheme.error
    val max = state.maxBasalFraction
    val given = if (max != null && rate.cappedAt != null) minOf(rate.rateFraction, max) else rate.rateFraction
    var showSum by remember { mutableStateOf(false) }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        BarRow(
            label = stringResource(if (smbPath) UiStrings.chip_details_no_smb else UiStrings.chip_details_rate),
            value = rate.cappedAt ?: rate.rate,
            segments = buildList {
                add(TrackSegment(0f, rate.basalFraction, tempBasal.copy(alpha = ALGORITHM_ALPHA)))
                add(TrackSegment(rate.basalFraction, given, tempBasal))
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
                    label = if (smbPath) stringResource(UiStrings.chip_details_no_smb) else stringResource(CoreUiStrings.units_insulin_rate),
                    color = if (smbPath) null else tempBasal,
                    result = rate.cappedAt == null
                )
                rate.cappedAt?.let {
                    EquationOp(Op.ARROW)
                    EquationTerm(it, stringResource(UiStrings.chip_details_max_label), result = true, limit = true)
                }
            }
            if (smbPath) EquationNote(stringResource(UiStrings.chip_details_no_smb_rate_note))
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
            // The gap below target, in the temp basal colour: basal held back
            segments = listOf(TrackSegment(low.averageFraction, low.targetFraction, tempBasal, outline = true)),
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
            EquationOp(Op.LESS)
            EquationTerm(low.target, stringResource(CoreUiStrings.target_label), target)
            EquationOp(Op.ARROW)
            EquationTerm(low.rate, low.duration, tempBasal, result = true)
        }
        if (smbGiven) EquationNote(stringResource(UiStrings.chip_details_smb_holds_basal))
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
        GuardRow(
            guardBg = low.value,
            low = low.low,
            allowed = false,
            result = stringResource(UiStrings.chip_details_zero_temp),
            label = if (low.isBg) stringResource(CoreUiStrings.bg_label) else stringResource(UiStrings.chip_details_guard_label)
        )
        EquationRow(badge = "1") {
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
        EquationRow(badge = "2") {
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

/** Eventual BG below min BG: the negative insulin needed and the lower rate it gives. */
@Composable
private fun LowTempSteps(low: TbrLowTemp) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val insulin = AapsTheme.elementColors.insulin
    EquationBox {
        EquationRow(badge = "1", compact = true) {
            EquationOp(Op.TIMES_2_OPEN)
            EquationTerm(low.eventual, stringResource(UiStrings.chip_details_eventual), AapsTheme.generalColors.cobPrediction)
            EquationOp(Op.MINUS)
            EquationTerm(low.target, stringResource(CoreUiStrings.target_label), AapsTheme.elementColors.tempTarget)
            EquationOp(Op.CLOSE)
            EquationOp(Op.DIVIDE)
            EquationTerm(low.isf, stringResource(CoreUiStrings.isf_short), isfTextColor())
            low.deltaFactor?.let {
                EquationOp(Op.TIMES)
                EquationTerm(it, stringResource(UiStrings.chip_details_delta_factor))
            }
            EquationOp(if (low.approx) Op.APPROX else Op.EQUALS)
            EquationTerm(low.insulinReq, stringResource(UiStrings.chip_details_needed), insulin, result = true)
        }
        EquationRow(badge = "2", compact = true) {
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
        if (low.deltaFactor != null) EquationNote(stringResource(UiStrings.chip_details_delta_factor_note))
        if (low.zeroTemp) EquationNote(stringResource(UiStrings.chip_details_zero_temp_below_0))
    }
}

/** How max basal is made: one row per candidate, the smallest one is used. */
@Composable
private fun MaxBasalDialog(source: MaxBasalSource, onDismiss: () -> Unit) {
    val limit = MaterialTheme.colorScheme.error
    val tempBasal = AapsTheme.elementColors.tempBasal
    val used = stringResource(UiStrings.chip_details_used)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(UiStrings.chip_details_max_basal), modifier = Modifier.semantics { heading() }) },
        text = {
            EquationBox {
                EquationRow(badge = "1") {
                    EquationTerm(source.allowed, stringResource(UiStrings.chip_details_max_basal_allowed), result = source.used == 0, limit = source.used == 0)
                    if (source.used == 0) EquationOp(used)
                }
                EquationRow(badge = "2") {
                    EquationTerm(source.dailyFactor, stringResource(UiStrings.chip_details_factor))
                    EquationOp(Op.TIMES)
                    EquationTerm(source.maxDaily, stringResource(UiStrings.chip_details_max_daily_basal), tempBasal)
                    EquationOp(Op.EQUALS)
                    EquationTerm(source.fromDaily, stringResource(CoreUiStrings.units_insulin_rate), result = source.used == 1, limit = source.used == 1)
                    if (source.used == 1) EquationOp(used)
                }
                EquationRow(badge = "3") {
                    EquationTerm(source.currentFactor, stringResource(UiStrings.chip_details_factor))
                    EquationOp(Op.TIMES)
                    EquationTerm(source.current, stringResource(UiStrings.chip_details_current_basal), tempBasal)
                    EquationOp(Op.EQUALS)
                    EquationTerm(source.fromCurrent, stringResource(CoreUiStrings.units_insulin_rate), result = source.used == 2, limit = source.used == 2)
                    if (source.used == 2) EquationOp(used)
                }
                EquationRow {
                    EquationOp(Op.MIN_OPEN)
                    EquationOp("1 , 2 , 3")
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
 * `guard ≥ low → result` (or `<` when not [allowed]): the low BG guard of the temp basal and the SMB.
 * Drawn in a box with a check (passed) or a cross (failed); the same look for both, only the tint and
 * the sign change. With [checked] false the algorithm did not use the guard: a neutral box, no sign.
 */
@Composable
internal fun GuardRow(
    guardBg: String,
    low: String,
    allowed: Boolean,
    result: String,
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
                EquationOp(if (allowed) Op.GREATER_EQUAL else Op.LESS)
                EquationTerm(low, stringResource(UiStrings.chip_details_low_label), MaterialTheme.colorScheme.error, onClick = onLowClick, onClickLabel = stringResource(UiStrings.chip_details_low_how))
                EquationOp(Op.ARROW)
                EquationTerm(result, "", tint.takeIf { checked }, result = true)
            }
        }
    }
}

/** `( lowest BG − target ) ÷ ISF = needed`: step 1 of the temp basal and of the SMB. */
@Composable
internal fun NeededRow(needed: TbrNeeded, badge: String = "", onNeededClick: (() -> Unit)? = null) {
    EquationRow(badge = badge) {
        EquationOp(Op.OPEN)
        EquationTerm(needed.lowest, stringResource(UiStrings.chip_details_lowest), AapsTheme.generalColors.cobPrediction)
        EquationOp(Op.MINUS)
        EquationTerm(needed.target, stringResource(CoreUiStrings.target_label), AapsTheme.elementColors.tempTarget)
        EquationOp(Op.CLOSE)
        EquationOp(Op.DIVIDE)
        EquationTerm(needed.isf, stringResource(CoreUiStrings.isf_short), isfTextColor())
        EquationOp(if (needed.approx) Op.APPROX else Op.EQUALS)
        EquationTerm(
            value = needed.insulinReq,
            label = stringResource(UiStrings.chip_details_needed),
            color = AapsTheme.elementColors.insulin,
            result = needed.maxIobCap == null,
            onClick = onNeededClick,
            onClickLabel = stringResource(UiStrings.chip_details_needed_how)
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

/**
 * The predicted BG chart with target, in-range shade and the marked points. No text in the chart: the lines
 * (target, low) and the marked points with their values are named above it. Below it the four prediction
 * lines and naive; a tap on one opens its explanation ([onInfo]).
 */
@Composable
internal fun PredictionSection(chart: PredictionChart, onInfo: (PredictionInfo) -> Unit) {
    val colors = PredictionCurve.entries.associateWith { predictionColor(it) }
    val curves = mapOf(PredictionCurve.IOB to chart.iob, PredictionCurve.ZT to chart.zt, PredictionCurve.COB to chart.cob, PredictionCurve.UAM to chart.uam)
    val target = AapsTheme.elementColors.tempTarget
    val range = AapsTheme.generalColors.graphBgInRange
    val start = MaterialTheme.colorScheme.onSurface
    val naive = chart.naive
    val lowColor = MaterialTheme.colorScheme.error
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
        SectionHeader(stringResource(UiStrings.chip_details_predicted_bg), MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)) {
            LegendItem(stringResource(UiStrings.chip_details_target_line, chart.target), target, SwatchStyle.DASHED_LINE)
            if (chart.lowY != null) LegendItem(stringResource(UiStrings.chip_details_low_value, chart.low), lowColor, SwatchStyle.DASHED_LINE)
        }
        // The marked points: "COB ↓ 9.6" (lowest), "IOB → 5.2" (last value), "Naive 1.6"
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            chart.markers.forEach { marker ->
                LegendItem(
                    text = stringResource(
                        if (marker.lowest) UiStrings.chip_details_marker_lowest else UiStrings.chip_details_marker_end,
                        stringResource(curveName(marker.curve)),
                        marker.value
                    ),
                    color = colors.getValue(marker.curve),
                    style = if (marker.lowest) SwatchStyle.RING else SwatchStyle.DOT
                )
            }
            if (naive != null) LegendItem(stringResource(UiStrings.chip_details_marker_naive, naive.value), infoColor(PredictionInfo.NAIVE), SwatchStyle.DIAMOND)
        }
        // The prediction dots of the overview BG graph, its faint in-range shade and the target as a dashed line
        val lines = remember(colors) { colors.mapValues { (_, color) -> createPredictionLine(color) } }
        DetailsChart(
            series = curves.map { (curve, points) -> ChartSeries(points, lines.getValue(curve)) },
            xTicks = chart.xTicks,
            yTicks = chart.yTicks,
            description = stringResource(UiStrings.a11y_prediction, chart.xTicks.lastOrNull()?.label.orEmpty(), chart.lowest, chart.eventual, chart.target),
            shades = listOf(ChartShade(chart.rangeLowY, chart.rangeHighY, range.copy(alpha = IN_RANGE_SHADE_ALPHA))),
            hLines = listOfNotNull(
                ChartHLine(chart.targetY, target),
                chart.lowY?.let { ChartHLine(it, lowColor) }
            ),
            marks = buildList {
                curves.values.firstOrNull { it.isNotEmpty() }?.first()?.let { add(ChartMark(it, start, size = 4.dp)) }
                chart.markers.forEach { marker ->
                    add(ChartMark(marker.point, colors.getValue(marker.curve), if (marker.lowest) MarkStyle.RING else MarkStyle.DOT, size = if (marker.lowest) 5.dp else 4.dp))
                }
                naive?.let { add(ChartMark(it.point, start, MarkStyle.DIAMOND)) }
            }
        )
        // The prediction lines, each with its explanation on a tap
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            PredictionCurve.entries.filter { curves.getValue(it).isNotEmpty() }.forEach { curve ->
                val info = curve.info()
                val name = stringResource(infoTexts(info).first)
                LegendItem(
                    text = name,
                    color = colors.getValue(curve),
                    style = SwatchStyle.LINE,
                    onClick = { onInfo(info) },
                    onClickLabel = stringResource(UiStrings.chip_details_what_is, name)
                )
            }
            if (naive != null) {
                val name = stringResource(infoTexts(PredictionInfo.NAIVE).first)
                LegendItem(
                    text = name,
                    color = infoColor(PredictionInfo.NAIVE),
                    style = SwatchStyle.DIAMOND,
                    onClick = { onInfo(PredictionInfo.NAIVE) },
                    onClickLabel = stringResource(UiStrings.chip_details_what_is, name)
                )
            }
        }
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
