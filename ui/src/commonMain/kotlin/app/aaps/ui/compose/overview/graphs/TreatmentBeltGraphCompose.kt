package app.aaps.ui.compose.overview.graphs

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.HealthAndSafety
import androidx.compose.material.icons.filled.LocalBar
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.configuration.Constants
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TE
import app.aaps.core.data.model.endOf
import app.aaps.core.interfaces.overview.graph.TherapyEventGraphPoint
import app.aaps.core.interfaces.overview.graph.TherapyEventType
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalDateUtil
import app.aaps.core.ui.compose.lookColorOf
import app.aaps.core.ui.compose.icons.IcActivity
import app.aaps.core.ui.compose.icons.IcAnnouncement
import app.aaps.core.ui.compose.icons.IcCannulaChange
import app.aaps.core.ui.compose.icons.IcCgmInsert
import app.aaps.core.ui.compose.icons.IcClinicalNotes
import app.aaps.core.ui.compose.icons.IcNote
import app.aaps.core.ui.compose.icons.IcPluginInsulin
import app.aaps.core.ui.compose.icons.IcPumpBattery
import app.aaps.core.ui.compose.icons.IcQuestion
import app.aaps.core.ui.compose.navigation.ElementColors
import app.aaps.ui.compose.scenes.SceneIcons
import com.patrykandpatrick.vico.compose.cartesian.CartesianChartHost
import com.patrykandpatrick.vico.compose.cartesian.CartesianDrawingContext
import com.patrykandpatrick.vico.compose.cartesian.VicoScrollState
import com.patrykandpatrick.vico.compose.cartesian.VicoZoomState
import com.patrykandpatrick.vico.compose.cartesian.axis.HorizontalAxis
import com.patrykandpatrick.vico.compose.cartesian.axis.VerticalAxis
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianChartModelProducer
import com.patrykandpatrick.vico.compose.cartesian.data.CartesianLayerRangeProvider
import com.patrykandpatrick.vico.compose.cartesian.data.lineModel
import com.patrykandpatrick.vico.compose.cartesian.decoration.Decoration
import com.patrykandpatrick.vico.compose.cartesian.layer.LineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.layer.rememberLineCartesianLayer
import com.patrykandpatrick.vico.compose.cartesian.marker.CartesianMarkerController
import com.patrykandpatrick.vico.compose.cartesian.rememberCartesianChart
import com.patrykandpatrick.vico.compose.common.DrawingContext
import com.patrykandpatrick.vico.compose.common.Fill
import com.patrykandpatrick.vico.compose.common.Position
import com.patrykandpatrick.vico.compose.common.component.Component
import com.patrykandpatrick.vico.compose.common.component.TextComponent
import com.patrykandpatrick.vico.compose.common.component.rememberTextComponent
import com.patrykandpatrick.vico.compose.common.data.ExtraStore
import kotlinx.coroutines.delay

/** How near to an icon a tap has to be to show that icon's event: half the icon and a little more. */
private val BELT_ICON_TAP_RADIUS = 12.dp


/**
 * The COB failover stretches of a model, for [CobFailoverDots]. Carried in the model, so the dots always
 * belongs to the model that is on screen, never a newer one that Vico has not applied yet.
 */
private val COB_FAILOVER_KEY = ExtraStore.Key<List<ClosedFloatingPointRange<Double>>>()

/** The events of a model that have one moment, no duration, for [BeltIcons]. */
private val BELT_ICONS_KEY = ExtraStore.Key<List<BeltIconItem>>()

/** One event with one moment on the belt: where it is, in which row ([y], see [beltIconRow]) and how it is drawn, see [beltIcon] and [beltColor]. */
private data class BeltIconItem(val x: Double, val y: Double, val icon: ImageVector, val color: Color)

/** How a duration bar is drawn: its end icon in full [color], its line in [lineColor], see [beltBarLineColor]. */
private data class BeltBarStyle(val icon: ImageVector, val color: Color, val lineColor: Color)

/** Size of an event icon on the belt. */
private val BELT_ICON_SIZE = 16.dp

/** Size of the number on an icon that stands for more events. */
private val BELT_ICON_COUNT_FONT_SIZE = 10.sp

