package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import app.aaps.core.interfaces.overview.IsfStep
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.overview.graph.SeriesType
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.createSeriesLine
import app.aaps.ui.compose.overview.graphs.rememberSeriesColors

/** What the Variable ISF dialog shows. All values are display-ready. */
@Immutable
data class IsfDetailsUiState(
    /** Variable ISF against the profile ISF, for the arrow of the variable ISF. */
    val isfStep: IsfStep = IsfStep.SAME,
    /**
     * The top lines: profile ISF, variable ISF ([LineEmphasis.VARIABLE]) and "Average ISF for Calculator
     * and Carbs" ([LineEmphasis.AVERAGE], the existing `isf_for_carbs` text).
     */
    val lines: List<DialogLine>,
    /** The BG unit, "mmol/L" or "mg/dL", shown at the curves. */
    val bgUnit: String,
    /** How dynamic ISF made the variable ISF. Null without dynamic ISF: then only the lines are shown. */
    val dynamic: IsfDynamic? = null,
    /**
     * The average ISF for the calculator and carbs. Null when the newest loop result has no variable ISF:
     * then the profile ISF is used and only its top line is shown.
     */
    val average: IsfAverage? = null,
    /** Without dynamic ISF: `profile ISF ÷ ratio = ISF`, the ISF the loop doses with. Null with dynamic ISF. */
    val fixed: IsfFixed? = null
)

/** `profile ISF ÷ autosens ratio = ISF` of a run without dynamic ISF (determine_basal `sens`). */
@Immutable
data class IsfFixed(
    /** The profile ISF in the BG unit, e.g. "2.5". */
    val profileIsf: String,
    /** The sensitivity ratio of the run, e.g. "1.10". */
    val ratio: String,
    /** The ISF the loop doses with, in the BG unit. */
    val isf: String,
    /** True when the shown numbers do not give [isf] exactly (rounding, or the profile changed since the run): "≈". */
    val approx: Boolean = false
)

/** `K ÷ ( TDD × factor × BG term ) = ISF`, the TDD parts and the ISF curve. */
@Immutable
data class IsfDynamic(
    /** The weighted TDD (before the factor), with unit, e.g. "30.9 U". */
    val tdd: String,
    /** TDD of the last 8 h, weighted ×3, in U; [BarValue.share] is its weight, e.g. "33%". */
    val tddLast8h: BarValue,
    /** TDD of the last 4 h and of 8 h to 4 h ago, plain numbers: the parts of [tddLast8h]. */
    val last4h: String,
    val last8to4h: String,
    /** TDD of the last day in U, with its weight. */
    val tdd1d: BarValue,
    /** Average TDD of the last 7 days in U, with its weight. */
    val tdd7dAvg: BarValue,
    /** ISF as a function of BG, with the current BG on it. */
    val curve: IsfCurve,
    /** The fixed number of the equation: "100" in mmol/L, "1800" in mg/dL. */
    val k: String,
    /** The weighted TDD as a plain number, e.g. "30.9". */
    val tddValue: String,
    /** The dynamic ISF adjustment factor as a multiplier, e.g. "0.80" for 80 %. */
    val adjustment: String,
    /** The profile percentage as a multiplier, e.g. "1.20" for a 120 % profile switch. */
    val profileFactor: String,
    /** The BG term ln(BG ÷ divisor + 1), plain number, e.g. "1.05". */
    val bgTerm: String,
    /** The variable ISF the algorithm uses, in the BG unit, e.g. "5.6". */
    val isf: String,
    /** The BG the algorithm used, in the BG unit, e.g. "6.7". */
    val bg: String,
    /** The insulin divisor in the BG unit: 55/65/75 in mg/dL, divided by 18 in mmol/L, e.g. "3.6". */
    val divisor: String,
    /** True when rounding makes the shown numbers not give [isf] exactly: "≈". */
    val approx: Boolean = false,
    /** True when the shown BG and divisor do not give [bgTerm] exactly (rounding in mmol/L): "≈". */
    val bgTermApprox: Boolean = false,
    /** The ISF the insulin needed was divided by (future_sens), in the BG unit. Null when the run did not get there. */
    val dosingIsf: String? = null
)

