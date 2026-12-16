package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings

/** The parts of the temp basal dialog in the order of the code: the decision line goes right after one of them. */
enum class TbrDecisionAt {

    /** Before the predictions: no run with data, a CGM error or an aborted run. */
    TOP,

    /** After the guard: low glucose suspend, or the cancel before the hour. */
    GUARD,

    /** After the delta rows: eventual BG below min BG, or (SMB off) BG falls faster than expected. */
    DELTA,

    /** After the in range row: SMB off and BG stays in range. */
    IN_RANGE,

    /** After IOB against max IOB: IOB above max IOB, or the temp from the insulin needed without SMB. */
    IOB,

    /** After the SMB average line: the SMB hold back, or the temp from the insulin needed with SMB. */
    SMB
}

/** Each way `DetermineBasalSMB` can make the temp basal. Each has its own calculation title and rows. */
enum class TbrSituation {

    /** BG or the guard below the low limit: zero temp of 30-120 min. */
    LOW_GUARD,

    /** Skip neutral temps, 55 min or more past the hour: the temp is cancelled. */
    CANCEL_HOUR,

    /** Eventual BG below min BG, BG rises, naive eventual BG below 40 mg/dL: zero temp of 30 min. */
    NAIVE_40,

    /** Eventual BG below min BG, but BG rises faster than expected: the basal. */
    RISING,

    /** Eventual BG below min BG: basal + 2 × needed (needed below 0) for 30 min. */
    LOW_TEMP,

    /** As [LOW_TEMP], but the rate is 0 or less: a zero temp long enough for naive eventual BG. */
    LOW_ZERO,

    /** SMB off, min delta below the expected delta: the basal. */
    DELTA_BELOW,

    /** SMB off, eventual BG or Pred ↓ below max BG: the basal. */
    IN_RANGE,

    /** IOB above max IOB: the basal. */
    IOB_MAX,

    /** SMB on, 30 min or more of basal held back: zero temp of 30 or 60 min. */
    SMB_ZERO,

    /** SMB on, less than 30 min of basal held back: a lower rate for 30 min. */
    SMB_LOW,

    /** SMB off: basal + 2 × needed for 30 min. */
    HIGH_NO_SMB,

    /** SMB on, no basal held back: basal + 2 × needed for 30 min. */
    HIGH_WITH_SMB,

    /** The sum of [HIGH_NO_SMB] or [HIGH_WITH_SMB] with needed below 0: a rate below the basal. */
    HIGH_NEGATIVE
}

/**
 * How many minutes, exactly as `DetermineBasalSMB` works them out: `60 × U ÷ profile basal ≈ whole` (rounded to
 * whole minutes), then (when [stepped] is set) `round( whole ÷ 30 ) × 30 = stepped`, then the limits [lo]..[hi].
 * [info]: which steps and durations this path allows. Plain numbers in U, U/h and min.
 */
@Immutable
data class TbrMinutesSteps(
    /** The insulin to hold back in U, e.g. "0.85". */
    val insulin: String,
    /** The profile basal in U/h, e.g. "0.60"; "≈ 0.60" on a client (its own profile basal). */
    val basal: String,
    /** 60 × U ÷ basal is not a whole number: rounded to [whole]. */
    val rounded: Boolean = false,
    val whole: Int,
    /** In steps of 30 min, e.g. 90. Null when this path does not round to steps of 30 (SMB hold back under 30 min). */
    val stepped: Int? = null,
    /** The shortest and longest temp of this path, e.g. 30 and 120. Null when there is no limit row. */
    val lo: Int? = null,
    val hi: Int? = null,
    /** The minutes the run used. */
    val final: Int,
    /** True when whole was below 0 and became 0 (the low temp path). */
    val belowZero: Boolean = false,
    /** True when the numbers shown do not give the minutes the run stored (a client, other basal). */
    val approx: Boolean = false,
    /** The end of the time line of the rounding picture: 120 or 60 min. */
    val axis: Int = 120,
    /** The steps and durations this path allows, e.g. "steps of 30 min, up to 120 min". */
    val info: String = ""
)

/**
 * The rate, exactly as `DetermineBasalSMB` makes it: `basal + 2 × needed = raw` (no sum when the rate is the
 * basal), then `max( 0 , min( raw , max basal ) )` in `setTempBasal`, then the pump step. Plain numbers in U/h.
 */