/**
 * Treatment Belt Graph — thin graph above BG graph showing:
 * - Running mode background colors (colored rectangles per mode segment)
 * - Therapy event icons (Announcement, Exercise, notes, etc.)
 * - COB failover: small dots along the bottom where carbs absorption was guessed, see [CobFailoverDots]
 *
 * An event that carries a glucose value (a meter value, a BG check) is NOT here: it is drawn inside
 * the BG graph at its own value, where it can be compared with the sensor curve. Such an event
 * without a value — not something the careportal can create — is then not drawn at all.
 *
 * What an icon or a colour means is shown in the inspect pill, see [GraphInspectState.beltController]:
 * press and hold as on every graph, or tap. The pill is drawn over the belt and goes away by itself.
 *
 * Architecture:
 * - Fixed Y range (0.0 to 1.0), with two rows for events: [BELT_ROW_HIGH] and [BELT_ROW_LOW]
 * - Running mode segments: 2-point area-fill series per segment (Y=1.0, full height)
 * - Therapy events with one moment: icons drawn by [BeltIcons], which joins icons that would overlap,
 *   in the row away from a bar that runs at their time, see [beltIconRow]
 * - Duration events: 2-point line series per event, high, or low when close to the bar before, see [beltBarRows]
 * - No axis labels (clean belt appearance)
 * - Same 3 pillars as other graphs: fixed X range, getXStep = { _, _, _ -> 1.0 }, normalizer line
 *
 * Dynamic series order (must match lines list):
 *   1. Running mode segments (0..N, each = 2-point at Y=1.0 with area fill)
 *   2. Duration bars (0..M, each = 2-point at the Y of its row), each in the colour and icon of its event
 *   3. Normalizer (always last)
 */
