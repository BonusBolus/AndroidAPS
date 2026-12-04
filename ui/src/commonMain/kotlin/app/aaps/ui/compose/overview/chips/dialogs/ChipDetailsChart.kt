package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LeftToRight
import app.aaps.ui.compose.overview.graphs.rememberGridLine
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.CartesianDrawingContext
import com.patrykandpatrick.vico.compose.cartesian.CartesianMeasuringContext
import com.patrykandpatrick.vico.compose.cartesian.Zoom
import com.patrykandpatrick.vico.compose.cartesian.axis.Axis
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianValueFormatter
import com.patrykandpatrick.vico.compose.cartesian.data.lineModel
import com.patrykandpatrick.vico.compose.cartesian.decoration.Decoration
import com.patrykandpatrick.vico.compose.cartesian.layer.CartesianLayerPadding
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.rememberVicoZoomState
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Position
import com.patrykandpatrick.vico.compose.common.component.LineComponent
import com.patrykandpatrick.vico.compose.common.component.TextComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import kotlin.math.abs

/** Height of a chart in a chip detail dialog. */
internal val DETAILS_CHART_HEIGHT: Dp = 140.dp

/**
 * The plot of a dialog chart runs from 0 to this on both axes. The UiStates give positions as fractions
 * 0..1 (already scaled by the builders); the chart multiplies them by this.
 */
private const val SCALE = 1000.0

/** Radius of the number badge of a numbered [ChartVLine]: the size of `NumberBadge`. */
private val BADGE_RADIUS = 9.dp

/** Room at the left and right of the plot, so the first and last time label are not cut off. */
private val EDGE_PADDING_START = 8.dp
private val EDGE_PADDING_END = 14.dp

/** Height of the band above the plot for the labels of the vertical lines, with [DetailsChart] labelsOutside. */
private val LABEL_BAND = 16.dp

/** About the room the time labels take under the plot. */
private val TIME_AXIS_ROOM = 24.dp

/** Gap between the plot and a label outside it. */
private val OUTSIDE_GAP = 3.dp

/** A tap this near to a tap target opens it. */
private val TAP_RADIUS = 20.dp

/**
 * Where the tappable parts of a chart were drawn, in the canvas of the chart. Filled while drawing, read
 * by the tap handler. The same canvas as the tap, because the tap handler is the last modifier.
 */
internal class ChartTapTargets {

    val items = mutableListOf<Pair<Offset, Int>>()
}

/** One series of a dialog chart: its points (fractions of the plot) and an overview line style. */
@Immutable
internal data class ChartSeries(val points: List<ChartPoint>, val line: LineCartesianLayer.Line)

/** A shade between two heights (fractions), drawn under the series, as the in-range shade of the BG graph. */
@Immutable
internal data class ChartShade(val from: Float, val to: Float, val color: Color)

/**
 * A horizontal line at a height (fraction), under the series. A [label] is drawn at the right end of the
 * line in its colour; with [tapId] a tap on it calls the chart's `onTap`.
 */
@Immutable
internal data class ChartHLine(val y: Float, val color: Color, val dashed: Boolean = true, val label: String = "", val tapId: Int? = null)

/**
 * A vertical line at a position (fraction), e.g. now or a meal start. [number] draws a badge at its top,
 * [label] a short text at its top. With [tapId] a tap on the label calls the chart's `onTap`.
 */
@Immutable
internal data class ChartVLine(val x: Float, val color: Color, val number: String = "", val label: String = "", val tapId: Int? = null)

/** How a marked point is drawn. */
internal enum class MarkStyle { DOT, RING, DIAMOND, TRIANGLE }

/**
 * A marked point with an optional [text] above it (or [below]). With [second] two lines have this point:
 * a dot is half in each colour, a ring is dashed in both. With [tapId] a tap on it calls the chart's `onTap`.
 */
@Immutable
internal data class ChartMark(
    val point: ChartPoint,
    val color: Color,
    val style: MarkStyle = MarkStyle.DOT,
    val text: String = "",
    val below: Boolean = false,
    val size: Dp = 5.dp,
    val second: Color? = null,
    val tapId: Int? = null
)

