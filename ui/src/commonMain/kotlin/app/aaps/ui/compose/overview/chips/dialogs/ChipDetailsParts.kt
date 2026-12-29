package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import app.aaps.core.ui.compose.AapsTheme
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.overview.IsfStep
import app.aaps.core.ui.compose.icons.IcArrowFlat
import app.aaps.core.ui.compose.icons.IcArrowFortyfiveDown
import app.aaps.core.ui.compose.icons.IcArrowFortyfiveUp
import app.aaps.ui.compose.overview.chips.dialogs.ChipDetailsSource.Companion.round
import app.aaps.core.ui.compose.navigation.icon
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.stringResource
import kotlin.math.abs
import kotlin.time.TimeSource
import kotlinx.coroutines.delay
import app.aaps.ui.UiStrings

// Sizes of the drawn parts. The theme has no values for bars and charts.
private val BAR_HEIGHT = 12.dp
private val CHART_HEIGHT = 112.dp
private val BADGE_SIZE = 18.dp
private val SWATCH_SIZE = 10.dp
internal val CHART_STROKE = 2.dp
internal val CHART_DOT_RADIUS = 5.dp

// Width shares of a bar row: label | bar | value | share.
private const val LABEL_WEIGHT = 1.1f
private const val BAR_WEIGHT = 2.6f
private const val VALUE_WEIGHT = 1f
private const val SHARE_WEIGHT = 0.6f

/** A label with a time and minutes, e.g. "12:52 (5m)": wider than [LABEL_WEIGHT]. */
internal const val TIME_LABEL_WEIGHT = 1.6f

/** Label and value width of the numbered meal rows: a small number, a long value such as "39/80(10) g". */
internal const val MEAL_LABEL_WEIGHT = 0.5f
internal const val MEAL_VALUE_WEIGHT = 1.6f

/** Alpha and width of the line under an equation value. */
private const val UNDERLINE_ALPHA = 0.4f
private val UNDERLINE_WIDTH = 1.dp

/** Numbers of the same width, so the values of a sum line up. */
private const val TABULAR_FIGURES = "tnum"

/** How far the ISF text colour is mixed toward the text colour. */
private const val ISF_TEXT_MIX = 0.4f

/** Fill of a [SegmentStyle.LIGHT] part and of a [SegmentStyle.CUT] part. */
private const val LIGHT_FILL_ALPHA = 0.3f
private const val CUT_FILL_ALPHA = 0.1f

/** Fill and border of a [SegmentStyle.BLOCKED] bar: a faint red glow. */
private const val BLOCKED_FILL_ALPHA = 0.08f
private const val BLOCKED_BORDER_ALPHA = 0.5f

/** Maths operators of the equation rows. Symbols and maths function names, so nothing to translate. */
internal object Op {

    const val DIVIDE = "÷"
    const val TIMES = "×"
    const val PLUS = "+"
    const val MINUS = "−"
    const val EQUALS = "="
    const val OPEN = "("
    const val CLOSE = ")"
    const val COMMA = ","
    const val ARROW = "→"
    const val LESS = "<"
    const val GREATER = ">"
    const val LESS_EQUAL = "≤"
    const val SIX_TIMES_OPEN = "6 × ("
    const val MIN_OPEN = "min("
    const val AVG_OPEN = "avg("
    const val MAX_OPEN = "max("
    const val ONE_PLUS = "1 +"
    const val TIMES_2 = "× 2"
    const val TIMES_2_OPEN = "2 × ("
    const val TIMES_12 = "×12"
    const val APPROX = "≈"
    const val LN_OPEN = "ln("
    const val PLUS_ONE_CLOSE = "+ 1 )"
    const val GREATER_EQUAL = "≥"
    const val HALF_TIMES_OPEN = "½ × ("
    const val CARBS_DAMPING = "− 1 ) × 0.6 + 1"
}

/** How a top line is drawn. */
enum class LineEmphasis {

    /** Plain text. */
    NONE,

    /** The value the algorithm uses: a bit stronger. */
    VALUE,

    /** Variable ISF: stronger and italic. In the ISF dialog italic always means variable ISF. */
    VARIABLE,

    /** Average ISF: bold. In the ISF dialog bold always means average ISF. */
    AVERAGE
}

/** One line of the text at the top of a detail dialog. */
@Immutable
data class DialogLine(
    /** The whole line, already formatted with its unit, e.g. "Profile ISF: 6.0 mmol/L". */
    val text: String,
    /** How strong the line is drawn. */
    val emphasis: LineEmphasis = LineEmphasis.NONE,
    /** A short explanation, shown in a popup when the line is tapped. Empty: the line is not tappable. */
    val info: String = ""
)

/** The value of one horizontal bar. */
@Immutable
data class BarValue(
    /** The value at the right of the bar, formatted, with its unit where one is shown, e.g. "38.2 U". */
    val text: String,
    /** How much of the bar is filled, 0..1. */
    val fraction: Float,
    /** Optional second value at the far right, e.g. the weight "33%". Empty for none. */
    val share: String = ""
)

/** A label on a scale or on a chart axis. */
@Immutable
data class ScaleTick(
    /** Where the label sits, 0..1 along the scale or axis (0 = left or bottom). */
    val fraction: Float,
    /** The label, formatted, e.g. "1.00", "+2h". */
    val label: String
)

/** One point of a chart. Both values are fractions of the plot area, 0..1. */
@Immutable
data class ChartPoint(
    /** 0 = left edge, 1 = right edge. */
    val x: Float,
    /** 0 = bottom, 1 = top. */
    val y: Float
)

/**
 * How a part of a bar is drawn. The same look means the same thing in every dialog:
 * [SOLID] what is there or given, [LIGHT] what is needed, [CUT] the part a limit cut off, [BLOCKED] a
 * bar that is empty because the result was blocked.
 */
internal enum class SegmentStyle {

    /** A full fill: IOB, the SMB or the rate given. */
    SOLID,

    /** A light fill with a border: what is needed. */
    LIGHT,

    /** A dashed border with a very light fill and square ends: the part a limit cut off. */
    CUT,

    /** An empty bar with a faint red glow: blocked. */
    BLOCKED,

    /** A light fill with thin vertical lines and a thin border: carbs still to come (extended carbs). */
    EXTENDED,

    /** Diagonal stripes on a light fill with a border: a negative value (negative IOB, negative insulin needed). */
    NEGATIVE
}

/**
 * A coloured part of a bar track, from [start] to [end], both 0..1. Only used by the composables.
 * [outline] is the short form of [SegmentStyle.CUT]: insulin that was needed but is not given.
 */
internal data class TrackSegment(
    val start: Float,
    val end: Float,
    val color: Color,
    val outline: Boolean = false,
    val style: SegmentStyle = if (outline) SegmentStyle.CUT else SegmentStyle.SOLID,
    /** A solid part drawn as this many blocks with small gaps: the pump steps of an SMB. 0 = one block. */
    val steps: Int = 0,
    /** The value goes on past the end of the bar: a break mark ⫽ at the end. */
    val broken: Boolean = false
)

/**
 * The colour of a limit line or value (max basal, max SMB, max IOB, the lowest target): the text colour, dashed.
 * With [cut] (the limit really made the dose smaller) it is red, so the red says why the dose is smaller.
 */
@Composable
internal fun limitColor(cut: Boolean = false): Color = if (cut) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface

/** Alpha of SMB and basal in the detail dialogs: a little lighter than bolus, but stronger than the overview's 60 %. */
private const val DETAIL_DOSE_ALPHA = 0.8f

/** IOB: indigo, the same as the IOB lines of the overview. */
@Composable
internal fun iobColor(): Color = AapsTheme.generalColors.iobPrediction

