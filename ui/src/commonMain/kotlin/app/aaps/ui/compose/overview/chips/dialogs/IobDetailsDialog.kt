package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.graphs.rememberIobLineStyles
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.common.Fill

/** Basal IOB is drawn as a lighter shade of the insulin colour. */
private const val BASAL_ALPHA = 0.5f

/** Alpha of the filled areas of the IOB curve. */
private const val AREA_ALPHA = 0.55f

/** What the IOB dialog shows. All values are display-ready. */
@Immutable
data class IobDetailsUiState(
    /** The top lines: bolus IOB, basal IOB and (bold) IOB, each with "U". */
    val lines: List<DialogLine>,
    /** Bolus IOB in U, plain number, e.g. "0.70". */
    val bolus: String,
    /** Basal IOB in U, plain number, can be negative, e.g. "0.22". */
    val basal: String,
    /** Total IOB in U, plain number, e.g. "0.92". */
    val total: String,
    /** Total IOB with unit, e.g. "0.92 U". */
    val totalText: String,
    /** The bar of this moment. */
    val now: IobNowBar,
    /** Bolus and total IOB of the next hours. Null when there is no profile. */
    val curve: IobCurve? = null,
    /** True when rounding makes bolus + basal not give the total exactly: "≈". */
    val approx: Boolean = false
)

/**
 * The "now" bar: bolus from [zero] to [bolusEnd], basal from [bolusEnd] to [basalEnd]. All 0..1 of the bar
 * width. Basal IOB can be negative, then [basalEnd] is left of [bolusEnd].
 */
@Immutable
data class IobNowBar(val zero: Float, val bolusEnd: Float, val basalEnd: Float)

/** IOB of the next hours. All values are fractions of the plot. */
@Immutable
data class IobCurve(
    /** Oldest (now) first. */
    val points: List<IobCurvePoint>,
    /** Height of IOB 0, 0..1 (above 0 when basal IOB goes negative). */
    val zeroY: Float,
    /** Time labels, e.g. "now", "+1h" … "+5h". The last one is also read by the screen reader. */
    val xTicks: List<ScaleTick>,
    /** IOB labels in U, e.g. "0", "1". */
    val yTicks: List<ScaleTick>
)

/** One time of the IOB curve: the top of the bolus part and the total, both 0..1. */
@Immutable
data class IobCurvePoint(val x: Float, val bolusY: Float, val totalY: Float)

/** IOB dialog: bolus and basal IOB now and in the next hours. */
@Composable
fun IobDetailsDialog(state: IobDetailsUiState, onDismiss: () -> Unit) {
    val bolusColor = AapsTheme.elementColors.insulin
    val basalColor = bolusColor.copy(alpha = BASAL_ALPHA)
    val totalColor = MaterialTheme.colorScheme.onSurface
    val bolusLabel = stringResource(InterfacesStrings.bolus)
    val basalLabel = stringResource(CoreUiStrings.basal)
    ChipDetailsDialog(title = stringResource(CoreUiStrings.iob), lines = state.lines, onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            SectionHeader(stringResource(UiStrings.chip_details_now), bolusColor, value = state.totalText)
            val zeroColor = MaterialTheme.colorScheme.onSurfaceVariant
            val nowDescription = stringResource(UiStrings.a11y_iob_now, state.bolus, state.basal, state.total)
            BarTrack(
                segments = listOf(
                    TrackSegment(state.now.zero, state.now.bolusEnd, bolusColor),
                    TrackSegment(state.now.bolusEnd, state.now.basalEnd, basalColor)
                ),
                markerFraction = state.now.zero,
                markerColor = zeroColor,
                modifier = Modifier.semantics { contentDescription = nowDescription }
            )
            LegendRow(note = stringResource(UiStrings.chip_details_zero_mark)) {
                LegendItem(bolusLabel, bolusColor)
                LegendItem(basalLabel, basalColor)
            }
        }
        state.curve?.let { curve -> Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            SectionHeader(stringResource(UiStrings.chip_details_next_hours), bolusColor, unit = stringResource(CoreUiStrings.insulin_unit_shortname))
            // IOB as on the overview IOB graph (line with area, standing on 0); the bolus part dashed
            val iobStyles = rememberIobLineStyles()
            val iobColor = AapsTheme.generalColors.iobPrediction
            val bolusLine = remember(iobColor) {
                LineCartesianLayer.Line(
                    fill = LineCartesianLayer.LineFill.single(Fill(iobColor)),
                    stroke = LineCartesianLayer.LineStroke.Dashed(thickness = 1.dp, cap = StrokeCap.Round, dashLength = 4.dp, gapLength = 3.dp)
                )
            }
            DetailsChart(
                series = listOf(
                    ChartSeries(curve.points.map { ChartPoint(it.x, it.totalY) }, iobStyles.iobLine),
                    ChartSeries(curve.points.map { ChartPoint(it.x, it.bolusY) }, bolusLine)
                ),
                xTicks = curve.xTicks,
                yTicks = curve.yTicks,
                description = stringResource(UiStrings.a11y_iob_curve, curve.xTicks.lastOrNull()?.label.orEmpty(), state.totalText),
                zeroY = curve.zeroY,
                marks = listOfNotNull(curve.points.firstOrNull()?.let { ChartMark(ChartPoint(it.x, it.totalY), totalColor, text = state.total) })
            )
            LegendRow {
                LegendItem(stringResource(CoreUiStrings.iob), iobColor, SwatchStyle.LINE)
                LegendItem(bolusLabel, iobColor, SwatchStyle.DASHED_LINE)
            }
        } }
        EquationBox {
            EquationRow {
                EquationTerm(state.bolus, bolusLabel, bolusColor)
                EquationOp(Op.PLUS)
                EquationTerm(state.basal, basalLabel, basalColor)
                EquationOp(if (state.approx) Op.APPROX else Op.EQUALS)
                EquationTerm(state.total, stringResource(CoreUiStrings.iob), bolusColor, result = true)
            }
        }
    }
}