/** ISF at each BG. Points and [current] are fractions of the plot. */
@Immutable
data class IsfCurve(
    val points: List<ChartPoint>,
    /** The current BG and its ISF on the curve. */
    val current: ChartPoint,
    /** The dosing ISF on the curve, at the BG it was made from. Null without a dosing ISF. */
    val dosing: ChartPoint? = null,
    /** BG labels, e.g. "4", "6.7", "10", "15". */
    val xTicks: List<ScaleTick>,
    /** ISF labels, e.g. "3", "5", "8". */
    val yTicks: List<ScaleTick>
)

/** The mean of the variable ISF of the last 24 h: one value per 5 min, results without a value left out. */
@Immutable
data class IsfAverage(
    /** Variable ISF of the last 24 h, oldest first. Fractions of the plot. */
    val points: List<ChartPoint>,
    /** Height of the average line, 0..1. */
    val averageY: Float,
    /** The newest value, drawn as a dot. */
    val current: ChartPoint,
    /** Time labels, e.g. "−24h", "−12h", "now". */
    val xTicks: List<ScaleTick>,
    /** ISF labels in the BG unit. */
    val yTicks: List<ScaleTick>,
    /** Sum of all values, plain number, e.g. "1469". */
    val sum: String,
    /** How many values were added up, e.g. "288". */
    val count: String,
    /** The average ISF, in the BG unit, e.g. "5.1". */
    val averageIsf: String,
    /** The newest variable ISF, in the BG unit, e.g. "5.6". */
    val nowIsf: String,
    /** True when the shown sum ÷ count does not give [averageIsf] exactly (rounding): "≈". */
    val approx: Boolean = false
)

/**
 * Variable ISF dialog. Order: the TDD parts, the ISF sum, the average-ISF sum, then the charts (ISF over BG,
 * variable ISF of the last 24 h).
 */