@Composable
fun TreatmentBeltGraphCompose(
    viewModel: GraphViewModel,
    scrollState: VicoScrollState,
    zoomState: VicoZoomState,
    derivedTimeRange: Pair<Long, Long>?,
    nowTimestamp: Long,
    /** The line at the inspected time, and a hold or a tap on the belt shows the pill. Null turns both off. */
    inspect: GraphInspectState? = null,
    /**
     * The visible x window of this graph, in minutes from the start of the axis. The belt follows the
     * scroll and zoom of BG and is always shown, so the BG graph takes its own window from here: a
     * decoration on BG's own chart broke its pinch-zoom.
     */
    onVisibleRangeChanged: ((Pair<Double, Double>?) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val dateUtil = LocalDateUtil.current
    // Collect flows independently
    val runningModeData by viewModel.runningModeGraphFlow.collectAsStateWithLifecycle()
    val treatmentGraphData by viewModel.treatmentGraphFlow.collectAsStateWithLifecycle()
    val cobData by viewModel.cobGraphFlow.collectAsStateWithLifecycle()

    val hasRealTimeRange = derivedTimeRange != null
    val (minTimestamp, maxTimestamp) = derivedTimeRange ?: run {
        val now = dateUtil.now()
        val dayAgo = now - Constants.GRAPH_TIME_RANGE_HOURS * 60 * 60 * 1000L
        dayAgo to now
    }

    val modelProducer = remember { CartesianChartModelProducer() }

    // Each event in the colour of its kind, see beltColor. Grey only for a number that stands for mixed kinds
    val elementColors = AapsTheme.elementColors
    val mixedCountColor = MaterialTheme.colorScheme.onSurfaceVariant

    // The icons of the events on the belt now. A scene or a rule can give an event any scene icon.
    val dataVectorsState = remember { mutableStateOf<List<ImageVector>>(emptyList()) }
    // One painter for each type icon, and for each icon of the current events
    val beltPainters = (BELT_ICON_VECTORS + dataVectorsState.value).distinct()
        .associateWith { vector -> key(vector) { rememberVectorPainter(vector) } }

    val minX = 0.0
    val maxX = remember(minTimestamp, maxTimestamp) {
        timestampToX(maxTimestamp, minTimestamp)
    }

    val stableTimeRange = remember(minTimestamp / 60000, maxTimestamp / 60000) {
        minTimestamp to maxTimestamp
    }

    // Cache last non-empty treatment data to survive reset() cycles
    val lastTreatmentData = remember { mutableStateOf(treatmentGraphData) }
    if (treatmentGraphData.therapyEvents.isNotEmpty()) {
        lastTreatmentData.value = treatmentGraphData
    }

    // Track which series are present (for dynamic line matching)
    val renderedModeSegmentsState = remember { mutableStateOf<List<Triple<Double, Double, RM.Mode>>>(emptyList()) }
    val modeSegmentCountState = remember { mutableIntStateOf(0) }
    val durationBarStylesState = remember { mutableStateOf<List<BeltBarStyle>>(emptyList()) }

    // Cache last non-empty running mode data to survive reset() cycles
    val lastRunningModeData = remember { mutableStateOf(runningModeData) }
    if (runningModeData.segments.isNotEmpty()) {
        lastRunningModeData.value = runningModeData
    }

    LaunchedEffect(runningModeData, treatmentGraphData, cobData, stableTimeRange, elementColors) {
        // Don't skip when hasRealTimeRange is false — always populate model to avoid flicker.
        // Use fallback time range so the chart skeleton (axes/border) always renders.
        if (!hasRealTimeRange && lastRunningModeData.value.segments.isEmpty() && lastTreatmentData.value.therapyEvents.isEmpty()) {
            // No data at all — just populate normalizer so chart renders
            modelProducer.runTransaction {
                lineModel { series(x = normalizerX(maxX), y = NORMALIZER_Y) }
            }
            modeSegmentCountState.intValue = 0
            durationBarStylesState.value = emptyList()
            return@LaunchedEffect
        }

        val activeRunningModeData = lastRunningModeData.value
        val segments = activeRunningModeData.segments
        val activeTreatmentData = lastTreatmentData.value
        // Meter values and BG checks live in the BG graph now, at their own glucose value
        val therapyEvents = activeTreatmentData.therapyEvents.filter { it.isOnBelt() }

        // Prepare running mode segment series data (all modes get a color)
        val rawModeSegments = segments.mapNotNull { segment ->
            val startX = timestampToX(segment.startTime, minTimestamp)
            val endX = timestampToX(segment.endTime, minTimestamp)
            if (endX < minX || startX > maxX) return@mapNotNull null
            val clampedStart = startX.coerceIn(minX, maxX)
            val clampedEnd = endX.coerceIn(minX, maxX)
            if (clampedEnd - clampedStart < 0.5) return@mapNotNull null
            Triple(clampedStart, clampedEnd, segment.mode)
        }

        // Worker provides full coverage (including initial mode from DB query at fromTime).
        // No gap-filling needed here.
        val modeSegmentSeries = rawModeSegments

        // Duration events — each gets its own 2-point series, with the style of its event
        val durationBars = therapyEvents
            .filter { it.isBeltBar() }
            .mapNotNull { event ->
                val startX = timestampToX(event.timestamp, minTimestamp)
                val endX = timestampToX(endOf(event.timestamp, event.duration), minTimestamp)
                if (endX < minX || startX > maxX) return@mapNotNull null
                val cStart = startX.coerceIn(minX, maxX)
                val cEnd = endX.coerceIn(minX, maxX)
                if (cEnd - cStart < 0.5) return@mapNotNull null
                (cStart..cEnd) to BeltBarStyle(event.beltIcon(), event.beltColor(elementColors), event.beltBarLineColor(elementColors))
            }
            .sortedBy { it.first.start }
        val barRanges = durationBars.map { it.first }
        val barRows = beltBarRows(barRanges)
        val durationBarSeries = durationBars.mapIndexed { i, (range, style) -> Triple(range, barRows[i], style) }

        // Events with one moment, drawn by BeltIcons
        val iconEvents = therapyEvents
            .filter { !it.isBeltBar() }
            .map { event ->
                val x = timestampToX(event.timestamp, minTimestamp)
                BeltIconItem(x, beltIconRow(x, barRanges, barRows), event.beltIcon(), event.beltColor(elementColors))
            }
            .filter { it.x in minX..maxX }
            .sortedBy { it.x }

        // Stretches where carbs absorption fell back to the minimum rate
        val failoverStretches = cobFailoverStretches(cobData.failOverPoints.map { it.timestamp }, minTimestamp)

        modelProducer.runTransaction {
            lineModel {
                // 1. Running mode segments — colored background rectangles
                for ((start, end, _) in modeSegmentSeries) {
                    series(x = listOf(start, end), y = listOf(1.0, 1.0))
                }

                // 2. Duration events — one series per event, in its row
                for ((range, row, _) in durationBarSeries) {
                    series(x = listOf(range.start, range.endInclusive), y = listOf(row, row))
                }

                // 3. Normalizer (always last)
                series(x = normalizerX(maxX), y = NORMALIZER_Y)
            }
            extras {
                it[COB_FAILOVER_KEY] = failoverStretches
                it[BELT_ICONS_KEY] = iconEvents
            }
        }

        // Update state after transaction
        renderedModeSegmentsState.value = modeSegmentSeries
        modeSegmentCountState.intValue = modeSegmentSeries.size
        // The painters first, so the bar lines below always find theirs
        dataVectorsState.value = (iconEvents.map { it.icon } + durationBarSeries.map { it.third.icon }).distinct()
        durationBarStylesState.value = durationBarSeries.map { it.third }
    }

    // =========================================================================
    // Line styles
    // =========================================================================

    // Use the rendered segments (with gap fills) for building lines — must match series order
    val renderedModeSegments by renderedModeSegmentsState

    // Normalizer line
    val normalizerLine = remember { createNormalizerLine() }

    // Build lines list dynamically — MUST match series order from LaunchedEffect
    val modeSegmentCount by modeSegmentCountState
    val durationBarStyles by durationBarStylesState

    val lines = remember(modeSegmentCount, renderedModeSegments, durationBarStyles, beltPainters, elementColors, normalizerLine) {
        // One line style per look of a bar, with its icon at the endpoints
        val barLines = durationBarStyles.distinct().associateWith { style ->
            LineCartesianLayer.Line(
                fill = LineCartesianLayer.LineFill.single(Fill(style.lineColor)),
                areaFill = null,
                pointProvider = LineCartesianLayer.PointProvider.single(
                    LineCartesianLayer.Point(
                        component = PainterComponent(beltPainters.getValue(style.icon), tint = style.color),
                        size = 14.dp
                    )
                )
            )
        }
        buildList {
            // 1. Running mode segment lines (area fill) — from rendered segments (includes gap fills)
            for ((_, _, mode) in renderedModeSegments) {
                add(createModeSegmentLine(mode.beltColor(elementColors)))
            }
            // 2. Duration bars
            for (style in durationBarStyles) add(barLines.getValue(style))
            // 3. Normalizer (always last)
            add(normalizerLine)
        }
    }

    // Time formatter and axis config — same as other graphs for alignment
    val bgReadings by viewModel.bgReadingsFlow.collectAsStateWithLifecycle()
    val timeFormatter = rememberTimeFormatter(minTimestamp)
    val bottomAxisItemPlacer = rememberBottomAxisItemPlacer(minTimestamp)

    // Press and hold, or a tap, shows the inspect pill. The marker draws nothing, it only hands the
    // time under the finger to the shared inspect state.
    val inspectMarker = remember(inspect) { inspect?.let { SilentInspectMarker } }
    val defaultMarkerController = CartesianMarkerController.rememberShowOnPress()
    val iconRadiusPx = with(LocalDensity.current) { BELT_ICON_TAP_RADIUS.toPx() }
    val beltController = remember(inspect, iconRadiusPx) { inspect?.beltController(iconRadiusPx) }
    val markerController = beltController ?: defaultMarkerController

    // Now line decoration
    val nowLineColor = MaterialTheme.colorScheme.onSurface
    val nowLine = rememberNowLine(minTimestamp, nowTimestamp, nowLineColor)
    val inspectLine = rememberInspectLine(inspect)
    val clockChanges = rememberClockChangeDecoration(minTimestamp, maxTimestamp, bgReadings)
    // The reporter writes into a StateFlow on every draw pass, see VisibleRangeHolder. The delay limits
    // the updates to 20 per second during a scroll or a zoom.
    val visibleRangeHolder = remember { VisibleRangeHolder() }
    val visibleRangeReporter = rememberVisibleRangeReporter(visibleRangeHolder)
    val currentOnVisibleRangeChanged by rememberUpdatedState(onVisibleRangeChanged)
    LaunchedEffect(visibleRangeHolder) {
        visibleRangeHolder.value.collect {
            currentOnVisibleRangeChanged?.invoke(it)
            delay(50)
        }
    }
    val carbsColor = elementColors.carbs
    // In the carbs colour of the second tier, like the basal on BG
    val cobFailoverDots = remember(carbsColor) { CobFailoverDots(carbsColor.copy(alpha = SECOND_TIER_ALPHA)) }
    val beltIcons = remember(beltPainters, mixedCountColor) { BeltIcons(beltPainters, mixedCountColor) }
    val beltDecorations = remember(cobFailoverDots, beltIcons, nowLine, visibleRangeReporter, clockChanges, inspectLine) {
        listOfNotNull(cobFailoverDots, beltIcons, nowLine, visibleRangeReporter, clockChanges, inspectLine)
    }

    val rangeProvider = remember(maxX) {
        CartesianLayerRangeProvider.fixed(minX = 0.0, maxX = maxX, minY = 0.0, maxY = 1.0)
    }

    CartesianChartHost(
        chart = rememberCartesianChart(
            rememberLineCartesianLayer(
                lineProvider = LineCartesianLayer.LineProvider.series(lines),
                rangeProvider = rangeProvider
            ),
            marker = inspectMarker,
            markerVisibilityListener = inspect?.visibilityListener,
            markerController = markerController,
            decorations = beltDecorations,
            startAxis = VerticalAxis.rememberStart(
                label = rememberTextComponent(
                    style = TextStyle(color = Color.Transparent),
                    minWidth = TextComponent.MinWidth.fixed(30.dp)
                ),
                // No tick, as on the graphs: then all the left axes have the same width and the hour lines line up
                tick = null,
                itemPlacer = remember { VerticalAxis.ItemPlacer.count({ 2 }) },
                // No frame and no axis lines: the belt is a strip of icons and mode colours
                line = null,
                guideline = null
            ),
            bottomAxis = HorizontalAxis.rememberBottom(
                valueFormatter = timeFormatter,
                itemPlacer = bottomAxisItemPlacer,
                label = null,
                tick = null,
                line = null,
                // The hour lines, dotted as on the BG graph, so they run on into it
                guideline = rememberGridLine()
            ),
            getXStep = { _, _, _ -> 1.0 }
        ),
        modelProducer = modelProducer,
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp),
        scrollState = scrollState,
        zoomState = zoomState
    )
}