/** A bolus (and the needed insulin before it is split): the strong insulin blue. */
@Composable
internal fun bolusColor(): Color = AapsTheme.elementColors.insulin

/** An SMB, as a bar or a mark. Text in the SMB colour uses [smbTextColor]. */
@Composable
internal fun smbColor(): Color = AapsTheme.elementColors.smb.copy(alpha = DETAIL_DOSE_ALPHA)

/** SMB text: the full colour, 80 % would be too weak to read. */
@Composable
internal fun smbTextColor(): Color = AapsTheme.elementColors.smb

/** Basal, as a bar or an area. Text in the basal colour uses [basalTextColor]. */
@Composable
internal fun basalColor(): Color = AapsTheme.elementColors.tempBasal.copy(alpha = DETAIL_DOSE_ALPHA)

/** Basal text: the full colour. */
@Composable
internal fun basalTextColor(): Color = AapsTheme.elementColors.tempBasal

/** Insulin that does not lead to the dose (a path not taken, a value not used): bars and text. */
@Composable
internal fun notUsedColor(): Color = AapsTheme.generalColors.insulinNotUsed

/** The clock sign in the texts of "lowest after start", e.g. "COB ⏱↓". Fonts draw it as a colour emoji or not at all, so it is drawn here. */
private const val CLOCK = "⏱"
private const val CLOCK_ID = "clock"
private val CLOCK_SPACE = Placeholder(0.9.em, 0.9.em, PlaceholderVerticalAlign.TextCenter)

/** [text] with room for a drawn clock at each [CLOCK]: show it with [clockContent]. */
internal fun withClock(text: String): AnnotatedString = buildAnnotatedString {
    text.split(CLOCK).forEachIndexed { i, part ->
        if (i > 0) appendInlineContent(CLOCK_ID, CLOCK)
        append(part)
    }
}

/** The drawn clock of [withClock], in the [color] of the text. */
internal fun clockContent(color: Color): Map<String, InlineTextContent> =
    mapOf(CLOCK_ID to InlineTextContent(CLOCK_SPACE) { Canvas(modifier = Modifier.fillMaxSize()) { drawClock(color, Offset.Zero, size) } })

/** The room of the clocks in [text], for a text that is measured for a canvas; draw them with [drawClock]. */
internal fun clockSpaces(text: String): List<AnnotatedString.Range<Placeholder>> =
    text.indices.filter { text.startsWith(CLOCK, it) }.map { AnnotatedString.Range(CLOCK_SPACE, it, it + CLOCK.length) }

/** A small clock: a ring with two hands. */
internal fun DrawScope.drawClock(color: Color, topLeft: Offset, size: Size) {
    val stroke = 1.dp.toPx()
    val r = size.minDimension / 2 - stroke / 2
    val c = Offset(topLeft.x + size.width / 2, topLeft.y + size.height / 2)
    drawCircle(color, r, c, style = Stroke(stroke))
    drawLine(color, c, Offset(c.x, c.y - r * 0.65f), stroke, StrokeCap.Round)
    drawLine(color, c, Offset(c.x + r * 0.5f, c.y), stroke, StrokeCap.Round)
}

/** The tone of a [DecisionLine]: red stop, green SMB given, blue any temp basal rate, purple the BG change used, grey nothing changes. */
enum class DecisionTone { STOP, GO, BASAL, DELTA, NEUTRAL }

/**
 * The line where the loop made its final decision: a line from one edge of the dialog to the other, with a box in
 * its middle: the [title] of the decision and, under it, [reason]. Red for a stop (no SMB, a zero temp), green for an
 * SMB given, blue for a temp basal rate, grey when nothing changes. Everything below it is drawn fainter: see
 * [AfterDecision].
 */
@Composable
internal fun DecisionLine(title: String, reason: String, tone: DecisionTone) {
    val color = when (tone) {
        DecisionTone.STOP    -> MaterialTheme.colorScheme.error
        DecisionTone.GO      -> AapsTheme.generalColors.graphBgInRange
        DecisionTone.BASAL   -> AapsTheme.elementColors.tempBasal
        DecisionTone.DELTA   -> AapsTheme.generalColors.bgDelta
        DecisionTone.NEUTRAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // Wider than the content: the line closes off the whole dialog
            .layout { measurable, constraints ->
                val extra = DIALOG_SIDE_PADDING.roundToPx()
                val wide = constraints.maxWidth + 2 * extra
                val placeable = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-extra, 0) }
            }
            .semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f), thickness = DECISION_LINE_THICKNESS, color = color)
        // The box: as wide as its text, at most a part of the line, so the line shows on both sides
        Column(
            modifier = Modifier
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints.copy(minWidth = 0, maxWidth = (constraints.maxWidth * DECISION_BOX_SHARE).toInt()))
                    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
                }
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .background(color.copy(alpha = GUARD_BOX_ALPHA))
                .border(DECISION_BOX_BORDER, color, MaterialTheme.shapes.small)
                .padding(horizontal = AapsSpacing.medium, vertical = AapsSpacing.small),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                when (tone) {
                    DecisionTone.STOP -> Icon(Icons.Default.Close, contentDescription = null, tint = color, modifier = Modifier.size(DECISION_ICON_SIZE))
                    DecisionTone.GO   -> Icon(Icons.Default.Check, contentDescription = null, tint = color, modifier = Modifier.size(DECISION_ICON_SIZE))
                    else              -> Unit
                }
                Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = color, textAlign = TextAlign.Center)
            }
            if (reason.isNotEmpty())
                Text(text = reason, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
        HorizontalDivider(modifier = Modifier.weight(1f), thickness = DECISION_LINE_THICKNESS, color = color)
    }
}

private val DECISION_LINE_THICKNESS = 3.dp
private val DECISION_BOX_BORDER = 1.5.dp
private val DECISION_ICON_SIZE = 18.dp

/** The box takes at most this share of the line, so a part of the line shows on both sides. */
private const val DECISION_BOX_SHARE = 0.75f

/** The side padding of a Material 3 AlertDialog: the decision line runs over it to the edges. */
private val DIALOG_SIDE_PADDING = 24.dp

/** What comes after the decision: still there, but fainter, because it did not change the result. */
@Composable
internal fun AfterDecision(faded: Boolean, content: @Composable ColumnScope.() -> Unit) =
    Column(
        modifier = Modifier.alpha(if (faded) AFTER_DECISION_ALPHA else 1f),
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge),
        content = content
    )

private const val AFTER_DECISION_ALPHA = 0.45f

/** A small on/off chip, e.g. "Full range": less room than a filter chip. */
@Composable
internal fun CompactToggle(text: String, selected: Boolean, onClick: () -> Unit) {
    val shape = MaterialTheme.shapes.small
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = if (selected) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .border(Dp.Hairline, MaterialTheme.colorScheme.outline, shape)
            .toggleable(value = selected, role = Role.Switch, onValueChange = { onClick() })
            .padding(horizontal = AapsSpacing.medium, vertical = AapsSpacing.extraSmall)
    )
}

/**
 * The frame every chip detail dialog shares: the look of `SmbInfoDialog`, the top text lines, a divider
 * and then [content]. With no [content] only the lines are shown.
 */
@Composable
internal fun ChipDetailsDialog(
    title: String,
    lines: List<DialogLine>,
    onDismiss: () -> Unit,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = title,
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge)
            ) {
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    lines.forEach { DialogLineText(it) }
                }
                if (content != null) {
                    HorizontalDivider()
                    content()
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(CoreUiStrings.ok))
            }
        }
    )
}

/**
 * The time of a loop run and the next one. [runAt] and [builtAt] in ms; [runText] e.g. "Loop run 11:36",
 * [nextAt] the clock time of the next run, e.g. "11:41". The loop runs when a new BG comes in, about every 5 min.
 */