@Composable
fun IsfDetailsDialog(state: IsfDetailsUiState, onDismiss: () -> Unit) {
    val insulin = AapsTheme.elementColors.insulin
    // Lines keep the plain colour, text gets the readable tint. Italic = variable ISF, bold = average ISF.
    val isfColor = AapsTheme.elementColors.sensitivity
    val isfText = isfTextColor()
    val bgColor = AapsTheme.generalColors.bgInRange
    val dynamic = state.dynamic
    val average = state.average
    val colors = rememberSeriesColors()
    val fixed = state.fixed
    var showBgTerm by remember { mutableStateOf(false) }
    var show8h by remember { mutableStateOf(false) }
    ChipDetailsDialog(
        title = stringResource(UiStrings.chip_details_variable_isf),
        lines = state.lines,
        onDismiss = onDismiss,
        content = if (dynamic == null && average == null && fixed == null) null else ({
            if (fixed != null) {
                EquationBox {
                    EquationRow {
                        EquationTerm(fixed.profileIsf, stringResource(UiStrings.chip_details_profile_isf_short), labelIcon = isfIcon(IsfKind.PROFILE))
                        EquationOp(Op.DIVIDE)
                        EquationTerm(fixed.ratio, stringResource(UiStrings.chip_details_autosens))
                        EquationOp(if (fixed.approx) Op.APPROX else Op.EQUALS)
                        IsfTerm(fixed.isf, IsfKind.PROFILE, stringResource(UiStrings.chip_details_isf_in_algorithm), result = true)
                    }
                }
            }
            if (dynamic != null) {
                Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                    SectionHeader(stringResource(UiStrings.chip_details_tdd), insulin, value = dynamic.tdd)
                    // A 24 h value: the last 8 h, weighted to the newest 4 h, times 3. A tap shows the sum.
                    val label8h = stringResource(UiStrings.chip_details_last_8h_x3)
                    BarRow(
                        label8h, dynamic.tddLast8h, insulin,
                        onLabelClick = { show8h = true },
                        onLabelClickLabel = stringResource(UiStrings.chip_details_what_is, label8h)
                    )
                    BarRow(stringResource(UiStrings.chip_details_yesterday), dynamic.tdd1d, insulin)
                    BarRow(stringResource(UiStrings.chip_details_7d_avg), dynamic.tdd7dAvg, insulin)
                }
                EquationBox {
                    EquationRow(compact = true) {
                        EquationTerm(dynamic.k, stringResource(UiStrings.chip_details_fixed))
                        EquationOp(Op.DIVIDE)
                        EquationOp(Op.OPEN)
                        EquationTerm(dynamic.tddValue, stringResource(UiStrings.chip_details_tdd), insulin)
                        EquationOp(Op.TIMES)
                        EquationTerm(dynamic.adjustment, stringResource(UiStrings.chip_details_factor))
                        EquationOp(Op.TIMES)
                        EquationTerm(dynamic.profileFactor, stringResource(UiStrings.chip_details_profile_percent))
                        EquationOp(Op.TIMES)
                        // The BG part: a tap shows how it is made
                        EquationTerm(
                            value = dynamic.bgTerm,
                            label = stringResource(CoreUiStrings.bg_label),
                            color = bgColor,
                            onClick = { showBgTerm = true },
                            onClickLabel = stringResource(UiStrings.chip_details_bg_term_how)
                        )
                        EquationOp(Op.CLOSE)
                        EquationOp(if (dynamic.approx) Op.APPROX else Op.EQUALS)
                        IsfTerm(dynamic.isf, IsfKind.VARIABLE, stringResource(UiStrings.chip_details_variable_isf), result = true, step = state.isfStep)
                    }
                }
            }
            if (average != null) {
                var showAverage by remember { mutableStateOf(false) }
                EquationBox {
                    EquationRow {
                        EquationTerm(average.sum, stringResource(UiStrings.chip_details_sum_24h))
                        EquationOp(Op.DIVIDE)
                        EquationTerm(average.count, stringResource(UiStrings.chip_details_values))
                        EquationOp(if (average.approx) Op.APPROX else Op.EQUALS)
                        // A tap tells what the values are and where the average ISF is used
                        IsfTerm(
                            value = average.averageIsf,
                            kind = IsfKind.AVERAGE,
                            label = stringResource(UiStrings.chip_details_average_isf),
                            result = true,
                            onClick = { showAverage = true },
                            onClickLabel = stringResource(UiStrings.chip_details_what_is, stringResource(UiStrings.chip_details_average_isf))
                        )
                    }
                }
                if (showAverage) InfoDialog(stringResource(UiStrings.chip_details_average_isf), onDismiss = { showAverage = false }) {
                    EquationNote(stringResource(UiStrings.chip_details_isf_average_note))
                }
            }
            if (dynamic != null) {
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                    SectionHeader(stringResource(UiStrings.chip_details_isf_at_bg), isfText, unit = state.bgUnit)
                    // No overview graph shows ISF over BG: the variable ISF series style of the overview
                    DetailsChart(
                        series = listOf(ChartSeries(dynamic.curve.points, createSeriesLine(SeriesType.VAR_SENSITIVITY, colors))),
                        xTicks = dynamic.curve.xTicks,
                        yTicks = dynamic.curve.yTicks,
                        description = stringResource(UiStrings.a11y_isf_curve, dynamic.bg, dynamic.isf),
                        vLines = listOfNotNull(ChartVLine(dynamic.curve.current.x, isfColor), dynamic.curve.dosing?.let { ChartVLine(it.x, insulin) }),
                        marks = listOfNotNull(
                            ChartMark(dynamic.curve.current, isfColor, text = dynamic.isf),
                            dynamic.curve.dosing?.let { ChartMark(it, insulin, text = dynamic.dosingIsf.orEmpty(), below = true) }
                        )
                    )
                    if (dynamic.curve.dosing != null) LegendRow {
                        LegendItem(stringResource(UiStrings.chip_details_variable_isf), isfColor, SwatchStyle.LINE, fontStyle = FontStyle.Italic)
                        LegendItem(stringResource(UiStrings.chip_details_dosing_isf), insulin, SwatchStyle.LINE)
                    }
                }
            }
            if (average != null) {
                Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                    SectionHeader(stringResource(UiStrings.chip_details_isf_last_24h), isfText, unit = state.bgUnit)
                    // As on the overview: variable ISF solid, the wizard (average) ISF dashed
                    DetailsChart(
                        series = listOf(
                            ChartSeries(average.points, createSeriesLine(SeriesType.VAR_SENSITIVITY, colors)),
                            ChartSeries(listOf(ChartPoint(0f, average.averageY), ChartPoint(1f, average.averageY)), createSeriesLine(SeriesType.WIZARD_ISF, colors))
                        ),
                        xTicks = average.xTicks,
                        yTicks = average.yTicks,
                        description = stringResource(UiStrings.a11y_isf_average_curve, average.averageIsf, average.nowIsf),
                        marks = listOf(
                            ChartMark(average.current, isfColor, text = average.nowIsf),
                            ChartMark(ChartPoint(0.1f, average.averageY), colors.colorFor(SeriesType.WIZARD_ISF), text = average.averageIsf, size = 0.dp)
                        )
                    )
                    LegendRow {
                        LegendItem(stringResource(UiStrings.chip_details_variable_isf), colors.colorFor(SeriesType.VAR_SENSITIVITY), SwatchStyle.LINE, fontStyle = FontStyle.Italic)
                        LegendItem(stringResource(UiStrings.chip_details_average), colors.colorFor(SeriesType.WIZARD_ISF), SwatchStyle.DASHED_LINE, fontWeight = FontWeight.Bold)
                    }
                }
            }
        })
    )
    if (showBgTerm && dynamic != null) BgTermDialog(dynamic, onDismiss = { showBgTerm = false })
    if (show8h && dynamic != null) InfoDialog(stringResource(UiStrings.chip_details_last_8h_x3), onDismiss = { show8h = false }) {
        EquationBox {
            EquationRow(compact = true) {
                EquationOp(Op.OPEN)
                EquationOp(WEIGHT_4H)
                EquationTerm(dynamic.last4h, stringResource(UiStrings.chip_details_last_4h), insulin)
                EquationOp(Op.PLUS)
                EquationOp(WEIGHT_8TO4H)
                EquationTerm(dynamic.last8to4h, stringResource(UiStrings.chip_details_8_to_4h), insulin)
                EquationOp(Op.CLOSE)
                EquationOp(TIMES_3)
                EquationOp(Op.EQUALS)
                EquationTerm(dynamic.tddLast8h.text, stringResource(UiStrings.chip_details_last_8h_x3), insulin, result = true)
            }
        }
        EquationNote(stringResource(UiStrings.chip_details_last_8h_note))
    }
}