/**
 * Creates an invisible line with a light area fill for a running mode segment: light, so a long
 * stretch in one mode does not outweigh the BG graph below. The inspect pill shows the full colour.
 * The line sits at Y=1.0 with area fill extending to Y=0 (full chart height).
 */
private fun createModeSegmentLine(color: Color): LineCartesianLayer.Line =
    LineCartesianLayer.Line(
        fill = LineCartesianLayer.LineFill.single(Fill(Color.Transparent)),
        areaFill = if (color == Color.Transparent) null
        else LineCartesianLayer.AreaFill.single(Fill(color.copy(alpha = 0.15f)))
    )

/**
 * Whether the belt draws this event. One with a glucose value (a meter value, a BG check) is drawn
 * in the BG graph at that value instead. One a scene or rule hid is not drawn; it is still stored and
 * still in Nightscout, and only the belt leaves it out, so it never hides anything else.
 */
internal fun TherapyEventGraphPoint.isOnBelt(): Boolean =
    eventType != TherapyEventType.MBG && eventType != TherapyEventType.FINGER_STICK && look?.hidden != true

/**
 * Whether the belt draws this event as a bar from its start to its end: an exercise or a general event
 * with a duration. Every other event on the belt is an icon at its start, see [BeltIcons].
 */
internal fun TherapyEventGraphPoint.isBeltBar(): Boolean =
    duration > 0 && (eventType == TherapyEventType.EXERCISE || eventType == TherapyEventType.GENERAL_WITH_DURATION)