@Immutable
data class TbrRateSteps(
    /** Basal in the algorithm (profile basal × ratio), e.g. "0.89". */
    val basal: String,
    /** The insulin needed in U, e.g. "0.86". Null when the rate is the basal. */
    val needed: String? = null,
    /** basal + 2 × needed, or the basal, e.g. "2.61". */
    val raw: String,
    val rawApprox: Boolean = false,
    /** Max basal, e.g. "2.00". Null when not known: then there is no limit row. */
    val maxBasal: String? = null,
    /** The rate after the limits, e.g. "2.00". */
    val clamped: String,
    /** True when max basal cut the rate; [raised] when a rate below 0 became 0. */
    val cut: Boolean = false,
    val raised: Boolean = false,
    /** The rate the loop sent to the pump, in its steps, e.g. "2.00". Null when not known or nothing was set. */
    val pump: String? = null
)

/** `( target − naive ) ÷ ISF = U`: the insulin a zero temp of the low path makes up. Plain numbers. */
@Immutable
data class TbrNaiveNeed(val target: String, val naive: String, val isf: String, val insulin: String)

/** Under 30 min of SMB hold back: `basal × ( 30 − minutes ) ÷ 30 ≈ rate` to 0.01 U/h; [rounded] when not exact. */
@Immutable
data class TbrLowRate(val basal: String, val minutes: String, val rate: String, val rounded: Boolean = true)

/** How the ISF of this run is made: profile ISF ÷ ratio, or dynamic ISF; [future] the dosing ISF of dynamic ISF. */
@Immutable
data class TbrIsfSource(
    val isf: String,
    /** Profile ISF and the ratio; null on a client or with dynamic ISF. */
    val profile: String? = null,
    val ratio: String? = null,
    val ratioLabel: String = "",
    val approx: Boolean = false,
    val dynamic: Boolean = false,
    /** The future ISF the insulin needed is divided by with dynamic ISF, e.g. "2.9". Null when the same. */
    val future: String? = null
)

/**
 * BG below the low limit, but no zero temp: `− basal × 20 ÷ 60 = limit`, `IOB < limit`, `Δ min > Δ expected`.
 * Plain numbers in U, U/h and the BG unit per 5 min.
 */
@Immutable
data class TbrLowGuardSkip(val basal: String, val limit: String, val iob: String, val minDelta: String, val expected: String)

/**
 * The calculation of the temp basal, tailored to [situation]: the checks that sent the run there, then the needed
 * insulin, the rate and the minutes, each rounding and limit as its own row, then the keep chain.
 */
@Immutable
data class TbrCalc(
    val situation: TbrSituation,
    val checks: List<TbrCheck> = emptyList(),
    val lowGuard: TbrLowGuard? = null,
    val needed: TbrNeeded? = null,
    val rate: TbrRateSteps? = null,
    val naive: TbrNaiveNeed? = null,
    val hold: TbrHoldBack? = null,
    val minutes: TbrMinutesSteps? = null,
    /** True when the temp always runs 30 min on this path (no minutes sum). */
    val fixedMinutes: Boolean = false,
    val notes: List<String> = emptyList(),
    val keep: TbrKeep? = null
)