@Immutable
data class LoopTimerState(val runAt: Long, val builtAt: Long, val runText: String, val nextAt: String)

/**
 * A thin bar from the last loop run to the next one, filled as time goes on. Only time: a neutral colour. Past
 * the expected run it gets a red edge and says how late it is (no new BG, no loop).
 */
@Composable
internal fun LoopTimer(timer: LoopTimerState) {
    val mark = remember(timer) { TimeSource.Monotonic.markNow() }
    var now by remember(timer) { mutableLongStateOf(timer.builtAt) }
    LaunchedEffect(timer) {
        while (true) {
            now = timer.builtAt + mark.elapsedNow().inWholeMilliseconds
            delay(LOOP_TIMER_TICK_MS)
        }
    }
    val elapsed = (now - timer.runAt).coerceAtLeast(0L)
    val late = elapsed > LOOP_INTERVAL_MS + LOOP_LATE_GRACE_MS
    val share = (elapsed.toFloat() / LOOP_INTERVAL_MS).coerceIn(0f, 1f)
    val fill = MaterialTheme.colorScheme.onSurfaceVariant
    val track = MaterialTheme.colorScheme.surfaceContainerLow
    val stop = MaterialTheme.colorScheme.error
    val minutesLeft = ((LOOP_INTERVAL_MS - elapsed + MINUTE_MS - 1) / MINUTE_MS).coerceAtLeast(0L).toInt()
    val next = when {
        late            -> stringResource(UiStrings.chip_details_loop_late, ((elapsed - LOOP_INTERVAL_MS) / MINUTE_MS).toInt())
        minutesLeft > 0 -> stringResource(UiStrings.chip_details_loop_next, timer.nextAt, minutesLeft)
        else            -> stringResource(UiStrings.chip_details_loop_due, timer.nextAt)
    }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraSmall)) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(LOOP_TIMER_HEIGHT)
                .clip(CircleShape)
                .background(track)
        ) {
            drawRect(fill, Offset.Zero, Size(size.width * share, size.height))
            if (late) drawRoundRect(stop, Offset.Zero, size, CornerRadius(size.height / 2), style = Stroke(LOOP_LATE_EDGE.toPx()))
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(timer.runText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(next, style = MaterialTheme.typography.labelSmall, color = if (late) stop else MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End)
        }
    }
}

/** The loop runs on each new BG: about every 5 min. A run is late after 1 min more. */
private const val MINUTE_MS = 60_000L
private const val LOOP_INTERVAL_MS = 5 * MINUTE_MS
private const val LOOP_LATE_GRACE_MS = MINUTE_MS
private const val LOOP_TIMER_TICK_MS = 5_000L
private val LOOP_TIMER_HEIGHT = 6.dp
private val LOOP_LATE_EDGE = 1.5.dp

/** A small popup that explains one value: [title], the [content] (equations, notes) and OK. */
@Composable
internal fun InfoDialog(title: String, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = withClock(title), inlineContent = clockContent(LocalContentColor.current), modifier = Modifier.semantics { heading() }) },
        // A long popup (charts) scrolls, so its end can be reached
        text = { Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AapsSpacing.large), content = content) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(CoreUiStrings.ok)) } }
    )
}

/**
 * One top line of a detail dialog, centred, drawn as strong as its [DialogLine.emphasis]. A line with an
 * [DialogLine.info] is underlined and opens it in a popup.
 */
@Composable
internal fun DialogLineText(line: DialogLine) {
    var open by remember { mutableStateOf(false) }
    val hasInfo = line.info.isNotEmpty()
    Text(
        text = line.text,
        textDecoration = if (hasInfo) TextDecoration.Underline else null,
        modifier = if (hasInfo) Modifier.clickable(role = Role.Button, onClick = { open = true }) else Modifier,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = when (line.emphasis) {
            LineEmphasis.NONE                         -> null
            LineEmphasis.VALUE, LineEmphasis.VARIABLE -> FontWeight.Medium
            LineEmphasis.AVERAGE                      -> FontWeight.Bold
        },
        fontStyle = if (line.emphasis == LineEmphasis.VARIABLE) FontStyle.Italic else null,
        color = if (line.emphasis == LineEmphasis.NONE) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        textAlign = TextAlign.Center
    )
    if (open) InfoDialog(line.text, onDismiss = { open = false }) { EquationNote(line.info) }
}

/**
 * The heading of a bar group or chart: [title] at the start, then [value] (bold) or [unit] (small) at the end.
 * With an [info] text the title is underlined and opens it in a popup; [onTitleClick] opens a popup of the caller.
 */
@Composable
internal fun SectionHeader(
    title: String,
    color: Color,
    value: String = "",
    unit: String = "",
    info: String = "",
    onTitleClick: (() -> Unit)? = null,
    struck: Boolean = false,
    /** The value right after the title, not at the end of the row. */
    valueAfterTitle: Boolean = false,
    /** A check mark (true) or a cross (false) before the title: the check of this part passed or not. */
    passed: Boolean? = null,
    /** With [passed]: a yellow mark instead, the check let only a part through. */
    partial: Boolean = false
) {
    var open by remember { mutableStateOf(false) }
    val hasInfo = info.isNotEmpty() || onTitleClick != null
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        passed?.let {
            PassMark(it, Modifier.align(Alignment.CenterVertically), partial = partial)
            Spacer(Modifier.width(AapsSpacing.small))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = color,
            textDecoration = when {
                struck && hasInfo -> TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough))
                struck            -> TextDecoration.LineThrough
                hasInfo           -> TextDecoration.Underline
                else              -> null
            },
            modifier = Modifier.weight(1f, fill = false).then(if (hasInfo) Modifier.clickable(role = Role.Button, onClick = { onTitleClick?.invoke() ?: run { open = true } }) else Modifier)
        )
        if (valueAfterTitle) Spacer(Modifier.width(AapsSpacing.medium)) else Spacer(Modifier.weight(1f))
        if (value.isNotEmpty()) {
            Text(text = value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = color)
        }
        if (valueAfterTitle) Spacer(Modifier.weight(1f))
        if (unit.isNotEmpty()) {
            Text(text = unit, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (open) InfoDialog(title, onDismiss = { open = false }) { EquationNote(info) }
}

/**
 * A small check mark (green, [passed]) or cross (red): before a title or a sum, whether its check passed. With
 * [partial] a yellow warning mark: the check let only a part through.
 */
@Composable
internal fun PassMark(passed: Boolean, modifier: Modifier = Modifier, partial: Boolean = false) {
    Icon(
        imageVector = when {
            partial -> Icons.Default.Warning
            passed  -> Icons.Default.Check
            else    -> Icons.Default.Close
        },
        contentDescription = stringResource(
            when {
                partial -> UiStrings.chip_details_check_partial
                passed  -> UiStrings.chip_details_check_passed
                else    -> UiStrings.chip_details_check_failed
            }
        ),
        tint = when {
            partial -> AapsTheme.generalColors.inProgress
            passed  -> AapsTheme.generalColors.bgInRange
            else    -> MaterialTheme.colorScheme.error
        },
        modifier = modifier.size(SMALL_ICON)
    )
}

/** The size of a small icon in a row of text: the check of a title, the used minutes. */
internal val SMALL_ICON = 16.dp

/**
 * One bar with its label at the start and its value at the end. [segments] are the coloured parts;
 * [markerFraction] draws a dashed line across the bar (e.g. max basal). With [numbered] the label
 * is drawn as a small round number (the meals of the COB dialog).
 */
@Composable
internal fun BarRow(
    label: String,
    value: String,
    segments: List<TrackSegment>,
    share: String = "",
    numbered: Boolean = false,
    markerFraction: Float? = null,
    markerColor: Color = Color.Unspecified,
    valueBold: Boolean = false,
    onLabelClick: (() -> Unit)? = null,
    onLabelClickLabel: String? = null,
    emphasis: Color? = null,
    struck: Boolean = false,
    valueStruck: Boolean = struck,
    valueColor: Color? = null,
    /** False: the marker line is solid. */
    markerDashed: Boolean = true,
    /** The width share of the label. Give all rows of one list the same, so their bars line up. */
    labelWeight: Float = LABEL_WEIGHT,
    /** The width share of the value, wider for long values such as "39/80(10) g". */
    valueWeight: Float = VALUE_WEIGHT,
    /** With [struck]: the text keeps the [emphasis] colour, only the line through it says it is not used. */
    keepColor: Boolean = false,
    /** The value the next step uses: a faint green box around it. */
    used: Boolean = false
) {
    // [emphasis]: label and value bold in this colour (the route the loop used); [struck]: grey and crossed out.
    // [valueStruck]: only the value crossed out (insulin that was not given)
    val textColor = if (struck && !keepColor) notUsedColor() else emphasis
    val strike = if (struck) TextDecoration.LineThrough else null
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
    ) {
        Box(modifier = Modifier.weight(labelWeight)) {
            if (numbered) NumberBadge(label)
            else Text(
                text = withClock(label),
                inlineContent = clockContent(textColor ?: MaterialTheme.colorScheme.onSurfaceVariant),
                style = MaterialTheme.typography.labelMedium,
                color = textColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = if (emphasis != null && !struck) FontWeight.Bold else null,
                maxLines = 1,
                // A label with a tap explains the bar: underlined, as the other tappable values
                textDecoration = TextDecoration.combine(listOfNotNull(TextDecoration.Underline.takeIf { onLabelClick != null }, strike)),
                modifier = if (onLabelClick != null) Modifier.clickable(role = Role.Button, onClickLabel = onLabelClickLabel, onClick = onLabelClick) else Modifier
            )
        }
        BarTrack(
            segments = segments,
            markerFraction = markerFraction.takeIf { markerDashed },
            markerColor = markerColor,
            moreMarkers = listOfNotNull(markerFraction?.takeIf { !markerDashed }?.let { BarMarker(it, markerColor, dashed = false) }),
            modifier = Modifier.weight(BAR_WEIGHT)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            color = valueColor ?: textColor ?: MaterialTheme.colorScheme.onSurface,
            fontWeight = if (valueBold || (emphasis != null && !struck)) FontWeight.Bold else null,
            textDecoration = if (valueStruck) TextDecoration.LineThrough else null,
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier
                .weight(valueWeight)
                .wrapContentWidth(Alignment.End)
                .usedBox(used)
        )
        if (share.isNotEmpty()) {
            Text(
                text = share,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.weight(SHARE_WEIGHT)
            )
        }
    }
}