/** The upper row of the belt (y of the chart): a bar here has its end icons at the top. */
internal const val BELT_ROW_HIGH = 1.0

/** The lower row of the belt, in the middle, where an icon with one moment is drawn when no bar is in its way. */
internal const val BELT_ROW_LOW = 0.5

/**
 * How near (x, minutes) a bar may start to the end of the bar before it and still stay in the same row.
 * Nearer, it takes the other row, so the end icon of the one and the start icon of the next do not meet.
 * shortcut: a fixed time, not the icon width at the current zoom; zoomed far out, icons of bars just over 60 min apart can still touch.
 */
private const val BELT_BAR_CLOSE_X = 60.0

/**
 * The row of each of the [bars] (x ranges, sorted by start): [BELT_ROW_HIGH], or the other row of the
 * bar before when it starts within [BELT_BAR_CLOSE_X] of that bar's end, or while it still runs. Only
 * one scene runs at a time, so a scene that follows another one goes one row lower.
 */
internal fun beltBarRows(bars: List<ClosedFloatingPointRange<Double>>): List<Double> {
    val rows = mutableListOf<Double>()
    for ((i, bar) in bars.withIndex()) {
        val close = i > 0 && bar.start - bars[i - 1].endInclusive < BELT_BAR_CLOSE_X
        rows += if (close && rows[i - 1] == BELT_ROW_HIGH) BELT_ROW_LOW else BELT_ROW_HIGH
    }
    return rows
}

