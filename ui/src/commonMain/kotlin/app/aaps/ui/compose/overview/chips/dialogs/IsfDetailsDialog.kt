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
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import androidx.compose.ui.unit.dp
import app.aaps.core.interfaces.overview.graph.SeriesType
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.createSeriesLine
import app.aaps.ui.compose.overview.graphs.rememberSeriesColors

/** Alpha of the shade for the 7-day TDD bar and the 24 h ISF line. */
private const val SHADE_ALPHA = 0.6f

/** What the Variable ISF dialog shows. All values are display-ready. */
@Immutable
data class IsfDetailsUiState(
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
    val average: IsfAverage? = null
)

/** `K ÷ ( TDD × factor × BG term ) = ISF`, the TDD parts and the ISF curve. */
@Immutable
data class IsfDynamic(
    /** The weighted TDD (before the factor), with unit, e.g. "30.9 U". */
    val tdd: String,
    /** TDD of the last 8 h, weighted ×3, in U; [BarValue.share] is its weight, e.g. "33%". */
    val tddLast8h: BarValue,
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
    /** Adjustment factor × profile percentage, plain number, e.g. "0.55". */
    val factor: String,
    /** The BG term ln(BG ÷ divisor + 1), plain number, e.g. "1.05". */
    val bgTerm: String,
    /** The variable ISF the algorithm uses, in the BG unit, e.g. "5.6". */
    val isf: String,
    /** The BG the algorithm used, in the BG unit, e.g. "6.7". */
    val bg: String,
    /** The insulin divisor in the BG unit: 55/65/75 in mg/dL, divided by 18 in mmol/L, e.g. "3.6". */
    val divisor: String,
    /** True when rounding makes the shown numbers not give [isf] exactly: "≈". */
    val approx: Boolean = false
)

/** ISF at each BG. Points and [current] are fractions of the plot. */
@Immutable
data class IsfCurve(
    val points: List<ChartPoint>,
    /** The current BG and its ISF on the curve. */
    val current: ChartPoint,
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
    var showBgTerm by remember { mutableStateOf(false) }
    ChipDetailsDialog(
        title = stringResource(UiStrings.chip_details_variable_isf),
        lines = state.lines,
        onDismiss = onDismiss,
        content = if (dynamic == null && average == null) null else ({
            if (dynamic != null) {
                Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                    SectionHeader(stringResource(UiStrings.chip_details_tdd), insulin, value = dynamic.tdd)
                    BarRow(stringResource(UiStrings.chip_details_last_8h), dynamic.tddLast8h, insulin)
                    BarRow(stringResource(UiStrings.chip_details_1d), dynamic.tdd1d, insulin)
                    BarRow(stringResource(UiStrings.chip_details_7d_avg), dynamic.tdd7dAvg, insulin.copy(alpha = SHADE_ALPHA))
                }
                EquationBox {
                    EquationRow(compact = true) {
                        EquationTerm(dynamic.k, stringResource(UiStrings.chip_details_fixed))
                        EquationOp(Op.DIVIDE)
                        EquationOp(Op.OPEN)
                        EquationTerm(dynamic.tddValue, stringResource(UiStrings.chip_details_tdd), insulin)
                        EquationOp(Op.TIMES)
                        EquationTerm(dynamic.factor, stringResource(UiStrings.chip_details_factor))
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
                        EquationTerm(dynamic.isf, stringResource(UiStrings.chip_details_variable_isf), isfText, result = true, italic = true)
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
                        EquationTerm(
                            value = average.averageIsf,
                            label = stringResource(UiStrings.chip_details_average_isf),
                            color = isfText,
                            result = true,
                            labelBold = true,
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
                        vLines = listOf(ChartVLine(dynamic.curve.current.x, isfColor)),
                        marks = listOf(ChartMark(dynamic.curve.current, isfColor, text = dynamic.isf))
                    )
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
}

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
                        EquationOp(Op.EQUALS)
                        EquationTerm(dynamic.bgTerm, stringResource(CoreUiStrings.bg_label), bgColor, result = true)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(CoreUiStrings.ok)) } }
    )
}