/** The title and the one line under it of each situation. */
private fun TbrSituation.texts(): Pair<TextRef, TextRef> = when (this) {
    TbrSituation.LOW_GUARD     -> UiStrings.chip_details_calc_low_guard to UiStrings.chip_details_calc_low_guard_why
    TbrSituation.CANCEL_HOUR   -> UiStrings.chip_details_calc_cancel_hour to UiStrings.chip_details_calc_cancel_hour_why
    TbrSituation.NAIVE_40      -> UiStrings.chip_details_calc_naive_40 to UiStrings.chip_details_calc_naive_40_why
    TbrSituation.RISING        -> UiStrings.chip_details_calc_rising to UiStrings.chip_details_calc_rising_why
    TbrSituation.LOW_TEMP      -> UiStrings.chip_details_calc_low_temp to UiStrings.chip_details_calc_low_temp_why
    TbrSituation.LOW_ZERO      -> UiStrings.chip_details_calc_low_zero to UiStrings.chip_details_calc_low_zero_why
    TbrSituation.DELTA_BELOW   -> UiStrings.chip_details_calc_delta to UiStrings.chip_details_calc_delta_why
    TbrSituation.IN_RANGE      -> UiStrings.chip_details_calc_in_range to UiStrings.chip_details_calc_in_range_why
    TbrSituation.IOB_MAX       -> UiStrings.chip_details_calc_iob_max to UiStrings.chip_details_calc_iob_max_why
    TbrSituation.SMB_ZERO      -> UiStrings.chip_details_calc_smb_zero to UiStrings.chip_details_calc_smb_zero_why
    TbrSituation.SMB_LOW       -> UiStrings.chip_details_calc_smb_low to UiStrings.chip_details_calc_smb_low_why
    TbrSituation.HIGH_NO_SMB   -> UiStrings.chip_details_calc_high_no_smb to UiStrings.chip_details_calc_high_no_smb_why
    TbrSituation.HIGH_WITH_SMB -> UiStrings.chip_details_calc_high_with_smb to UiStrings.chip_details_calc_high_with_smb_why
    TbrSituation.HIGH_NEGATIVE -> UiStrings.chip_details_calc_high_negative to UiStrings.chip_details_calc_high_negative_why
}

/**
 * The calculation part of the temp basal dialog: a title block that says which calculation this is and why, then
 * its rows. ISF, the basal and max basal open how they are made.
 */
@Composable
internal fun TbrCalculation(calc: TbrCalc, isf: TbrIsfSource?, basalSum: TbrBasalSum?, maxBasalSource: MaxBasalSource?, mix: SmbGuardMix?) {
    var showIsf by remember { mutableStateOf(false) }
    var showGuard by remember { mutableStateOf(false) }
    var showBasal by remember { mutableStateOf(false) }
    var showMaxBasal by remember { mutableStateOf(false) }
    val onIsfClick = if (isf != null) ({ showIsf = true }) else null
    val onBasalClick = if (basalSum != null) ({ showBasal = true }) else null
    val onMaxClick = if (maxBasalSource != null) ({ showMaxBasal = true }) else null
    val (title, why) = calc.situation.texts()
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        CalcTitle(stringResource(title), stringResource(why))
        calc.checks.forEach { CheckRow(it) }
        calc.lowGuard?.let { LowGuardNeeded(it, onIsfClick, onGuardClick = if (mix != null) ({ showGuard = true }) else null) }
        calc.needed?.let { NeededCard(it) }
        // From the rate and the held back insulin to the result: one box, no lines between the rows
        if (calc.rate != null || calc.naive != null || calc.hold != null || calc.minutes != null) EquationBox {
            calc.rate?.let { RateStepsRows(it, onBasalClick, onMaxClick) }
            calc.naive?.let { NaiveNeedRow(it, onIsfClick) }
            calc.hold?.let { HoldBackRow(it, onIsfClick) }
            calc.minutes?.let {
                MinutesStepsRows(it, stringResource(if (calc.hold != null) UiStrings.chip_details_held_back_label else UiStrings.chip_details_to_make_up), onBasalClick)
            }
            calc.hold?.lowRate?.let { LowRateRows(it) }
        }
        if (calc.fixedMinutes) StepInfoBox(stringResource(UiStrings.chip_details_calc_fixed_30))
        calc.notes.forEach { EquationNote(it) }
        calc.keep?.let { KeepChain(it) }
    }
    if (showIsf) isf?.let { IsfSourceDialog(it, onDismiss = { showIsf = false }) }
    // Eventual BG is not part of this sum: only how the guard is made
    if (showGuard) mix?.let { GuardMixDialog(it, onDismiss = { showGuard = false }, showEventual = false) }
    if (showBasal) basalSum?.let { BasalSumDialog(it, onDismiss = { showBasal = false }) }
    if (showMaxBasal) maxBasalSource?.let { MaxBasalDialog(it, onDismiss = { showMaxBasal = false }) }
}