/**
 * BG as a line in the layout of a [BarRow], drawn like the guard line, so it lines up with the bars of the same
 * [StackedBarRows]: the line with a dot at BG ([bg]; past the bar when above 1: an arrow at the end) and its value
 * above it, and under the line a lane in [color] from [zero] to [share] (20 % of BG). The limit line of the
 * [StackedBarRows] starts at the lane ([BG_SHARE_LIMIT_TOP]) and runs down into the next bar, with the limit under it.
 */
@Composable
internal fun BgShareRow(label: String, value: String, zero: Float, share: Float, bg: Float, color: Color, labelWeight: Float = LABEL_WEIGHT) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val track = MaterialTheme.colorScheme.outlineVariant
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = quiet, maxLines = 1, modifier = Modifier.weight(labelWeight))
        Canvas(modifier = Modifier.weight(BAR_WEIGHT).height(BG_SHARE_HEIGHT)) {
            fun x(f: Float) = (if (rtl) 1f - f.coerceIn(0f, 1f) else f.coerceIn(0f, 1f)) * size.width
            val lineY = BG_SHARE_LINE_Y.toPx()
            val laneY = BG_SHARE_LIMIT_TOP.toPx() + BG_SHARE_LANE.toPx() / 2
            // The line, as the guard line
            drawLine(track, Offset(x(0f), lineY), Offset(x(1f), lineY), CHART_STROKE.toPx())
            val r = CHART_DOT_RADIUS.toPx() * 0.8f
            val bx = x(bg)
            if (bg > 1f) {
                // BG is past the bar: an arrow at the end
                val head = BG_ARROW.toPx()
                val back = if (rtl) head else -head
                drawLine(ink, Offset(bx, lineY), Offset(bx + back, lineY - head / 2), CHART_STROKE.toPx())
                drawLine(ink, Offset(bx, lineY), Offset(bx + back, lineY + head / 2), CHART_STROKE.toPx())
            } else drawCircle(ink, r, Offset(bx, lineY))
            // BG above its dot, kept inside the bar
            val bgText = measurer.measure(value, style.copy(color = ink, fontWeight = FontWeight.Bold))
            val tx = (bx - bgText.size.width / 2f).coerceIn(0f, (size.width - bgText.size.width).coerceAtLeast(0f))
            drawText(bgText, topLeft = Offset(tx, lineY - r - bgText.size.height))
            // The 20 % lane under the line, from 0 to its end
            val h = BG_SHARE_LANE.toPx()
            val from = minOf(x(zero), x(share))
            drawRoundRect(color.copy(alpha = BG_SHARE_ALPHA), Offset(from, laneY - h / 2), Size(abs(x(share) - x(zero)), h), CornerRadius(h / 2))
            drawLine(quiet, Offset(x(zero), lineY), Offset(x(zero), laneY), CHART_STROKE.toPx() * ZERO_LINE_SHARE)
        }
        Spacer(Modifier.weight(VALUE_WEIGHT))
    }
}

/** Height, line, lane and arrow head of [BgShareRow]. The limit line of its [StackedBarRows] starts at [BG_SHARE_LIMIT_TOP]. */
private val BG_SHARE_HEIGHT = 46.dp
private val BG_SHARE_LINE_Y = 18.dp
internal val BG_SHARE_LIMIT_TOP = 26.dp
private val BG_SHARE_LANE = 6.dp
private const val BG_SHARE_ALPHA = 0.6f
private val BG_ARROW = 6.dp

/** A bar filled from the start to [BarValue.fraction] in [color]. */
@Composable
internal fun BarRow(
    label: String,
    bar: BarValue,
    color: Color,
    markerFraction: Float? = null,
    markerColor: Color = Color.Unspecified,
    onLabelClick: (() -> Unit)? = null,
    onLabelClickLabel: String? = null,
    style: SegmentStyle = SegmentStyle.SOLID
) =
    BarRow(
        label = label,
        value = bar.text,
        segments = listOf(TrackSegment(0f, bar.fraction, color, style = style)),
        share = bar.share,
        markerFraction = markerFraction,
        markerColor = markerColor,
        onLabelClick = onLabelClick,
        onLabelClickLabel = onLabelClickLabel
    )

/** The gap between the pump step blocks of an SMB bar. */
private val STEP_GAP = 1.5.dp

/** Where the break mark of a value past the bar sits, from the end, and the gap between its two cuts. */
private val BREAK_INSET = 10.dp
private val BREAK_GAP = 3.dp

/** A line across a bar track at [fraction], dashed (a limit or zero) or solid (a result). */
internal data class BarMarker(val fraction: Float, val color: Color, val dashed: Boolean = true)

/**
 * A rounded bar track with coloured [segments], an optional dashed [markerFraction] line and [moreMarkers].
 * Decorative: the values are text next to it.
 */
