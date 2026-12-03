package app.aaps.core.ui.compose

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import app.aaps.core.ui.CoreUiStrings
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The strength of a look's bar, in percent: never invisible. */
val LOOK_OPACITY_RANGE = 10..100

/** The strength a new look starts with, in percent. */
const val LOOK_OPACITY_DEFAULT = 45

/**
 * Choice of the colour and the opacity of a scene or an automation note, as the treatment belt draws
 * it. [color] null is "Automatic": the usual colour of the event type, shown in the chip as
 * [automaticColor]. The swatches are the belt colours of the current theme; "Custom colour" picks any
 * other on a colour wheel, with a slider for the brightness. [opacity] (percent) is for the bar of an event with a duration.
 */
@Composable
fun LookColorPicker(
    color: Color?,
    opacity: Int,
    automaticColor: Color,
    onColorChange: (Color?) -> Unit,
    onOpacityChange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val e = AapsTheme.elementColors
    val swatches = listOf(
        e.announcement, e.exercise, e.note, e.question, e.health, e.feeling,
        e.sleep, e.alcohol, e.deviceMaintenance, e.settingsExport, e.scene, MaterialTheme.colorScheme.onSurfaceVariant
    )
    var custom by rememberSaveable { mutableStateOf(color != null && swatches.none { it.sameRgb(color) }) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
        Text(stringResource(CoreUiStrings.look_colour), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium), verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            FilterChip(
                selected = color == null,
                onClick = { custom = false; onColorChange(null) },
                label = { Text(stringResource(CoreUiStrings.look_automatic)) },
                leadingIcon = { Swatch(automaticColor, selected = false, label = null, onClick = null) }
            )
            FilterChip(
                selected = custom,
                onClick = { custom = true; onColorChange(color ?: automaticColor) },
                label = { Text(stringResource(CoreUiStrings.look_custom_colour)) }
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AapsSpacing.medium), verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
            swatches.forEachIndexed { index, swatch ->
                Swatch(
                    swatch,
                    selected = !custom && color != null && swatch.sameRgb(color),
                    label = stringResource(CoreUiStrings.look_swatch, index + 1),
                    onClick = { custom = false; onColorChange(swatch) }
                )
            }
        }
        if (custom && color != null) CustomColorWheel(color, onColorChange)
        Text(stringResource(CoreUiStrings.look_opacity, opacity), style = MaterialTheme.typography.bodyMedium)
        Slider(
            value = opacity.toFloat(),
            onValueChange = { onOpacityChange(it.toInt().coerceIn(LOOK_OPACITY_RANGE)) },
            valueRange = LOOK_OPACITY_RANGE.first.toFloat()..LOOK_OPACITY_RANGE.last.toFloat(),
            steps = (LOOK_OPACITY_RANGE.last - LOOK_OPACITY_RANGE.first) / 5 - 1
        )
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, label: String?, onClick: (() -> Unit)?) {
    val ring = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.outlineVariant
    val size = if (onClick == null) AapsSpacing.chipIconSize else AapsSpacing.lookSwatchSize
    var m = Modifier.size(size).clip(CircleShape).background(color).border(if (selected) AapsSpacing.small else AapsSpacing.extraSmall / 2, ring, CircleShape)
    if (onClick != null) m = m.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    if (label != null) m = m.semantics { contentDescription = label }
    Box(m)
}

/**
 * The colour wheel of "Custom colour": the angle is the hue, the distance from the centre the
 * saturation. A tap or a drag picks the colour under the finger; the dot on the wheel and the swatch
 * beside it show it at once. The brightness is the slider below, and darkens the whole wheel.
 */