/** The title block of the calculation: which calculation and why, in the temp basal colour. */
@Composable
private fun CalcTitle(title: String, why: String) {
    val tint = AapsTheme.elementColors.tempBasal
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(tint.copy(alpha = GUARD_BOX_ALPHA))
            .padding(AapsSpacing.medium),
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = tint)
        Text(why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The rate: `basal + needed × 2 = raw` (only when there is a needed sum), `max( 0 , min( raw , max basal ) ) = rate`
 * with the value not taken crossed out, then the pump step `rate ≈ pump`.
 */
@Composable
private fun RateStepsRows(rate: TbrRateSteps, onBasalClick: (() -> Unit)?, onMaxClick: (() -> Unit)?) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val basalLabel = stringResource(UiStrings.chip_details_algorithm)
    val basalHow = stringResource(UiStrings.chip_details_basal_how)
    val rateLabel = stringResource(CoreUiStrings.units_insulin_rate)
    run {
        rate.needed?.let { needed ->
            EquationRow(compact = true) {
                EquationTerm(rate.basal, basalLabel, tempBasal, onClick = onBasalClick, onClickLabel = basalHow)
                EquationOp(Op.PLUS)
                EquationTerm(needed, stringResource(UiStrings.chip_details_needed), AapsTheme.elementColors.insulin)
                EquationOp(Op.TIMES_2)
                EquationOp(if (rate.rawApprox) Op.APPROX else Op.EQUALS)
                EquationTerm(rate.raw, stringResource(UiStrings.chip_details_asked), tempBasal, result = rate.maxBasal == null && rate.pump == null)
            }
        }
        rate.maxBasal?.let { max ->
            // setTempBasal: not below 0, not above max basal
            EquationRow(compact = true) {
                EquationOp(Op.MAX_OPEN)
                EquationTerm(ZERO_RATE, "", struck = !rate.raised)
                EquationOp(Op.COMMA)
                EquationOp(Op.MIN_OPEN)
                if (rate.needed == null) EquationTerm(rate.raw, basalLabel, tempBasal, struck = rate.cut, onClick = onBasalClick, onClickLabel = basalHow)
                else EquationTerm(rate.raw, stringResource(UiStrings.chip_details_asked), tempBasal, struck = rate.cut)
                EquationOp(Op.COMMA)
                EquationTerm(max, stringResource(UiStrings.chip_details_max_basal), limit = true, struck = !rate.cut, onClick = onMaxClick, onClickLabel = stringResource(UiStrings.chip_details_max_basal_how))
                EquationOp(Op.CLOSE)
                EquationOp(Op.CLOSE)
                EquationOp(Op.EQUALS)
                EquationTerm(rate.clamped, rateLabel, tempBasal, result = rate.pump == null)
            }
        }
        rate.pump?.let { pump ->
            // The pump sets the rate in its own steps: a separate rounding step
            EquationRow(compact = true) {
                EquationTerm(rate.clamped, rateLabel, tempBasal)
                EquationOp(Op.APPROX)
                EquationTerm(pump, stringResource(CoreUiStrings.pump), tempBasal, result = true)
            }
            EquationNote(stringResource(UiStrings.chip_details_calc_pump_step))
        }
    }
}

/** A rate of 0 in a max() row. A plain number, the same in every language. */
private const val ZERO_RATE = "0"

/** The minutes of a 30 min step and of the SMB low temp. A plain number, the same in every language. */
private const val STEP_MINUTES = "30"

/** The 60 of `60 × U ÷ basal`. A plain number, the same in every language. */
private const val MINUTES_PER_HOUR = "60"

/** Low temp path, zero temp: `( target − naive ) ÷ ISF = U to make up`. */
@Composable
private fun NaiveNeedRow(need: TbrNaiveNeed, onIsfClick: (() -> Unit)?) {
    run {
        EquationRow(compact = true) {
            EquationOp(Op.OPEN)
            EquationTerm(need.target, stringResource(CoreUiStrings.target_label), AapsTheme.elementColors.tempTarget)
            EquationOp(Op.MINUS)
            EquationTerm(need.naive, stringResource(UiStrings.chip_details_naive))
            EquationOp(Op.CLOSE)
            EquationOp(Op.DIVIDE)
            IsfTerm(need.isf, onClick = onIsfClick, onClickLabel = stringResource(UiStrings.chip_details_isf_how))
            EquationOp(Op.EQUALS)
            EquationTerm(need.insulin, stringResource(UiStrings.chip_details_to_make_up), AapsTheme.elementColors.insulin, result = true)
        }
    }
}