@Composable
internal fun BarTrack(
    segments: List<TrackSegment>,
    modifier: Modifier = Modifier,
    markerFraction: Float? = null,
    markerColor: Color = Color.Unspecified,
    moreMarkers: List<BarMarker> = emptyList()
) {
    val trackColor = MaterialTheme.colorScheme.surfaceContainerLow
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .clip(CircleShape)
            .background(trackColor)
    ) {
        segments.forEach { segment ->
            val start = segment.start.coerceIn(0f, 1f)
            val end = segment.end.coerceIn(0f, 1f)
            val left = size.width * minOf(start, end)
            val width = size.width * abs(end - start)
            // An empty part draws nothing: its border would show as a thin line (a stub)
            if (width < MIN_SEGMENT_PX) return@forEach
            val stroke = CHART_STROKE.toPx()
            // The border inside the part, so it is not cut by the edge of the track
            val inner = Offset(left + stroke / 2, stroke / 2)
            val innerSize = Size((width - stroke).coerceAtLeast(0f), size.height - stroke)
            // A part with a border that is too narrow for it: a flat fill only, else the border is all you see
            if (segment.style != SegmentStyle.SOLID && segment.style != SegmentStyle.BLOCKED && width < MIN_BORDER_WIDTH.toPx()) {
                drawRect(segment.color.copy(alpha = segment.color.alpha * NARROW_FILL_ALPHA), Offset(left, 0f), Size(width, size.height))
                return@forEach
            }
            /** The border of the part; round where the part touches a round end of the track, so it is not cut there. */
            fun border(width2: Float, effect: PathEffect? = null) {
                val half = width2 / 2
                val atStart = left <= EDGE_PX
                val atEnd = left + width >= size.width - EDGE_PX
                val round = CornerRadius(size.height / 2 - half)
                val startCorner = if (atStart) round else CornerRadius.Zero
                val endCorner = if (atEnd) round else CornerRadius.Zero
                val box = RoundRect(
                    left = left + half, top = half, right = left + width - half, bottom = size.height - half,
                    topLeftCornerRadius = startCorner, bottomLeftCornerRadius = startCorner, topRightCornerRadius = endCorner, bottomRightCornerRadius = endCorner
                )
                drawPath(Path().apply { addRoundRect(box) }, segment.color, style = Stroke(width2, pathEffect = effect))
            }
            when (segment.style) {
                SegmentStyle.SOLID   -> if (segment.steps <= 1) drawRect(segment.color, Offset(left, 0f), Size(width, size.height))
                else {
                    // One block per pump step, with a small gap between them
                    val gap = STEP_GAP.toPx().coerceAtMost(width / segment.steps / 2)
                    val block = (width - gap * (segment.steps - 1)) / segment.steps
                    repeat(segment.steps) { i -> drawRect(segment.color, Offset(left + i * (block + gap), 0f), Size(block, size.height)) }
                }
                SegmentStyle.LIGHT   -> {
                    drawRect(segment.color.copy(alpha = segment.color.alpha * LIGHT_FILL_ALPHA), Offset(left, 0f), Size(width, size.height))
                    border(stroke / 2)
                }
                SegmentStyle.CUT     -> {
                    drawRect(segment.color.copy(alpha = segment.color.alpha * CUT_FILL_ALPHA), Offset(left, 0f), Size(width, size.height))
                    border(stroke, dashEffect())
                }
                SegmentStyle.EXTENDED -> {
                    drawRect(segment.color.copy(alpha = segment.color.alpha * EXTENDED_FILL_ALPHA), Offset(left, 0f), Size(width, size.height))
                    clipRect(left, 0f, left + width, size.height) { drawVerticalLines(segment.color) }
                    border(stroke / 2)
                }
                SegmentStyle.NEGATIVE -> {
                    drawRect(segment.color.copy(alpha = segment.color.alpha * NEGATIVE_FILL_ALPHA), Offset(left, 0f), Size(width, size.height))
                    clipRect(left, 0f, left + width, size.height) { drawDiagonalStripes(segment.color) }
                    border(stroke / 2)
                }
                SegmentStyle.BLOCKED -> {
                    drawRect(segment.color.copy(alpha = BLOCKED_FILL_ALPHA), Offset(left, 0f), Size(width, size.height))
                    drawRoundRect(segment.color.copy(alpha = BLOCKED_BORDER_ALPHA), inner, innerSize, CornerRadius(size.height / 2), style = Stroke(stroke))
                }
            }
        }
        // A value past the end of the bar: two slanted cuts near its end
        segments.filter { it.broken }.forEach { segment ->
            val x = size.width * segment.end.coerceIn(0f, 1f) - BREAK_INSET.toPx()
            val slant = size.height / 3
            listOf(0f, BREAK_GAP.toPx()).forEach { dx ->
                drawLine(trackColor, Offset(x + dx - slant, size.height), Offset(x + dx + slant, 0f), CHART_STROKE.toPx() * 1.5f)
            }
        }
        (listOfNotNull(markerFraction?.let { BarMarker(it, markerColor) }) + moreMarkers).forEach { marker ->
            val x = size.width * marker.fraction.coerceIn(0f, 1f)
            drawLine(
                color = marker.color,
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = CHART_STROKE.toPx(),
                pathEffect = if (marker.dashed) dashEffect() else null
            )
        }
    }
}

/** A bar part narrower than this (in px) is not drawn. */
private const val MIN_SEGMENT_PX = 0.5f

/** A part with a border narrower than this is a flat fill: the border would fill it. */
private val MIN_BORDER_WIDTH = 6.dp
private const val NARROW_FILL_ALPHA = 0.6f

/** A part this close (in px) to an end of the track touches its round end. */
private const val EDGE_PX = 0.5f

/** Where a share [f] of the bar of a [BarRow] is, in a row of [width] px: label | bar | value (| share) with [spacing] px between. */
private fun barX(f: Float, width: Float, spacing: Float, hasShare: Boolean, rtl: Boolean, labelWeight: Float = LABEL_WEIGHT): Float {
    val gaps = if (hasShare) 3 else 2
    val weights = labelWeight + BAR_WEIGHT + VALUE_WEIGHT + if (hasShare) SHARE_WEIGHT else 0f
    val unit = (width - spacing * gaps) / weights
    val ltr = unit * labelWeight + spacing + unit * BAR_WEIGHT * f.coerceIn(0f, 1f)
    return if (rtl) width - ltr else ltr
}

/**
 * Bar rows under each other with one [limitFraction] line through all of their bars (max SMB, max basal,
 * min carb impact), so the limit reads as one line. The rows are [BarRow]s without their own marker;
 * [hasShare] when they have a share column. [limitLabel] is written under the line (with [onLimitClick]
 * underlined, a tap explains the limit).
 */
