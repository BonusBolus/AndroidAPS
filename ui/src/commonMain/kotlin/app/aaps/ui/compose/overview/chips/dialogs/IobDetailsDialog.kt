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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import app.aaps.ui.UiStrings
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.common.Fill

/** The IOB line of the chart: thicker than the areas below it. */
private val IOB_LINE_WIDTH = 2.5.dp

/** Alpha of the filled areas of the IOB curve. */
private const val AREA_ALPHA = 0.55f

/** A line with its area to 0 and no visible stroke, for the parts of the IOB curve. */
private fun areaLine(color: Color): LineCartesianLayer.Line =
    LineCartesianLayer.Line(
        fill = LineCartesianLayer.LineFill.single(Fill(color)),
        stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 0.dp),
        areaFill = LineCartesianLayer.AreaFill.single(Fill(color))
    )

/** Width of one stripe of the negative basal area, and of its gap. */
private val STRIPE_WIDTH = 3.dp

/** Alpha of the stripes of the negative basal area, as the striped bars. */
private const val STRIPE_ALPHA = 0.8f

/**
 * Negative basal IOB as an area to 0 with diagonal stripes, the style of every value below 0 in the dialogs.
 * [stripe] is the width of one stripe in px.
 */
private fun negativeAreaLine(color: Color, stripe: Float): LineCartesianLayer.Line {
    val stripes = Brush.linearGradient(
        0f to color.copy(alpha = STRIPE_ALPHA), 0.5f to color.copy(alpha = STRIPE_ALPHA), 0.5f to Color.Transparent, 1f to Color.Transparent,
        start = Offset.Zero,
        end = Offset(stripe * 2, stripe * 2),
        tileMode = TileMode.Repeated
    )
    return LineCartesianLayer.Line(
        fill = LineCartesianLayer.LineFill.single(Fill(color)),
        stroke = LineCartesianLayer.LineStroke.Continuous(thickness = 1.dp),
        areaFill = LineCartesianLayer.AreaFill.single(Fill(stripes))
    )
}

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
 * The three bars of now on one scale, all 0..1 of the bar width: bolus from [zero] to [bolusEnd], basal from
 * [zero] to [basalEnd] (to the left when basal IOB is negative), and IOB from [zero] to [total].
 */
@Immutable
data class IobNowBar(val zero: Float, val bolusEnd: Float, val basalEnd: Float, val total: Float)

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

/**
 * One time of the IOB curve, all 0..1: the positive parts stacked above 0 (bolus, then positive basal up to
 * [positiveTopY]), the negative parts below 0 down to [negativeBasalY] ([IobCurve.zeroY] when none), and the total.
 */
@Immutable
data class IobCurvePoint(val x: Float, val bolusY: Float, val totalY: Float, val negativeBasalY: Float, val positiveTopY: Float = bolusY)