/** SMB path: `( target − avg ) ÷ ISF = held back`. The average is on the SMB line above. */
@Composable
private fun HoldBackRow(hold: TbrHoldBack, onIsfClick: (() -> Unit)?) {
    run {
        EquationRow(compact = true) {
            EquationOp(Op.OPEN)
            EquationTerm(hold.target, stringResource(CoreUiStrings.target_label), AapsTheme.elementColors.tempTarget)
            EquationOp(Op.MINUS)
            EquationTerm(hold.average, stringResource(UiStrings.chip_details_average))
            EquationOp(Op.CLOSE)
            EquationOp(Op.DIVIDE)
            IsfTerm(hold.isf, onClick = onIsfClick, onClickLabel = stringResource(UiStrings.chip_details_isf_how))
            EquationOp(Op.EQUALS)
            EquationTerm(hold.insulin, stringResource(UiStrings.chip_details_held_back_label), AapsTheme.elementColors.insulin, result = true)
        }
    }
}

/**
 * The minutes, one step per row: `60 × U ÷ basal ≈ whole`, the steps this path allows (a grey box), `round( whole ÷
 * 30 ) × 30 = stepped` with a picture of that rounding, `min( hi , max( lo , stepped ) ) = minutes`.
 */
@Composable
private fun MinutesStepsRows(m: TbrMinutesSteps, insulinLabel: String, onBasalClick: (() -> Unit)?) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val minutes = stringResource(UiStrings.chip_details_minutes_label)
    val last = when {
        m.lo != null && m.hi != null && m.stepped != null -> 3
        m.stepped != null                                 -> 2
        else                                              -> 1
    }
    run {
        // Rounded to whole minutes straight away
        EquationRow(compact = true) {
            EquationTerm(MINUTES_PER_HOUR, "")
            EquationOp(Op.TIMES)
            EquationTerm(m.insulin, insulinLabel, AapsTheme.elementColors.insulin)
            EquationOp(Op.DIVIDE)
            // The minutes come from the profile basal, not the basal in the algorithm
            EquationTerm(m.basal, stringResource(CoreUiStrings.profile), tempBasal, onClick = onBasalClick, onClickLabel = stringResource(UiStrings.chip_details_basal_how))
            EquationOp(if (m.rounded || (m.approx && last == 1)) Op.APPROX else Op.EQUALS)
            EquationTerm(m.whole.toString(), minutes, result = last == 1)
        }
        if (m.belowZero) EquationNote(stringResource(UiStrings.chip_details_calc_minutes_below_zero))
        if (m.info.isNotEmpty()) StepInfoBox(m.info)
        m.stepped?.let { stepped ->
            EquationRow(compact = true) {
                EquationOp(Op.ROUND_OPEN)
                EquationTerm(m.whole.toString(), minutes)
                EquationOp(Op.DIVIDE)
                EquationTerm(STEP_MINUTES, "")
                EquationOp(Op.CLOSE)
                EquationOp(Op.TIMES)
                EquationTerm(STEP_MINUTES, "")
                EquationOp(if (m.approx && last == 2) Op.APPROX else Op.EQUALS)
                EquationTerm(stepped.toString(), stringResource(UiStrings.chip_details_calc_steps_30), result = last == 2)
            }
            RoundingScale(whole = m.whole, stepped = stepped, axis = m.axis, lo = m.lo, hi = m.hi)
            if (m.lo != null && m.hi != null) EquationRow(compact = true) {
                EquationOp(Op.MIN_OPEN)
                EquationTerm(m.hi.toString(), stringResource(UiStrings.chip_details_calc_longest), struck = stepped <= m.hi)
                EquationOp(Op.COMMA)
                EquationOp(Op.MAX_OPEN)
                EquationTerm(m.lo.toString(), stringResource(UiStrings.chip_details_calc_shortest), struck = stepped >= m.lo)
                EquationOp(Op.COMMA)
                EquationTerm(stepped.toString(), stringResource(UiStrings.chip_details_calc_steps_30), struck = stepped < m.lo || stepped > m.hi)
                EquationOp(Op.CLOSE)
                EquationOp(Op.CLOSE)
                EquationOp(if (m.approx) Op.APPROX else Op.EQUALS)
                EquationTerm(m.final.toString(), minutes, tempBasal, result = true)
            }
        }
    }
}