@Composable
internal fun StackedBarRows(
    limitFraction: Float?,
    limitColor: Color,
    hasShare: Boolean = false,
    zeroFraction: Float? = null,
    limitLabel: String = "",
    onLimitClick: (() -> Unit)? = null,
    onLimitClickLabel: String? = null,
    /** A soft band over the bars that rises from nothing at its start to full at its end, 0..1 of the bars. */
    ramp: Pair<Float, Float>? = null,
    rampColor: Color = Color.Unspecified,
    /** The label width of the rows: the same as their [BarRow.labelWeight]. */
    labelWeight: Float = LABEL_WEIGHT,
    /** Where the limit line starts, from the top: below a first row that draws its own start of the line. */
    limitTop: Dp = 0.dp,
    /** The limit label is the value the next step uses: a faint green box around it. */
    limitUsed: Boolean = false,
    /** The check of the limit label failed: a faint red box around it. */
    limitFailed: Boolean = false,
    limitBold: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val spacing = AapsSpacing.medium
    val measurer = rememberTextMeasurer()
    val zeroStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val zeroColor = MaterialTheme.colorScheme.onSurfaceVariant
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val label = limitLabel.takeIf { limitFraction != null }.orEmpty()
    // The extra height when the limit label moved under the "0", in px: set by the layout of the label
    var labelDrop by remember { mutableIntStateOf(0) }
    val band = when {
        label.isNotEmpty()     -> LIMIT_LABEL_SPACE
        zeroFraction != null   -> ZERO_LABEL_SPACE
        else                   -> 0.dp
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .drawWithContent {
                drawContent()
                fun x(f: Float) = barX(f, size.width, spacing.toPx(), hasShare, rtl, labelWeight)
                val bottom = size.height - band.toPx() - labelDrop
                ramp?.let { (from, to) ->
                    val start = x(from)
                    val end = x(to)
                    drawRect(
                        Brush.horizontalGradient(listOf(rampColor.copy(alpha = 0f), rampColor.copy(alpha = RAMP_ALPHA)), startX = start, endX = end),
                        Offset(minOf(start, end), 0f),
                        Size(abs(end - start), bottom)
                    )
                    // A thin line where the band starts
                    drawLine(rampColor, Offset(start, 0f), Offset(start, bottom), CHART_STROKE.toPx() * ZERO_LINE_SHARE)
                }
                // One zero line through all bars, with "0" under it
                zeroFraction?.let { z ->
                    drawLine(zeroColor, Offset(x(z), 0f), Offset(x(z), bottom), CHART_STROKE.toPx() * ZERO_LINE_SHARE)
                    val zero = measurer.measure(ZERO_LABEL, zeroStyle)
                    drawText(zero, topLeft = Offset(x(z) - zero.size.width / 2f, bottom))
                }
                val limit = limitFraction ?: return@drawWithContent
                drawLine(limitColor, Offset(x(limit), limitTop.toPx()), Offset(x(limit), bottom), CHART_STROKE.toPx(), pathEffect = dashEffect())
            }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing), content = content)
        if (band > 0.dp) Box(modifier = Modifier.fillMaxWidth().heightIn(min = band)) {
            if (label.isNotEmpty() && limitFraction != null) Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (limitBold) FontWeight.Bold else null,
                color = limitColor,
                maxLines = 1,
                textDecoration = if (onLimitClick != null) TextDecoration.Underline else null,
                modifier = Modifier
                    // Centred under the line, kept inside the row
                    .layout { measurable, constraints ->
                        val placeable = measurable.measure(constraints.copy(minWidth = 0))
                        val center = barX(limitFraction, constraints.maxWidth.toFloat(), spacing.toPx(), hasShare, rtl, labelWeight)
                        val left = (center - placeable.width / 2f).coerceIn(0f, (constraints.maxWidth - placeable.width).toFloat().coerceAtLeast(0f))
                        // Over the "0" of the zero line: one row lower
                        val zero = zeroFraction?.let { z ->
                            val zeroX = barX(z, constraints.maxWidth.toFloat(), spacing.toPx(), hasShare, rtl, labelWeight)
                            val zeroLabel = measurer.measure(ZERO_LABEL, zeroStyle).size
                            zeroLabel.height.takeIf { zeroX + zeroLabel.width / 2f + LABEL_GAP.toPx() > left && zeroX - zeroLabel.width / 2f - LABEL_GAP.toPx() < left + placeable.width }
                        } ?: 0
                        labelDrop = zero
                        layout(constraints.maxWidth, placeable.height + zero) { placeable.place(left.toInt(), zero) }
                    }
                    .usedBox(limitUsed || limitFailed, failed = limitFailed)
                    .then(if (onLimitClick != null) Modifier.clickable(role = Role.Button, onClickLabel = onLimitClickLabel, onClick = onLimitClick) else Modifier)
            )
        }
    }
}

/** How strong the ramp band of [StackedBarRows] is at its end. */
private const val RAMP_ALPHA = 0.35f

/** Room under stacked bars for the label of the limit line. */
private val LIMIT_LABEL_SPACE = 18.dp

/** Room under stacked bars for the "0" of the zero line. */
private val ZERO_LABEL_SPACE = 14.dp

/** The smallest gap between the limit label and the "0" of [StackedBarRows] before the limit label moves down. */
private val LABEL_GAP = 4.dp

/** The zero line is thinner than a limit line. */
private const val ZERO_LINE_SHARE = 0.75f

/** The label of a zero line: a number, nothing to translate. */
internal const val ZERO_LABEL = "0"

/** How a legend swatch is drawn. */
internal enum class SwatchStyle { BOX, LIGHT_BOX, DASHED_BOX, EXTENDED, NEGATIVE, DOT, LINE, DASHED_LINE, DOTTED_LINE, RING, DIAMOND, TRIANGLE }

/**
 * One legend entry: a small swatch in [color] and [text]. With [onClick] it is a button that explains
 * the line ([onClickLabel] is what a screen reader says it does).
 */
@Composable
internal fun LegendItem(
    text: String,
    color: Color,
    style: SwatchStyle = SwatchStyle.BOX,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small),
        modifier = if (onClick != null) {
            Modifier
                .clip(RoundedCornerShape(AapsSpacing.small))
                .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
                .padding(AapsSpacing.small)
        } else Modifier.padding(vertical = AapsSpacing.small) // the same height as a tappable item, so a row of both lines up
    ) {
        Canvas(modifier = Modifier.size(SWATCH_SIZE)) {
            when (style) {
                SwatchStyle.BOX         -> drawRoundRect(color = color, cornerRadius = CornerRadius(size.width / 4))
                SwatchStyle.LIGHT_BOX   -> {
                    drawRect(color.copy(alpha = color.alpha * LIGHT_FILL_ALPHA))
                    drawRect(color, Offset(0.5.dp.toPx(), 0.5.dp.toPx()), Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()), style = Stroke(1.dp.toPx()))
                }
                SwatchStyle.EXTENDED    -> {
                    drawRect(color.copy(alpha = color.alpha * EXTENDED_FILL_ALPHA))
                    clipRect { drawVerticalLines(color) }
                    drawRect(color, Offset(0.5.dp.toPx(), 0.5.dp.toPx()), Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()), style = Stroke(1.dp.toPx()))
                }
                SwatchStyle.NEGATIVE    -> {
                    drawRect(color.copy(alpha = color.alpha * NEGATIVE_FILL_ALPHA))
                    clipRect { drawDiagonalStripes(color) }
                    drawRect(color, Offset(0.5.dp.toPx(), 0.5.dp.toPx()), Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()), style = Stroke(1.dp.toPx()))
                }
                SwatchStyle.TRIANGLE    -> drawPath(
                    Path().apply { moveTo(0f, 1.dp.toPx()); lineTo(size.width, 1.dp.toPx()); lineTo(size.width / 2, size.height - 1.dp.toPx()); close() },
                    color
                )
                SwatchStyle.DASHED_BOX  -> {
                    drawRect(color.copy(alpha = color.alpha * CUT_FILL_ALPHA))
                    drawRect(
                        color = color,
                        topLeft = Offset(0.5.dp.toPx(), 0.5.dp.toPx()),
                        size = Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()),
                        style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 1.5.dp.toPx())))
                    )
                }
                SwatchStyle.DOT         -> drawCircle(color = color, radius = size.width / 4)
                SwatchStyle.LINE        -> drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), CHART_STROKE.toPx())
                SwatchStyle.DASHED_LINE -> drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), CHART_STROKE.toPx(), pathEffect = dashEffect())
                SwatchStyle.DOTTED_LINE -> drawLine(color, Offset(0f, center.y), Offset(size.width, center.y), CHART_STROKE.toPx() / 2, StrokeCap.Round, dotEffect())
                SwatchStyle.RING        -> drawCircle(color = color, radius = size.width / 2 - 1.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                SwatchStyle.DIAMOND     -> drawPath(
                    Path().apply {
                        moveTo(center.x, 0f)
                        lineTo(size.width, center.y)
                        lineTo(center.x, size.height)
                        lineTo(0f, center.y)
                        close()
                    },
                    color
                )
            }
        }
        Text(
            text = withClock(text),
            inlineContent = clockContent(MaterialTheme.colorScheme.onSurfaceVariant),
            style = MaterialTheme.typography.labelMedium,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textDecoration = if (onClick != null) TextDecoration.Underline else null
        )
    }
}