/**
 * A chart of a chip detail dialog, drawn with Vico as the overview graphs: the same axis style (labels
 * only, dotted grid, a quiet baseline) and the line styles of the overview series, passed in [series].
 * Not scrollable or zoomable: it shows the whole range. It sits on its own rounded panel, a step darker
 * than the dialog, so the lines read well there and it is not taken for an overview graph.
 *
 * [zeroY] is where the value 0 is (a fraction): area fills and columns stand on it, as on the overview,
 * also when a series goes below 0 (basal IOB, deviations).
 *
 * [endSeries] belong to a second value scale with its labels [endTicks] on the right. Both scales use the
 * same plot fractions, so the builder puts each value where its own scale says. [startLabelColor] and
 * [endLabelColor] colour the labels of each side, as the overview colours an axis like its series.
 */
@Composable
internal fun DetailsChart(
    series: List<ChartSeries>,
    xTicks: List<ScaleTick>,
    yTicks: List<ScaleTick>,
    description: String,
    modifier: Modifier = Modifier,
    zeroY: Float = 0f,
    shades: List<ChartShade> = emptyList(),
    hLines: List<ChartHLine> = emptyList(),
    vLines: List<ChartVLine> = emptyList(),
    marks: List<ChartMark> = emptyList(),
    height: Dp = DETAILS_CHART_HEIGHT,
    endSeries: List<ChartSeries> = emptyList(),
    endTicks: List<ScaleTick> = emptyList(),
    startLabelColor: Color = Color.Unspecified,
    endLabelColor: Color = Color.Unspecified,
    labelsOutside: Boolean = false,
    endUnder: Boolean = false,
    onTap: ((Int) -> Unit)? = null
) {
    // Vico needs at least one point per series
    val drawn = series.filter { it.points.isNotEmpty() }
    val endDrawn = endSeries.filter { it.points.isNotEmpty() }
    val hasEnd = endDrawn.isNotEmpty()
    val zero = zeroY.toDouble() * SCALE
    fun y(fraction: Float) = fraction * SCALE - zero
    val modelProducer = remember { CartesianChartModelProducer() }
    LaunchedEffect(drawn, endDrawn, zero) {
        if (drawn.isEmpty()) return@LaunchedEffect
        modelProducer.runTransaction {
            // One model per layer, in the order of the layers below
            lineModel { drawn.forEach { s -> series(x = s.points.map { it.x * SCALE }, y = s.points.map { y(it.y) }) } }
            if (endDrawn.isNotEmpty()) lineModel { endDrawn.forEach { s -> series(x = s.points.map { it.x * SCALE }, y = s.points.map { y(it.y) }) } }
        }
    }
    // With labelsOutside: a band above the plot for the labels of the vertical lines, and room at the right for
    // the labels of the horizontal lines, so no label covers the lines of the plot
    val topBand = if (labelsOutside && vLines.any { it.label.isNotEmpty() }) (LABEL_BAND / (height - TIME_AXIS_ROOM)).toDouble() else 0.0
    val rangeProvider = remember(zero, topBand) { CartesianLayerRangeProvider.fixed(minX = 0.0, maxX = SCALE, minY = -zero, maxY = SCALE * (1 + topBand) - zero) }
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val startColor = startLabelColor.takeOrElse { labelColor }
    val endColor = endLabelColor.takeOrElse { labelColor }
    val valueStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
    val gridColor = AapsTheme.generalColors.graphGrid
    val surface = MaterialTheme.colorScheme.surfaceContainerLow
    val panelShape = MaterialTheme.shapes.small
    val smallStyle = MaterialTheme.typography.labelSmall.copy(color = labelColor)
    val targets = remember { ChartTapTargets() }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val endRoom = if (!labelsOutside) EDGE_PADDING_END else hLines.filter { it.label.isNotEmpty() }
        .maxOfOrNull { with(density) { measurer.measure(it.label, smallStyle).size.width.toDp() } + OUTSIDE_GAP * 2 }
        ?.coerceAtLeast(EDGE_PADDING_END) ?: EDGE_PADDING_END
    val decoration = remember(shades, hLines, vLines, marks, zero, valueStyle, smallStyle, surface, labelsOutside) {
        DetailsDecoration(shades, hLines, vLines, marks, zero, TextComponent(textStyle = valueStyle), smallStyle, surface, targets, measurer, labelsOutside)
    }
    val yValues = remember(yTicks, zero) { yTicks.map { y(it.fraction) } }
    val xValues = remember(xTicks) { xTicks.map { it.fraction * SCALE } }
    val yFormatter = remember(yTicks, yValues) { tickFormatter(yValues, yTicks) }
    val endValues = remember(endTicks, zero) { endTicks.map { y(it.fraction) } }
    val endFormatter = remember(endTicks, endValues) { tickFormatter(endValues, endTicks) }
    val xFormatter = remember(xTicks, xValues) { tickFormatter(xValues, xTicks) }
    val startLayer = rememberLineCartesianLayer(
        lineProvider = LineCartesianLayer.LineProvider.series(drawn.ifEmpty { endDrawn }.map { it.line }),
        rangeProvider = rangeProvider,
        verticalAxisPosition = Axis.Position.Vertical.Start
    )
    val endLayer = rememberLineCartesianLayer(
        lineProvider = LineCartesianLayer.LineProvider.series(endDrawn.ifEmpty { drawn }.map { it.line }),
        rangeProvider = rangeProvider,
        verticalAxisPosition = Axis.Position.Vertical.End
    )
    val endAxis = VerticalAxis.rememberEnd(
        itemPlacer = remember(endValues) { FixedVerticalPlacer(endValues) },
        valueFormatter = endFormatter,
        label = rememberTextComponent(style = TextStyle(color = endColor)),
        line = null,
        tick = null,
        // The grid is the one of the left scale
        guideline = null
    )
    if (drawn.isEmpty()) return
    LeftToRight {
        CartesianChartHost(
            chart = rememberCartesianChart(
                // With endUnder the series of the right scale are drawn first, so the left series run over them
                *(if (endUnder) listOfNotNull(endLayer.takeIf { hasEnd }, startLayer) else listOfNotNull(startLayer, endLayer.takeIf { hasEnd })).toTypedArray(),
                startAxis = VerticalAxis.rememberStart(
                    itemPlacer = remember(yValues) { FixedVerticalPlacer(yValues) },
                    valueFormatter = yFormatter,
                    label = rememberTextComponent(style = TextStyle(color = startColor)),
                    line = null,
                    tick = null,
                    guideline = rememberGridLine()
                ),
                endAxis = endAxis.takeIf { hasEnd && endTicks.isNotEmpty() },
                bottomAxis = HorizontalAxis.rememberBottom(
                    itemPlacer = remember(xValues) { FixedHorizontalPlacer(xValues) },
                    valueFormatter = xFormatter,
                    // No labels when the chart has no time ticks (a chart above another one with the same time axis)
                    label = rememberTextComponent(style = TextStyle(color = labelColor)).takeIf { xTicks.isNotEmpty() },
                    line = LineComponent(fill = Fill(gridColor)),
                    tick = null,
                    guideline = rememberGridLine()
                ),
                decorations = listOf(decoration),
                layerPadding = { CartesianLayerPadding(unscalableStart = EDGE_PADDING_START, unscalableEnd = endRoom) },
                getXStep = { _, _, _ -> 1.0 }
            ),
            modelProducer = modelProducer,
            scrollState = rememberVicoScrollState(scrollEnabled = false),
            zoomState = rememberVicoZoomState(zoomEnabled = false, initialZoom = Zoom.Content),
            modifier = modifier
                .fillMaxWidth()
                .clip(panelShape)
                .background(surface)
                .padding(AapsSpacing.small)
                .height(height)
                .semantics { contentDescription = description }
                .then(
                    if (onTap == null) Modifier
                    else Modifier.pointerInput(onTap) {
                        detectTapGestures { tap ->
                            targets.items
                                .minByOrNull { (at, _) -> (at - tap).getDistance() }
                                ?.takeIf { (at, _) -> (at - tap).getDistance() <= TAP_RADIUS.toPx() }
                                ?.let { onTap(it.second) }
                        }
                    }
                )
        )
    }
}