/**
 * The rounding to steps of 30 min as a picture: a time line 0..[axis] min with a tick every 30 min, the allowed part
 * [lo]..[hi] shaded, [whole] as a ring and the result [stepped] as a dot, with an arrow from the ring to the dot.
 */
@Composable
private fun RoundingScale(whole: Int, stepped: Int, axis: Int, lo: Int?, hi: Int?) {
    val measurer = rememberTextMeasurer()
    val label = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val track = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val tint = AapsTheme.elementColors.tempBasal
    val description = stringResource(UiStrings.a11y_minutes_rounding, whole, stepped)
    val top = maxOf(axis, whole, stepped)
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(ROUNDING_HEIGHT)
            .padding(horizontal = AapsSpacing.large)
            .semantics { contentDescription = description }
    ) {
        val lineY = size.height * ROUNDING_LINE_AT
        fun x(m: Int) = size.width * m / top
        // The allowed part, shaded
        if (lo != null && hi != null) drawRect(tint.copy(alpha = GUARD_BOX_ALPHA), Offset(x(lo), lineY - ROUNDING_BAND.toPx()), Size(x(hi) - x(lo), 2 * ROUNDING_BAND.toPx()))
        drawLine(track, Offset(0f, lineY), Offset(size.width, lineY), strokeWidth = ROUNDING_TRACK.toPx())
        var m = 0
        while (m <= top) {
            drawLine(track, Offset(x(m), lineY - ROUNDING_TICK.toPx()), Offset(x(m), lineY + ROUNDING_TICK.toPx()), strokeWidth = ROUNDING_TRACK.toPx())
            val text = measurer.measure(m.toString(), label)
            drawText(text, topLeft = Offset((x(m) - text.size.width / 2f).coerceIn(0f, size.width - text.size.width), lineY + ROUNDING_TICK.toPx() + ROUNDING_GAP.toPx()))
            m += STEP
        }
        // Arrow from the whole minutes to the step it rounds to, above the line
        val arrowY = lineY - ROUNDING_ARROW_LIFT.toPx()
        val from = x(whole)
        val to = x(stepped)
        if (from != to) {
            drawLine(ink, Offset(from, arrowY), Offset(to, arrowY), strokeWidth = ROUNDING_TRACK.toPx(), cap = StrokeCap.Round)
            val dir = if (to > from) -1f else 1f
            val head = ROUNDING_HEAD.toPx()
            drawLine(ink, Offset(to, arrowY), Offset(to + dir * head, arrowY - head), strokeWidth = ROUNDING_TRACK.toPx(), cap = StrokeCap.Round)
            drawLine(ink, Offset(to, arrowY), Offset(to + dir * head, arrowY + head), strokeWidth = ROUNDING_TRACK.toPx(), cap = StrokeCap.Round)
        }
        drawCircle(ink, radius = ROUNDING_DOT.toPx(), center = Offset(from, lineY), style = Stroke(ROUNDING_TRACK.toPx()))
        drawCircle(tint, radius = ROUNDING_DOT.toPx(), center = Offset(to, lineY))
    }
}

private const val STEP = 30
private const val ROUNDING_LINE_AT = 0.45f
private val ROUNDING_HEIGHT = 44.dp
private val ROUNDING_TRACK = 1.5.dp
private val ROUNDING_TICK = 4.dp
private val ROUNDING_GAP = 2.dp
private val ROUNDING_BAND = 6.dp
private val ROUNDING_DOT = 5.dp
private val ROUNDING_ARROW_LIFT = 12.dp
private val ROUNDING_HEAD = 4.dp