/**
 * The row of an icon at [x]: the other row than a bar that runs at that time, so above a low bar and
 * below a high one. Without a bar, [BELT_ROW_LOW], where the icons always were.
 */
internal fun beltIconRow(x: Double, bars: List<ClosedFloatingPointRange<Double>>, barRows: List<Double>): Double =
    if (bars.indices.any { x in bars[it] && barRows[it] == BELT_ROW_LOW }) BELT_ROW_HIGH else BELT_ROW_LOW

/** The belt's icon for an event, also used in the inspect pill. */
internal fun TE.Type.beltIcon(): ImageVector = when (this) {
    TE.Type.ANNOUNCEMENT        -> IcAnnouncement
    TE.Type.EXERCISE            -> IcActivity
    TE.Type.QUESTION            -> IcQuestion
    TE.Type.SICKNESS,
    TE.Type.STRESS,
    TE.Type.PRE_PERIOD,
    TE.Type.CORTISONE           -> Icons.Default.HealthAndSafety
    TE.Type.FEELING_LOW,
    TE.Type.FEELING_HIGH        -> Icons.Default.Psychology
    TE.Type.FALLING_ASLEEP,
    TE.Type.WAKING_UP           -> Icons.Default.Bedtime
    TE.Type.ALCOHOL             -> Icons.Default.LocalBar
    TE.Type.CANNULA_CHANGE      -> IcCannulaChange
    TE.Type.SENSOR_CHANGE,
    TE.Type.SENSOR_STARTED,
    TE.Type.SENSOR_STOPPED      -> IcCgmInsert
    TE.Type.PUMP_BATTERY_CHANGE -> IcPumpBattery
    TE.Type.INSULIN_CHANGE      -> IcPluginInsulin
    TE.Type.SETTINGS_EXPORT     -> IcClinicalNotes
    else                        -> IcNote
}

/** The belt's colour for an event, also used in the inspect pill. */
internal fun TE.Type.beltColor(colors: ElementColors): Color = when (this) {
    TE.Type.ANNOUNCEMENT        -> colors.announcement
    TE.Type.EXERCISE            -> colors.exercise
    TE.Type.QUESTION            -> colors.question
    TE.Type.SICKNESS,
    TE.Type.STRESS,
    TE.Type.PRE_PERIOD,
    TE.Type.CORTISONE           -> colors.health
    TE.Type.FEELING_LOW,
    TE.Type.FEELING_HIGH        -> colors.feeling
    TE.Type.FALLING_ASLEEP,
    TE.Type.WAKING_UP           -> colors.sleep
    TE.Type.ALCOHOL             -> colors.alcohol
    TE.Type.CANNULA_CHANGE,
    TE.Type.SENSOR_CHANGE,
    TE.Type.SENSOR_STARTED,
    TE.Type.SENSOR_STOPPED,
    TE.Type.PUMP_BATTERY_CHANGE,
    TE.Type.INSULIN_CHANGE      -> colors.deviceMaintenance
    TE.Type.SETTINGS_EXPORT     -> colors.settingsExport
    else                        -> colors.note
}

/**
 * The belt's icon for this event, also used in the inspect pill: the scene icon of its look when the
 * key is known, else the icon of its type.
 */
internal fun TherapyEventGraphPoint.beltIcon(): ImageVector = look?.icon?.let { SceneIcons.fromKeyOrNull(it)?.icon } ?: type.beltIcon()