/** IOB dialog: bolus and basal IOB now and in the next hours. */
@Composable
fun IobDetailsDialog(state: IobDetailsUiState, onDismiss: () -> Unit) {
    val bolusColor = bolusColor()
    val basalColor = basalColor()
    val totalColor = iobColor()
    val negative = state.now.basalEnd < state.now.zero
    var showBasalInfo by remember { mutableStateOf(false) }
    val bolusLabel = stringResource(InterfacesStrings.bolus)
    val basalLabel = stringResource(CoreUiStrings.basal)
    ChipDetailsDialog(title = stringResource(CoreUiStrings.iob), lines = state.lines, onDismiss = onDismiss) {
        Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            SectionHeader(stringResource(UiStrings.chip_details_now), totalColor, value = state.totalText)
            val zeroColor = MaterialTheme.colorScheme.onSurfaceVariant
            val nowDescription = stringResource(UiStrings.a11y_iob_now, state.bolus, state.basal, state.total)
            val now = state.now
            // Steps of the sum on one scale: bolus from 0, basal on from there (left when negative), IOB from 0;
            // one zero line through all bars with "0" under it
            Column(modifier = Modifier.semantics(mergeDescendants = true) { contentDescription = nowDescription }) {
                StackedBarRows(limitFraction = null, limitColor = zeroColor, zeroFraction = now.zero) {
                    BarRow(bolusLabel, state.bolus, listOf(TrackSegment(now.zero, now.bolusEnd, bolusColor)))
                    // A negative basal IOB is striped; the popup of the label says what it means
                    BarRow(
                        basalLabel, state.basal,
                        listOf(TrackSegment(now.zero, now.basalEnd, basalColor, style = if (negative) SegmentStyle.NEGATIVE else SegmentStyle.SOLID)),
                        onLabelClick = { showBasalInfo = true }, onLabelClickLabel = basalLabel
                    )
                    BarRow(stringResource(CoreUiStrings.iob), state.total, listOf(TrackSegment(now.zero, now.total, totalColor)), valueBold = true)
                }
            }
        }
        state.curve?.let { curve -> Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
            SectionHeader(stringResource(UiStrings.chip_details_next_hours), totalColor, unit = stringResource(CoreUiStrings.insulin_unit_shortname))
            // Areas standing on 0, as the overview IOB graph: the positive parts stacked above 0 (positive basal
            // IOB is the band above the bolus), negative basal IOB below 0. The total line is drawn last, on top.
            val totalArea = remember(basalColor) { areaLine(basalColor) }
            val stripe = with(LocalDensity.current) { STRIPE_WIDTH.toPx() }
            val negativeArea = remember(basalColor, stripe) { negativeAreaLine(basalColor, stripe) }
            val bolusArea = remember(bolusColor) { areaLine(bolusColor.copy(alpha = AREA_ALPHA)) }
            val totalLine = remember(totalColor) {
                LineCartesianLayer.Line(fill = LineCartesianLayer.LineFill.single(Fill(totalColor)), stroke = LineCartesianLayer.LineStroke.Continuous(thickness = IOB_LINE_WIDTH))
            }
            DetailsChart(
                series = buildList {
                    add(ChartSeries(curve.points.map { ChartPoint(it.x, it.positiveTopY) }, totalArea))
                    add(ChartSeries(curve.points.map { ChartPoint(it.x, it.bolusY) }, bolusArea))
                    if (curve.points.any { it.negativeBasalY < curve.zeroY }) add(ChartSeries(curve.points.map { ChartPoint(it.x, it.negativeBasalY) }, negativeArea))
                    add(ChartSeries(curve.points.map { ChartPoint(it.x, it.totalY) }, totalLine))
                },
                xTicks = curve.xTicks,
                yTicks = curve.yTicks,
                description = stringResource(UiStrings.a11y_iob_curve, curve.xTicks.lastOrNull()?.label.orEmpty(), state.totalText),
                zeroY = curve.zeroY,
                marks = listOfNotNull(curve.points.firstOrNull()?.let { ChartMark(ChartPoint(it.x, it.totalY), totalColor, text = state.total) })
            )
            LegendRow {
                LegendItem(bolusLabel, bolusColor.copy(alpha = AREA_ALPHA))
                LegendItem(basalLabel, basalColor, if (negative) SwatchStyle.NEGATIVE else SwatchStyle.BOX)
                LegendItem(stringResource(CoreUiStrings.iob), totalColor, SwatchStyle.LINE)
            }
        } }
        EquationBox {
            EquationRow {
                EquationTerm(state.bolus, bolusLabel, bolusColor)
                EquationOp(Op.PLUS)
                EquationTerm(state.basal, basalLabel, basalTextColor(), onClick = { showBasalInfo = true })
                EquationOp(if (state.approx) Op.APPROX else Op.EQUALS)
                EquationTerm(state.total, stringResource(CoreUiStrings.iob), totalColor, result = true)
            }
        }
        if (showBasalInfo) InfoDialog(basalLabel, onDismiss = { showBasalInfo = false }) {
            EquationNote(stringResource(UiStrings.chip_details_basal_iob_info))
            if (negative) EquationNote(stringResource(UiStrings.chip_details_negative_basal_iob))
        }
    }
}