/** SMB hold back under 30 min: `basal × ( 30 − minutes ) ÷ 30 = raw`, then `round( raw ) = rate` to 0.01 U/h. */
@Composable
private fun LowRateRows(low: TbrLowRate) {
    val tempBasal = AapsTheme.elementColors.tempBasal
    val minutes = stringResource(UiStrings.chip_details_minutes_label)
    val rateLabel = stringResource(CoreUiStrings.units_insulin_rate)
    run {
        // Rounded to 0.01 U/h straight away; the grey box above says so
        EquationRow(compact = true) {
            EquationTerm(low.basal, stringResource(UiStrings.chip_details_algorithm), tempBasal)
            EquationOp(Op.TIMES)
            EquationOp(Op.OPEN)
            EquationTerm(STEP_MINUTES, "")
            EquationOp(Op.MINUS)
            EquationTerm(low.minutes, minutes)
            EquationOp(Op.CLOSE)
            EquationOp(Op.DIVIDE)
            EquationTerm(STEP_MINUTES, "")
            EquationOp(if (low.rounded) Op.APPROX else Op.EQUALS)
            EquationTerm(low.rate, rateLabel, tempBasal, result = true)
        }
    }
}

/** A grey box with an info icon: which steps and durations a temp of this path can have. */
@Composable
private fun StepInfoBox(text: String) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(AapsSpacing.medium),
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Info, contentDescription = null, tint = quiet, modifier = Modifier.size(SMALL_ICON))
        Text(text, style = MaterialTheme.typography.bodySmall, color = quiet)
    }
}

/** How the ISF of this run is made, opened from an ISF value in a sum. */
@Composable
internal fun IsfSourceDialog(isf: TbrIsfSource, onDismiss: () -> Unit) {
    InfoDialog(stringResource(UiStrings.chip_details_isf_in_algorithm), onDismiss = onDismiss) {
        EquationBox {
            if (isf.profile != null && isf.ratio != null) EquationRow {
                EquationTerm(isf.profile, stringResource(CoreUiStrings.profile), notUsedColor(), labelIcon = isfIcon(IsfKind.PROFILE))
                EquationOp(Op.DIVIDE)
                EquationTerm(isf.ratio, isf.ratioLabel, AapsTheme.elementColors.autosens)
                EquationOp(if (isf.approx) Op.APPROX else Op.EQUALS)
                IsfTerm(isf.isf, if (isf.dynamic) IsfKind.VARIABLE else IsfKind.PROFILE, result = true, used = true)
            } else EquationRow {
                IsfTerm(isf.isf, if (isf.dynamic) IsfKind.VARIABLE else IsfKind.PROFILE, result = true, used = true)
            }
            if (isf.dynamic) EquationNote(stringResource(UiStrings.chip_details_isf_dynamic_note))
            isf.future?.let { EquationNote(stringResource(UiStrings.chip_details_isf_future_note, it)) }
        }
    }
}

/**
 * BG below the low limit without a zero temp: `− basal × 20 ÷ 60 = limit`, `IOB < limit` and `Δ min > Δ expected`,
 * so the run went on. Under the guard.
 */
@Composable
internal fun LowGuardSkipRows(skip: TbrLowGuardSkip) {
    val delta = AapsTheme.generalColors.bgDelta
    EquationBox {
        EquationRow(compact = true) {
            EquationOp(Op.MINUS)
            EquationTerm(skip.basal, stringResource(CoreUiStrings.profile), AapsTheme.elementColors.tempBasal)
            EquationOp(Op.TIMES)
            EquationTerm(LGS_SKIP_MINUTES, "")
            EquationOp(Op.DIVIDE)
            EquationTerm(MINUTES_PER_HOUR, "")
            EquationOp(Op.EQUALS)
            EquationTerm(skip.limit, stringResource(UiStrings.chip_details_calc_iob_limit))
        }
        EquationRow(compact = true) {
            EquationTerm(skip.iob, stringResource(CoreUiStrings.iob), iobColor())
            EquationOp(Op.LESS)
            EquationTerm(skip.limit, stringResource(UiStrings.chip_details_calc_iob_limit))
        }
        EquationRow(compact = true) {
            EquationTerm(skip.minDelta, stringResource(UiStrings.chip_details_min_delta_label), delta)
            EquationOp(Op.GREATER)
            EquationTerm(skip.expected, stringResource(UiStrings.chip_details_expected_delta_label))
        }
        EquationNote(stringResource(UiStrings.chip_details_calc_low_guard_skip))
    }
}

/** The 20 of `− basal × 20 ÷ 60`. A plain number, the same in every language. */
private const val LGS_SKIP_MINUTES = "20"