/** The belt's colour for this event, also used in the inspect pill: the colour of its look, else the colour of its type. */
internal fun TherapyEventGraphPoint.beltColor(colors: ElementColors): Color = lookColorOf(look?.color) ?: type.beltColor(colors)

/** The colour of the line of this event's duration bar: [beltColor] at the opacity of its look. The end icon stays full colour. */
internal fun TherapyEventGraphPoint.beltBarLineColor(colors: ElementColors): Color {
    val color = beltColor(colors)
    val opacity = look?.opacity ?: 100
    return if (opacity >= 100) color else color.copy(alpha = color.alpha * opacity.coerceAtLeast(0) / 100f)
}

/** Every icon the type [beltIcon] can give, once each, so the belt can make a painter for each one up front. */
private val BELT_ICON_VECTORS: List<ImageVector> by lazy { TE.Type.entries.map { it.beltIcon() }.distinct() }

/**
 * The colour of the number on an icon that stands for more events: their colour when they all have
 * the same one, else [mixed], so a grey number says the icon hides events of other kinds.
 */
internal fun beltCountColor(colors: List<Color>, mixed: Color): Color = colors.distinct().singleOrNull() ?: mixed

/** The belt's colour for a running mode, also used in the inspect pill. Closed loop is not coloured. */
internal fun RM.Mode.beltColor(colors: ElementColors): Color = when (this) {
    RM.Mode.CLOSED_LOOP       -> Color.Transparent
    RM.Mode.RESUME            -> Color.Transparent
    RM.Mode.OPEN_LOOP         -> colors.loopOpened
    RM.Mode.CLOSED_LOOP_LGS   -> colors.loopLgs
    RM.Mode.DISABLED_LOOP     -> colors.loopDisabled
    RM.Mode.SUPER_BOLUS       -> colors.loopSuperBolus
    RM.Mode.DISCONNECTED_PUMP -> colors.loopDisconnected
    RM.Mode.SUSPENDED_BY_PUMP,
    RM.Mode.SUSPENDED_BY_USER,
    RM.Mode.SUSPENDED_BY_DST  -> colors.loopSuspended
}

/**
 * Custom Vico Component that renders a Compose [Painter] (e.g., VectorPainter from ImageVector).
 * Used for therapy event icon markers in the belt graph.
 *
 * Vico's [DrawingContext] provides [DrawingContext.mutableDrawScope] which is a full [DrawScope],
 * allowing standard Compose drawing operations including [Painter.draw].
 */