/** A row of legend items with an optional [note] at the end. */
@Composable
internal fun LegendRow(note: String = "", items: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.large)
    ) {
        items()
        if (note.isNotEmpty()) {
            Text(
                text = note,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/** A small round number, as used for the meals and the steps. */
@Composable
internal fun NumberBadge(number: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(BADGE_SIZE)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.outlineVariant)
    ) {
        Text(text = number, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Alpha of [SoftDivider]: a quieter line than the normal divider. */
private const val SOFT_DIVIDER_ALPHA = 0.4f

/** A quiet divider between parts of one block, less strong than the normal divider. */
@Composable
internal fun SoftDivider(modifier: Modifier = Modifier) = HorizontalDivider(modifier = modifier, color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = SOFT_DIVIDER_ALPHA))

/** The equation rows: under a thin line, no card. */
@Composable
internal fun EquationBox(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.large),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        content()
    }
}

/** True inside a compact [EquationRow]: smaller numbers, so a long sum fits on one line. */
private val LocalEquationCompact = compositionLocalOf { false }

/** True inside a dense [EquationRow]: smaller still, for the longest sums. */
private val LocalEquationDense = compositionLocalOf { false }

/** The text style of an equation value or operator, smaller in a compact or dense row. */
@Composable
private fun equationStyle(): TextStyle = when {
    LocalEquationDense.current   -> MaterialTheme.typography.labelMedium
    LocalEquationCompact.current -> MaterialTheme.typography.labelLarge
    else                         -> MaterialTheme.typography.titleSmall
}

/**
 * One equation: values and operators. Always left to right, also in RTL languages, because
 * maths reads left to right there too. [badge] puts a step number in front. Each value keeps its
 * full width; a row that is too wide for the dialog goes on in a second line instead of cutting values.
 */
@Composable
internal fun EquationRow(badge: String = "", compact: Boolean = false, dense: Boolean = false, content: @Composable RowScope.() -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalEquationCompact provides compact, LocalEquationDense provides dense) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(if (compact || dense) AapsSpacing.extraSmall else AapsSpacing.small, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)
        ) {
            if (badge.isNotEmpty()) {
                Box(modifier = Modifier.padding(top = AapsSpacing.small)) { NumberBadge(badge) }
            }
            content()
        }
    }
}

/**
 * One value of an equation with its [label] below: plain text in [color] (null = neutral) with a thin
 * underline in the same colour. [result] = the value after "=", drawn bold. [limit] = a limit value
 * (max basal), its underline is dashed in the error colour. [italic] and [labelBold] are for the ISF
 * dialog, where italic means variable ISF and bold means average ISF. With [onClick] the value is a
 * button that explains it ([onClickLabel] is what a screen reader says it does).
 */
@Composable
internal fun RowScope.EquationTerm(
    value: String,
    label: String,
    color: Color? = null,
    result: Boolean = false,
    limit: Boolean = false,
    italic: Boolean = false,
    labelBold: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    /** A value the sum did not take, e.g. the larger delta of a min(): crossed out. */
    struck: Boolean = false,
    /** The value the next step uses: a faint green box around it. */
    used: Boolean = false,
    /** A small icon before the label, e.g. the kind of an ISF value. */
    labelIcon: ImageVector? = null
) {
    val foreground = color ?: MaterialTheme.colorScheme.onSurface
    val underline = if (limit) limitColor() else foreground.copy(alpha = UNDERLINE_ALPHA)
    Column(
        modifier = if (onClick != null) Modifier
            .clip(RoundedCornerShape(AapsSpacing.small))
            .clickable(role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
        else Modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)
    ) {
        Text(
            text = value,
            style = equationStyle().copy(fontFeatureSettings = TABULAR_FIGURES),
            fontWeight = if (result) FontWeight.Bold else FontWeight.Medium,
            fontStyle = if (italic) FontStyle.Italic else null,
            color = foreground,
            textDecoration = if (struck) TextDecoration.LineThrough else null,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier
                .usedBox(used)
                .drawBehind {
                    drawLine(
                        color = underline,
                        start = Offset(0f, size.height),
                        end = Offset(size.width, size.height),
                        strokeWidth = UNDERLINE_WIDTH.toPx(),
                        pathEffect = if (limit) dashEffect() else null
                    )
                }
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.extraSmall)) {
            labelIcon?.let { Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(LABEL_ICON)) }
            Text(
                text = withClock(label),
                inlineContent = clockContent(MaterialTheme.colorScheme.onSurfaceVariant),
                style = MaterialTheme.typography.labelSmall,
                fontStyle = if (italic) FontStyle.Italic else null,
                fontWeight = if (labelBold) FontWeight.Bold else null,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                // A value with a tap is underlined in its label, as the other tappable texts
                textDecoration = if (onClick != null) TextDecoration.Underline else null,
                maxLines = 2
            )
        }
    }
}

/** The size of the icon before an equation label. */
private val LABEL_ICON = 12.dp

/**
 * A faint green box around the value that the next step uses, so the end of a long calculation is easy to find.
 * Nothing when [used] is false.
 */
@Composable
internal fun Modifier.usedBox(used: Boolean, failed: Boolean = false): Modifier {
    if (!used) return this
    // Red for a check that failed, else the green of the value used
    val green = if (failed) MaterialTheme.colorScheme.error else AapsTheme.generalColors.bgInRange
    val shape = RoundedCornerShape(AapsSpacing.small)
    return this
        .clip(shape)
        .background(green.copy(alpha = USED_FILL_ALPHA))
        .border(USED_BORDER, green.copy(alpha = USED_BORDER_ALPHA), shape)
        .padding(horizontal = AapsSpacing.extraSmall)
}

/** How faint the box of [usedBox] is: its fill and its border. */
private const val USED_FILL_ALPHA = 0.1f
private const val USED_BORDER_ALPHA = 0.6f
private val USED_BORDER = 1.dp

/** Which ISF a value is, as on the ISF chip: variable (arrow, italic), average or wizard (wizard icon, bold), profile (profile icon). */
enum class IsfKind { VARIABLE, AVERAGE, PROFILE }

/**
 * The ISF kind of the loop run a dialog shows: variable with dynamic ISF, else profile. Set by the SMB and the temp
 * basal dialog for all their sums and popups, so each ISF value there does not have to carry it.
 */
internal val LocalRunIsfKind = staticCompositionLocalOf { IsfKind.PROFILE }

/** The way the variable ISF of the run goes from the profile ISF, for its arrow: up, down or the same. */
internal val LocalRunIsfStep = staticCompositionLocalOf { IsfStep.SAME }

/** As the ISF chip: up when [variable] is above [profile], down when below; the same when equal or not known. */
internal fun isfStep(variable: Double?, profile: Double?): IsfStep = when {
    variable == null || profile == null -> IsfStep.SAME
    // Compared at 1 decimal: a tiny float difference is not a step
    round(variable, 1) > round(profile, 1) -> IsfStep.UP
    round(variable, 1) < round(profile, 1) -> IsfStep.DOWN
    else -> IsfStep.SAME
}