@Composable
private fun CustomColorWheel(color: Color, onColorChange: (Color) -> Unit) {
    val hsv = remember(color) { color.toHsv() }
    val currentHsv by rememberUpdatedState(hsv)
    val currentOnColorChange by rememberUpdatedState(onColorChange)
    val label = stringResource(CoreUiStrings.look_custom_colour)
    val markerColor = MaterialTheme.colorScheme.onSurface
    fun pick(position: Offset, size: IntSize) {
        val (hue, saturation) = wheelHueSaturation(position.x - size.width / 2f, position.y - size.height / 2f, min(size.width, size.height) / 2f)
        currentOnColorChange(Color.hsv(hue, saturation, currentHsv[2]))
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge)) {
        Canvas(
            Modifier
                .size(AapsSpacing.lookWheelSize)
                .semantics { contentDescription = label }
                .pointerInput(Unit) { detectTapGestures { pick(it, size) } }
                .pointerInput(Unit) { detectDragGestures { change, _ -> change.consume(); pick(change.position, size) } }
        ) {
            val radius = size.minDimension / 2
            // HSV exactly: the hues around, white towards the centre (saturation), then black over all (brightness)
            drawCircle(Brush.sweepGradient((0..6).map { Color.hsv(it * 60f % 360f, 1f, 1f) }), radius)
            drawCircle(Brush.radialGradient(listOf(Color.White, Color.Transparent), center, radius), radius)
            if (hsv[2] < 1f) drawCircle(Color.Black.copy(alpha = 1f - hsv[2]), radius)
            val angle = hsv[0] * PI.toFloat() / 180f
            val dot = center + Offset(cos(angle), sin(angle)) * (hsv[1] * radius)
            drawCircle(color, AapsSpacing.medium.toPx(), dot)
            drawCircle(markerColor, AapsSpacing.medium.toPx(), dot, style = Stroke(AapsSpacing.extraSmall.toPx()))
        }
        Swatch(color, selected = true, label = null, onClick = null)
    }
    LabeledSlider(stringResource(CoreUiStrings.look_brightness), hsv[2], 0f..1f) { onColorChange(Color.hsv(hsv[0], hsv[1], it)) }
}

/** Hue (0..360, clockwise from the right, as the sweep gradient) and saturation (0..1) of a point ([dx], [dy] from the centre) on a wheel of [radius]. */
internal fun wheelHueSaturation(dx: Float, dy: Float, radius: Float): Pair<Float, Float> =
    ((atan2(dy, dx) * 180f / PI.toFloat() + 360f) % 360f) to (if (radius <= 0f) 0f else (hypot(dx, dy) / radius).coerceIn(0f, 1f))

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Text(label, style = MaterialTheme.typography.bodyMedium)
    Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range, modifier = Modifier.semantics { contentDescription = label })
}

/** Same colour, whatever the alpha. */
private fun Color.sameRgb(other: Color): Boolean = copy(alpha = 1f).toArgb() == other.copy(alpha = 1f).toArgb()

/** Hue (0..360), saturation and value (0..1), the inverse of [Color.hsv]. */
internal fun Color.toHsv(): FloatArray {
    val maxC = max(red, max(green, blue))
    val minC = min(red, min(green, blue))
    val delta = maxC - minC
    val hue = when {
        delta == 0f   -> 0f
        maxC == red   -> 60f * (((green - blue) / delta).mod(6f))
        maxC == green -> 60f * ((blue - red) / delta + 2f)
        else          -> 60f * ((red - green) / delta + 4f)
    }
    return floatArrayOf(abs(hue) % 360f, if (maxC == 0f) 0f else delta / maxC, maxC)
}

/** A look colour as stored: `#RRGGBB`. The opacity is kept apart, see `TherapyEventLook`. */
fun Color.toLookHex(): String = "#" + (toArgb() and 0xFFFFFF).toString(16).uppercase().padStart(6, '0')

/** The colour of a stored `#RRGGBB`, or null for none or a broken one. */
fun lookColorOf(hex: String?): Color? =
    hex?.takeIf { it.length == 7 && it[0] == '#' }?.substring(1)?.toLongOrNull(16)?.let { Color(0xFF000000 or it) }