/** The weights of `calculateRawDynIsf`: the newest 4 h count more. Numbers, not text. */
private const val WEIGHT_4H = "1.4 ×"
private const val WEIGHT_8TO4H = "0.6 ×"
private const val TIMES_3 = "× 3"

/** How the BG part of the variable ISF is made: `ln( BG ÷ divisor + 1 )`. */
@Composable
private fun BgTermDialog(dynamic: IsfDynamic, onDismiss: () -> Unit) {
    val bgColor = AapsTheme.generalColors.bgInRange
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(UiStrings.chip_details_bg_term_title), modifier = Modifier.semantics { heading() }) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                Text(text = stringResource(UiStrings.chip_details_bg_term_text_1), style = MaterialTheme.typography.bodyMedium)
                Text(text = stringResource(UiStrings.chip_details_bg_term_text_2), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                EquationBox {
                    EquationRow {
                        EquationOp(Op.LN_OPEN)
                        EquationTerm(dynamic.bg, stringResource(CoreUiStrings.bg_label), bgColor)
                        EquationOp(Op.DIVIDE)
                        EquationTerm(dynamic.divisor, stringResource(UiStrings.chip_details_divisor))
                        EquationOp(Op.PLUS_ONE_CLOSE)
                        EquationOp(if (dynamic.bgTermApprox) Op.APPROX else Op.EQUALS)
                        EquationTerm(dynamic.bgTerm, stringResource(CoreUiStrings.bg_label), bgColor, result = true)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(CoreUiStrings.ok)) } }
    )
}