/**
 * The label of the tick nearest to [value]. Vico labels only the tick values (see the placers), but it
 * also asks for other values to measure the axis, and it does not accept a blank label.
 */
private fun tickFormatter(values: List<Double>, ticks: List<ScaleTick>): CartesianValueFormatter =
    CartesianValueFormatter { _, value, _ ->
        values.indices.minByOrNull { abs(values[it] - value) }?.let { ticks[it].label }?.takeIf { it.isNotBlank() } ?: NO_LABEL
    }

/** What an axis without ticks is measured with. */
private const val NO_LABEL = "0"

/** Labels and grid lines exactly at the ticks of the UiState. */
private data class FixedVerticalPlacer(private val values: List<Double>) : VerticalAxis.ItemPlacer by VerticalAxis.ItemPlacer.step() {

    override fun getLabelValues(context: CartesianDrawingContext, axisHeight: Float, maxLabelHeight: Float, position: Axis.Position.Vertical): List<Double> = values

    override fun getWidthMeasurementLabelValues(context: CartesianMeasuringContext, axisHeight: Float, maxLabelHeight: Float, position: Axis.Position.Vertical): List<Double> = values
}

/** Labels and grid lines exactly at the ticks of the UiState. */
private data class FixedHorizontalPlacer(private val values: List<Double>) : HorizontalAxis.ItemPlacer by HorizontalAxis.ItemPlacer.aligned() {