/** An ISF value in a sum, with the icon of its [kind] before the label and the text style of the kind. */
@Composable
internal fun RowScope.IsfTerm(
    value: String,
    kind: IsfKind = LocalRunIsfKind.current,
    label: String = stringResource(CoreUiStrings.isf_short),
    result: Boolean = false,
    used: Boolean = false,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    step: IsfStep = LocalRunIsfStep.current
) = EquationTerm(
    value = value,
    label = label,
    color = isfTextColor(),
    // Bold for the average ISF, as on the chip
    result = result || kind == IsfKind.AVERAGE,
    italic = kind == IsfKind.VARIABLE,
    labelBold = kind == IsfKind.AVERAGE,
    onClick = onClick,
    onClickLabel = onClickLabel,
    used = used,
    labelIcon = isfIcon(kind, step)
)

/** The icon of an ISF kind: the arrow of the chip (up, down or flat by [step]), the wizard, or the profile. */
internal fun isfIcon(kind: IsfKind, step: IsfStep = IsfStep.SAME): ImageVector = when (kind) {
    IsfKind.VARIABLE -> when (step) {
        IsfStep.UP   -> IcArrowFortyfiveUp
        IsfStep.DOWN -> IcArrowFortyfiveDown
        IsfStep.SAME -> IcArrowFlat
    }
    IsfKind.AVERAGE  -> ElementType.BOLUS_WIZARD.icon()
    IsfKind.PROFILE  -> ElementType.PROFILE_MANAGEMENT.icon()
}

/**
 * The ISF colour for text. The plain sensitivity colour is too dark to read as text on the dialog, so
 * it is mixed 40 % toward the text colour. Chart lines keep the plain colour.
 */
@Composable
internal fun isfTextColor(): Color = lerp(AapsTheme.elementColors.sensitivity, MaterialTheme.colorScheme.onSurface, ISF_TEXT_MIX)

/** An operator between equation values, e.g. [Op.DIVIDE]. */
@Composable
internal fun EquationOp(symbol: String) {
    Text(
        text = symbol,
        style = equationStyle(),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** The algorithm's own reason text under a "Reason" heading, so it is not taken for an equation. */
@Composable
internal fun ReasonBox(reason: String) {
    EquationBox {
        Text(
            text = stringResource(CoreUiStrings.reason),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** A small grey note line under an equation. */
@Composable
internal fun EquationNote(text: String, color: Color? = null) {
    Text(
        text = withClock(text),
        inlineContent = clockContent(color ?: MaterialTheme.colorScheme.onSurfaceVariant),
        style = MaterialTheme.typography.labelMedium,
        color = color ?: MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Draws value labels inside a chart. */
internal class ChartText(private val measurer: TextMeasurer, private val style: TextStyle) {

    /** Draws [text] above [anchor] (or below it with [below]), moved inside the canvas when needed. */
    fun draw(
        scope: DrawScope,
        text: String,
        anchor: Offset,
        below: Boolean = false,
        color: Color = Color.Unspecified,
        fontStyle: FontStyle? = null,
        fontWeight: FontWeight? = null
    ) {
        val layout = measurer.measure(
            text,
            style.copy(color = color.takeOrElse { style.color }, fontStyle = fontStyle ?: style.fontStyle, fontWeight = fontWeight ?: style.fontWeight)
        )
        val gap = CHART_DOT_RADIUS.value * scope.density + 2f
        val y = if (below) anchor.y + gap else anchor.y - gap - layout.size.height
        scope.drawText(
            textLayoutResult = layout,
            topLeft = Offset(
                (anchor.x - layout.size.width / 2f).coerceIn(0f, (scope.size.width - layout.size.width).coerceAtLeast(0f)),
                y.coerceIn(0f, (scope.size.height - layout.size.height).coerceAtLeast(0f))
            )
        )
    }
}

/**
 * A one-line scale (autosens ratio, target): a track with tick labels under it and [draw] on top.
 * With [roomBelow] there is space for a value label under the track too.
 */
@Composable
internal fun ScaleCanvas(
    ticks: List<ScaleTick>,
    description: String,
    roomBelow: Boolean = false,
    onTickTap: ((Int) -> Unit)? = null,
    draw: DrawScope.(track: Rect, text: ChartText) -> Unit
) {
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = MaterialTheme.colorScheme.onSurfaceVariant)
    val valueStyle = MaterialTheme.typography.labelMedium.copy(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
    val chartText = ChartText(measurer, valueStyle)
    // Where the tick labels were drawn, for a tap on one
    val tickXs = remember(ticks.size) { MutableList(ticks.size) { 0f } }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(CHART_HEIGHT * if (roomBelow) 0.95f else 0.6f)
            .semantics { contentDescription = description }
            .then(
                if (onTickTap == null) Modifier
                else Modifier.pointerInput(onTickTap) {
                    detectTapGestures { tap -> tickXs.indices.minByOrNull { abs(tickXs[it] - tap.x) }?.let { onTickTap(it) } }
                }
            )
    ) {
        val gap = AapsSpacing.small.toPx()
        val labels = ticks.map { measurer.measure(it.label, labelStyle) }
        val labelHeight = labels.maxOfOrNull { it.size.height } ?: 0
        val trackHeight = BAR_HEIGHT.toPx() * 0.7f
        val centerY = (size.height - labelHeight - gap) * if (roomBelow) 0.45f else 0.6f
        val track = Rect(CHART_DOT_RADIUS.toPx(), centerY - trackHeight / 2, size.width - CHART_DOT_RADIUS.toPx(), centerY + trackHeight / 2)
        ticks.forEachIndexed { i, tick ->
            val layout = labels[i]
            val x = (track.xAt(tick.fraction) - layout.size.width / 2f).coerceIn(0f, size.width - layout.size.width)
            drawText(layout, topLeft = Offset(x, size.height - labelHeight))
            if (i < tickXs.size) tickXs[i] = x + layout.size.width / 2f
        }
        draw(track, chartText)
    }
}

/** Diagonal stripes over the whole draw area, every [STRIPE_GAP]; clip it first. */
/** The diagonal stripes of [SegmentStyle.NEGATIVE]: wide enough to read as "minus" at a glance. */
private fun DrawScope.drawDiagonalStripes(color: Color) {
    val gap = NEGATIVE_STRIPE_GAP.toPx()
    var x = -size.height
    while (x < size.width) {
        drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), NEGATIVE_STRIPE_WIDTH.toPx())
        x += gap
    }
}

/** The thin vertical lines of [SegmentStyle.EXTENDED]. */
private fun DrawScope.drawVerticalLines(color: Color) {
    val gap = EXTENDED_LINE_GAP.toPx()
    var x = gap / 2
    while (x < size.width) {
        drawLine(color, Offset(x, 0f), Offset(x, size.height), EXTENDED_LINE_WIDTH.toPx())
        x += gap
    }
}

private val NEGATIVE_STRIPE_GAP = 6.dp
private val NEGATIVE_STRIPE_WIDTH = 2.5.dp
private const val NEGATIVE_FILL_ALPHA = 0.18f
private val EXTENDED_LINE_GAP = 4.dp
private val EXTENDED_LINE_WIDTH = 0.8.dp
private const val EXTENDED_FILL_ALPHA = 0.14f

internal fun Rect.xAt(fraction: Float): Float = left + width * fraction.coerceIn(0f, 1f)
internal fun DrawScope.dashEffect(): PathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))

/** Dots of 1 dp with 2 dp gaps, as the profile basal line of the overview graph. */
internal fun DrawScope.dotEffect(): PathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 2.dp.toPx()))
