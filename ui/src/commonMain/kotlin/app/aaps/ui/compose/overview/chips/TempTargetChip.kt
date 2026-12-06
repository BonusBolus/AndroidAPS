package app.aaps.ui.compose.overview.chips

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.aaps.core.data.model.TT
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.overview.IsfStep
import app.aaps.core.keys.interfaces.TextRef
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalAapsScale
import app.aaps.core.ui.compose.icons.IcTarget
import app.aaps.core.ui.compose.icons.IcArrowFlat
import app.aaps.core.ui.compose.icons.IcArrowFortyfiveDown
import app.aaps.core.ui.compose.icons.IcArrowFortyfiveUp
import app.aaps.core.ui.compose.icons.IcTtActivity
import app.aaps.core.ui.compose.icons.IcTtEatingSoon
import app.aaps.core.ui.compose.icons.IcTtHypo
import app.aaps.core.ui.compose.icons.IcTtManual
import app.aaps.core.ui.compose.navigation.label
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.stringResourceOrNull
import app.aaps.core.ui.compose.ttReasonColor
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.main.TempTargetChipState

/**
 * @see TempTargetChipActivePreview
 * @see TempTargetChipNonePreview
 */
@Composable
fun TempTargetChip(
    targetText: String,
    profileTargetText: String = "",
    tempTargetStep: IsfStep = IsfStep.SAME,
    state: TempTargetChipState,
    progress: Float,
    reason: TT.Reason?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sceneManaged: Boolean = false,
    enabled: Boolean = true,
    /** Long press: opens the target details. Works also when [enabled] is false, it changes nothing. */
    onLongClick: (() -> Unit)? = null
) {
    val iconColor = when (state) {
        TempTargetChipState.Active   -> reason.toIconColor()
        TempTargetChipState.Adjusted -> AapsTheme.generalColors.adjusted
        TempTargetChipState.None     -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val textColor = MaterialTheme.colorScheme.onSurfaceVariant
    val containerColor = when (state) {
        TempTargetChipState.Active   -> iconColor.copy(alpha = 0.2f)
        TempTargetChipState.Adjusted -> iconColor.copy(alpha = 0.2f)
        TempTargetChipState.None     -> Color.Transparent
    }
    val haptic = LocalHapticFeedback.current

    // Why a temp target is running was carried only by which of the four icons was drawn, so
    // "eating soon" and "hypo" - which mean very different things - were announced identically.
    // Mirrors the wording TranslatorImpl already uses for the same enum, so nothing new to translate.
    // With no temp target the chip shows the profile target, and a target the loop has adjusted
    // differs only by colour - both read as "Temp target 5.5", the same as a real temp target.
    val reasonState = when (state) {
        TempTargetChipState.Active   -> stringResourceOrNull(reason.toDescription())
        TempTargetChipState.Adjusted -> stringResource(UiStrings.a11y_tt_adjusted)
        TempTargetChipState.None     -> stringResource(UiStrings.a11y_tt_none)
    }
    val shape = RoundedCornerShape(AapsSpacing.chipCornerRadius)
    val longClickLabel = stringResource(UiStrings.chip_details_target_long_click)
    val longPress: () -> Unit = { onLongClick?.invoke() }
    Surface(
        shape = shape,
        color = containerColor,
        modifier = modifier
            .fillMaxWidth()
            .height(AapsSpacing.chipHeight * LocalAapsScale.current)
            .clip(shape)
            // The long press only shows details, so it stays on when the short press (a command) is disabled.
            // Then only the long press is offered, also to the screen reader: a double tap would do nothing.
            .then(
                if (enabled) Modifier.combinedClickable(
                    onClick = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); onClick() },
                    onLongClickLabel = if (onLongClick != null) longClickLabel else null,
                    onLongClick = onLongClick?.let { { haptic.performHapticFeedback(HapticFeedbackType.LongPress); it() } }
                )
                else if (onLongClick != null) Modifier
                    .pointerInput(onLongClick) { detectTapGestures(onLongPress = { haptic.performHapticFeedback(HapticFeedbackType.LongPress); longPress() }) }
                    .semantics { onLongClick(label = longClickLabel) { longPress(); true } }
                else Modifier
            )
            .then(
                if (reasonState != null) Modifier.semantics { stateDescription = reasonState }
                else Modifier
            )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = AapsSpacing.medium, vertical = AapsSpacing.small)
            ) {
                Icon(
                    // With no temp target the chip shows the profile target, which is not a manual
                    // target, so it gets the plain target and not the one with the pencil (#5336).
                    imageVector = if (state == TempTargetChipState.Active) reason.toIcon() else IcTarget,
                    contentDescription = stringResourceOrNull(ElementType.TEMP_TARGET_MANAGEMENT.label()),
                    tint = iconColor,
                    modifier = Modifier.size(AapsSpacing.chipIconSize)
                )
                // One line, like the profile chip: a second line did not fit the chip's height.
                // Profile target -> algorithm target only when the two read differently. The same rule as the
                // ISF and autosens chips: one value when they are equal, and the last value shown is bold.
                if (state == TempTargetChipState.Adjusted && profileTargetText.isNotEmpty() && profileTargetText != targetText) {
                    Text(
                        text = profileTargetText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(start = AapsSpacing.chipIconGap)
                    )
                    Icon(
                        imageVector = selectTempTargetArrow(tempTargetStep),
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = targetText,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                } else {
                    Text(
                        text = profileTargetText.ifEmpty { targetText },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .padding(start = AapsSpacing.chipIconGap)
                    )
                }
                if (sceneManaged) {
                    SceneBadge(modifier = Modifier.padding(start = AapsSpacing.small))
                }
            }
            if (progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(AapsSpacing.chipProgressHeight),
                    color = iconColor,
                    trackColor = iconColor.copy(alpha = 0.3f)
                )
            }
        }
    }
}

private fun selectTempTargetArrow(step: IsfStep): ImageVector =
    when (step) {
        IsfStep.UP   -> IcArrowFortyfiveUp
        IsfStep.DOWN -> IcArrowFortyfiveDown
        IsfStep.SAME -> IcArrowFlat
    }

@Composable
private fun TT.Reason?.toIconColor(): Color = ttReasonColor(AapsTheme.generalColors)

/**
 * Why the temp target is running, in words. Same wording as `TranslatorImpl.translate(TT.Reason?)`,
 * which cannot be used here because it needs an injected Translator and this is a leaf composable.
 * Null for no reason at all, so nothing is announced rather than a bare "unknown".
 */
internal fun TT.Reason?.toDescription(): TextRef? = when (this) {
    TT.Reason.CUSTOM       -> CoreUiStrings.custom
    TT.Reason.HYPOGLYCEMIA -> CoreUiStrings.hypo
    TT.Reason.EATING_SOON  -> CoreUiStrings.eatingsoon
    TT.Reason.ACTIVITY     -> CoreUiStrings.activity
    TT.Reason.AUTOMATION   -> CoreUiStrings.automation
    TT.Reason.WEAR         -> CoreUiStrings.wear
    null                   -> null
}

private fun TT.Reason?.toIcon(): ImageVector = when (this) {
    TT.Reason.EATING_SOON  -> IcTtEatingSoon
    TT.Reason.ACTIVITY     -> IcTtActivity
    TT.Reason.HYPOGLYCEMIA -> IcTtHypo
    else                   -> IcTtManual // Custom, Automation, Wear, null
}