    override fun getLabelValues(
        context: CartesianDrawingContext,
        visibleXRange: ClosedFloatingPointRange<Double>,
        fullXRange: ClosedFloatingPointRange<Double>,
        maxLabelWidth: Float
    ): List<Double> = values
}

/** The shades, lines and marked points of a dialog chart, in the canvas of the Vico chart. */
private data class DetailsDecoration(
    val shades: List<ChartShade>,
    val hLines: List<ChartHLine>,
    val vLines: List<ChartVLine>,
    val marks: List<ChartMark>,
    val zero: Double,
    val text: TextComponent,
    val smallStyle: TextStyle,
    val surface: Color,
    val targets: ChartTapTargets,
    val measurer: TextMeasurer,
    val labelsOutside: Boolean
) : Decoration {

    /** Small labels in the colour of their line. */
    private val small = mutableMapOf<Color, TextComponent>()

    private fun smallText(color: Color): TextComponent = small.getOrPut(color) { TextComponent(textStyle = smallStyle.copy(color = color.takeOrElse { smallStyle.color })) }

    private fun CartesianDrawingContext.canvasX(fraction: Float): Float =
        layerBounds.left + layerDimensions.startPadding +
            layerDimensions.xSpacing * ((fraction * SCALE - ranges.minX) / ranges.xStep).toFloat() - scroll

    private fun CartesianDrawingContext.canvasY(fraction: Float): Float {
        val yRange = ranges.getYRange(Axis.Position.Vertical.Start)
        if (yRange.length == 0.0) return layerBounds.bottom
        return (layerBounds.bottom - ((fraction * SCALE - zero - yRange.minY) / yRange.length).toFloat() * layerBounds.height)
            .coerceIn(layerBounds.top, layerBounds.bottom)
    }

    override fun drawUnderLayers(context: CartesianDrawingContext) {
        targets.items.clear()
        with(context) {
            if (ranges.xStep == 0.0) return
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.pixels, 3.dp.pixels))
            // With the labels outside, the lines stop at the end of the plot: the labels are right of it
            val right = if (labelsOutside) canvasX(1f) else layerBounds.right
            with(mutableDrawScope) {
                shades.forEach { shade ->
                    val top = canvasY(maxOf(shade.from, shade.to))
                    val bottom = canvasY(minOf(shade.from, shade.to))
                    if (bottom > top) drawRect(shade.color, Offset(layerBounds.left, top), Size(right - layerBounds.left, bottom - top))
                }
                hLines.forEach { line ->
                    val y = canvasY(line.y)
                    drawLine(line.color, Offset(layerBounds.left, y), Offset(right, y), 1.dp.pixels, pathEffect = if (line.dashed) dash else null)
                }
            }
        }
    }

    override fun drawOverLayers(context: CartesianDrawingContext) {
        with(context) {
            if (ranges.xStep == 0.0) return
            val dash = PathEffect.dashPathEffect(floatArrayOf(3.dp.pixels, 3.dp.pixels))
            with(mutableDrawScope) {
                vLines.forEach { line ->
                    val x = canvasX(line.x)
                    val top = if (labelsOutside) canvasY(1f) else layerBounds.top
                    drawLine(line.color, Offset(x, top), Offset(x, layerBounds.bottom), 1.dp.pixels, StrokeCap.Round, dash)
                    // A numbered line gets a badge at its top, as the numbered rows above the chart
                    if (line.number.isNotEmpty()) drawCircle(line.color, BADGE_RADIUS.pixels, Offset(x, layerBounds.top + BADGE_RADIUS.pixels))
                }
                val points = marks.map { Offset(canvasX(it.point.x), canvasY(it.point.y)) }
                // Triangles last, so a dot or ring never covers one
                marks.indices.sortedBy { marks[it].style == MarkStyle.TRIANGLE }.forEach { i ->
                    val mark = marks[i]
                    val r = mark.size.pixels
                    val second = mark.second
                    val point = points[i]
                    // A triangle on top of another mark goes just below it, with a short tick up to its point
                    val covers = mark.style == MarkStyle.TRIANGLE &&
                        points.indices.any { j -> j != i && marks[j].style != MarkStyle.TRIANGLE && (points[j] - point).getDistance() < r * 1.8f }
                    val at = if (covers) point + Offset(0f, r * 2.6f) else point
                    if (covers) drawLine(mark.color, point, at - Offset(0f, r), 1.dp.pixels)
                    mark.tapId?.let { targets.items.add(at to it) }
                    when (mark.style) {
                        MarkStyle.DOT     -> if (second == null) drawCircle(mark.color, r, at)
                        else {
                            // Two lines at this point: the left half in one colour, the right half in the other
                            drawArc(mark.color, 90f, 180f, true, Offset(at.x - r, at.y - r), Size(2 * r, 2 * r))
                            drawArc(second, 270f, 180f, true, Offset(at.x - r, at.y - r), Size(2 * r, 2 * r))
                        }
                        MarkStyle.RING    -> {
                            drawCircle(surface, r, at)
                            if (second == null) drawCircle(mark.color, r, at, style = Stroke(2.dp.pixels))
                            else {
                                // Dashed in both colours: the second fills the gaps of the first
                                val dash = 3.dp.pixels
                                drawCircle(mark.color, r, at, style = Stroke(2.dp.pixels, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))))
                                drawCircle(second, r, at, style = Stroke(2.dp.pixels, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash), dash)))
                            }
                        }
                        MarkStyle.TRIANGLE -> {
                            // A filled triangle that points down, with an edge in the panel colour so it stands out from the
                            // line and the marks under it; with two lines the right half in the second colour
                            val triangle = Path().apply { moveTo(at.x - r, at.y - r); lineTo(at.x + r, at.y - r); lineTo(at.x, at.y + r); close() }
                            drawPath(triangle, surface, style = Stroke(2.dp.pixels))
                            drawPath(triangle, mark.color)
                            second?.let { drawPath(Path().apply { moveTo(at.x, at.y - r); lineTo(at.x + r, at.y - r); lineTo(at.x, at.y + r); close() }, it) }
                        }
                        MarkStyle.DIAMOND -> drawPath(
                            Path().apply {
                                moveTo(at.x, at.y - r)
                                lineTo(at.x + r, at.y)
                                lineTo(at.x, at.y + r)
                                lineTo(at.x - r, at.y)
                                close()
                            },
                            mark.color
                        )
                    }
                }
            }
            vLines.filter { it.number.isNotEmpty() }.forEach { line ->
                text.draw(context, line.number, canvasX(line.x), layerBounds.top + BADGE_RADIUS.pixels)
            }
            if (labelsOutside) drawOutsideLabels()
            // A short label at the top of a line, right of it
            vLines.filter { !labelsOutside && it.label.isNotEmpty() }.forEach { line ->
                val x = canvasX(line.x) + 2.dp.pixels
                val label = smallText(line.color)
                val width = label.getWidth(context, line.label)
                val left = x.coerceAtMost((layerBounds.right - width).coerceAtLeast(layerBounds.left))
                label.draw(context, line.label, left, layerBounds.top, horizontalPosition = Position.Horizontal.End, verticalPosition = Position.Vertical.Bottom)
                line.tapId?.let { targets.items.add(Offset(left + width / 2, layerBounds.top + 6.dp.pixels) to it) }
            }
            // The label of a horizontal line at its right end, just above the line
            hLines.filter { !labelsOutside && it.label.isNotEmpty() }.forEach { line ->
                val label = smallText(line.color)
                val width = label.getWidth(context, line.label)
                val y = canvasY(line.y)
                val left = layerBounds.right - width
                label.draw(context, line.label, left, y - 1.dp.pixels, horizontalPosition = Position.Horizontal.End, verticalPosition = Position.Vertical.Top)
                line.tapId?.let { targets.items.add(Offset(left + width / 2, y - 6.dp.pixels) to it) }
            }
            marks.filter { it.text.isNotEmpty() }.forEach { mark ->
                val x = canvasX(mark.point.x)
                val gap = mark.size.pixels + 2.dp.pixels
                val y = canvasY(mark.point.y)
                val width = text.getWidth(context, mark.text)
                // Kept inside the plot, so a label at an edge is not cut off
                val left = (x - width / 2).coerceIn(layerBounds.left, (layerBounds.right - width).coerceAtLeast(layerBounds.left))
                text.draw(
                    context,
                    mark.text,
                    left,
                    if (mark.below) y + gap else y - gap,
                    horizontalPosition = Position.Horizontal.End,
                    verticalPosition = if (mark.below) Position.Vertical.Bottom else Position.Vertical.Top
                )
            }
        }
    }

    /**
     * The labels outside the plot: a vertical line's label in the band above the plot, centred on the line; a
     * horizontal line's label right of the plot, at its height. A tappable label is underlined. A label that would
     * hit the one before it moves on.
     */
    private fun CartesianDrawingContext.drawOutsideLabels() {
        val gap = OUTSIDE_GAP.pixels
        fun layout(text: String, color: Color, tappable: Boolean) =
            measurer.measure(text, smallStyle.copy(color = color.takeOrElse { smallStyle.color }, textDecoration = if (tappable) TextDecoration.Underline else null))
        with(mutableDrawScope) {
            val plotTop = canvasY(1f)
            var end = Float.NEGATIVE_INFINITY
            vLines.filter { it.label.isNotEmpty() }.sortedBy { it.x }.forEach { line ->
                val text = layout(line.label, line.color, line.tapId != null)
                val w = text.size.width.toFloat()
                val left = maxOf(canvasX(line.x) - w / 2, end + gap).coerceAtMost(layerBounds.right - w).coerceAtLeast(layerBounds.left)
                val top = (plotTop - gap - text.size.height).coerceAtLeast(layerBounds.top)
                drawText(text, topLeft = Offset(left, top))
                end = left + w
                line.tapId?.let { targets.items.add(Offset(left + w / 2, top + text.size.height / 2) to it) }
            }
            val left = canvasX(1f) + gap
            var bottom = Float.NEGATIVE_INFINITY
            hLines.filter { it.label.isNotEmpty() }.sortedBy { canvasY(it.y) }.forEach { line ->
                val text = layout(line.label, line.color, line.tapId != null)
                val h = text.size.height.toFloat()
                val top = maxOf(canvasY(line.y) - h / 2, bottom).coerceAtMost(layerBounds.bottom - h)
                drawText(text, topLeft = Offset(left, top))
                bottom = top + h
                line.tapId?.let { targets.items.add(Offset(left + text.size.width / 2, top + h / 2) to it) }
            }
        }
    }
}
