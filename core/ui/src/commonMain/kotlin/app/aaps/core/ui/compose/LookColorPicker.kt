package app.aaps.core.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.aaps.core.ui.CoreUiStrings
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** The strength of a look's bar, in percent: never invisible. */
val LOOK_OPACITY_RANGE = 10..100

/** The strength a new look starts with, in percent. */
const val LOOK_OPACITY_DEFAULT = 45

/**
 * Choice of the colour and the opacity of a scene or an automation note, as the treatment belt draws
 * it. [color] null is "Automatic": the usual colour of the event type, shown in the chip as
 * [automaticColor]. The swatches are the belt colours of the current theme; "Custom colour" mixes any
 * other with three sliders. [opacity] (percent) is for the bar of an event with a duration.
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
        if (custom && color != null) CustomColorSliders(color, onColorChange)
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

@Composable
private fun CustomColorSliders(color: Color, onColorChange: (Color) -> Unit) {
    val hsv = remember(color) { color.toHsv() }
    LabeledSlider(stringResource(CoreUiStrings.look_hue), hsv[0], 0f..360f) { onColorChange(Color.hsv(it, hsv[1], hsv[2])) }
    LabeledSlider(stringResource(CoreUiStrings.look_saturation), hsv[1], 0f..1f) { onColorChange(Color.hsv(hsv[0], it, hsv[2])) }
    LabeledSlider(stringResource(CoreUiStrings.look_brightness), hsv[2], 0f..1f) { onColorChange(Color.hsv(hsv[0], hsv[1], it)) }
}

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