internal class PainterComponent(
    private val painter: Painter,
    private val tint: Color? = null
) : Component {

    override fun draw(context: DrawingContext, left: Float, top: Float, right: Float, bottom: Float) {
        val width = right - left
        val height = bottom - top
        if (width <= 0f || height <= 0f) return
        with(context) {
            with(mutableDrawScope) {
                size = Size(width, height)
                translate(left, top) {
                    with(painter) {
                        draw(
                            size = Size(width, height),
                            colorFilter = tint?.let { ColorFilter.tint(it) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * A row of small dots in the carbs colour along the bottom of the belt, for each stretch in which
 * carbs absorption fell back to the minimum rate ("guessed" absorption). Dots, because the COB graph
 * marked guessed absorption with dots for years. A thin solid bar was not clear at first sight:
 * it looked like the edge of the belt. The belt is always shown, so this is seen without a COB graph.
 * On the belt, not on the bottom edge of BG, where it covered the SMBs.
 *
 * The dots keep the same space at every zoom, see [cobFailoverDotXs]. Drawn under the layers, so an
 * event icon stays on top of them. The running mode fills are light enough to let them show through.
 */
private class CobFailoverDots(private val color: Color) : Decoration {

    override fun drawUnderLayers(context: CartesianDrawingContext) {
        with(context) {
            if (ranges.xStep == 0.0) return
            val stretches = model.extraStore.getOrNull(COB_FAILOVER_KEY) ?: return
            if (stretches.isEmpty()) return
            fun canvasX(x: Double): Float =
                layerBounds.left + layerDimensions.startPadding +
                    layerDimensions.xSpacing * ((x - ranges.minX) / ranges.xStep).toFloat() - scroll
            // Smaller than the 6 dp dots of the old COB graph: the belt is thin and this is second tier
            val radius = AapsSpacing.small.pixels / 2
            val pitch = AapsSpacing.medium.pixels
            // Standing on the bottom edge, and no dot sticks out of the layer at the sides
            val y = layerBounds.bottom - radius
            with(mutableDrawScope) {
                for (stretch in stretches) {
                    val xs = cobFailoverDotXs(
                        start = canvasX(stretch.start),
                        end = canvasX(stretch.endInclusive),
                        pitch = pitch,
                        visibleLeft = layerBounds.left + radius,
                        visibleRight = layerBounds.right - radius
                    )
                    for (x in xs) drawCircle(color = color, radius = radius, center = Offset(x, y))
                }
            }
        }
    }
}

/**
 * Which of the [events] (x, sorted by x) are drawn, as (index of the event drawn, how many events it
 * stands for). An event closer than [iconWidthPx] to the one drawn before it would overlap it, so it
 * joins that one. [pxPerX] turns x into pixels at the current zoom, so zooming in pulls them apart.
 */
internal fun beltIconGroups(events: List<Double>, pxPerX: Float, iconWidthPx: Float): List<Pair<Int, Int>> {
    val groups = mutableListOf<Pair<Int, Int>>()
    for ((index, x) in events.withIndex()) {
        val last = groups.lastOrNull()
        if (last != null && (x - events[last.first]) * pxPerX < iconWidthPx) groups[groups.size - 1] = last.first to last.second + 1
        else groups += index to 1
    }
    return groups
}

/**
 * The icons of the events with one moment. Drawn here and not as Vico points, so icons that would
 * overlap at the current zoom become one icon with the number of events next to it. On top of each
 * other they read as a blob. Zooming in pulls them apart. A tap shows the event nearest to the
 * finger, see `beltTapTimestamp`. Each icon is in the colour of its event, see [beltColor]; the
 * number follows [beltCountColor].
 */
private class BeltIcons(
    private val painters: Map<ImageVector, Painter>,
    private val mixedCountColor: Color
) : Decoration {

    private val icons = mutableMapOf<Pair<ImageVector, Color>, PainterComponent>()
    private val countTexts = mutableMapOf<Color, TextComponent>()

    // Null for one frame at most: a model newer than the painters, see dataVectorsState
    private fun icon(item: BeltIconItem): PainterComponent? =
        icons[item.icon to item.color] ?: painters[item.icon]?.let { PainterComponent(it, tint = item.color) }?.also { icons[item.icon to item.color] = it }

    private fun countText(color: Color): TextComponent =
        countTexts.getOrPut(color) { TextComponent(textStyle = TextStyle(color = color, fontSize = BELT_ICON_COUNT_FONT_SIZE)) }

    override fun drawOverLayers(context: CartesianDrawingContext) {
        with(context) {
            if (ranges.xStep == 0.0) return
            val events = model.extraStore.getOrNull(BELT_ICONS_KEY) ?: return
            if (events.isEmpty()) return
            val pxPerX = (layerDimensions.xSpacing / ranges.xStep).toFloat()
            val size = BELT_ICON_SIZE.pixels
            // Each row on its own: an icon in the other row never overlaps, so it never joins
            for (rowEvents in events.groupBy { it.y }.values) drawRow(rowEvents, pxPerX, size)
        }
    }

    private fun CartesianDrawingContext.drawRow(events: List<BeltIconItem>, pxPerX: Float, size: Float) {
        val half = size / 2
        // The same y as a bar series at this row value
        val centerY = layerBounds.bottom - (layerBounds.bottom - layerBounds.top) * events.first().y.toFloat()
        for ((index, count) in beltIconGroups(events.map { it.x }, pxPerX, size)) {
            val item = events[index]
            val x = item.x
            val px = layerBounds.left + layerDimensions.startPadding + pxPerX * (x - ranges.minX).toFloat() - scroll
            // Only an icon fully inside the belt, so neither it nor its number reaches over the axis column
            if (px - half < layerBounds.left || px + half > layerBounds.right) continue
            icon(item)?.draw(this, px - half, centerY - half, px + half, centerY + half)
            if (count > 1) {
                val color = beltCountColor((index until index + count).map { events[it].color }, mixedCountColor)
                countText(color).draw(this, count.toString(), px + half, centerY - half, horizontalPosition = Position.Horizontal.End)
            }
        }
    }
}
