package app.aaps.ui.compose.scenes.wizard

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LookColorPicker
import app.aaps.core.ui.compose.lookColorOf
import app.aaps.core.ui.compose.pump.WizardButton
import app.aaps.core.ui.compose.pump.WizardStepLayout
import app.aaps.core.ui.compose.stringResource
import app.aaps.core.ui.compose.toLookHex
import app.aaps.ui.compose.overview.graphs.beltColor
import app.aaps.ui.compose.scenes.SceneIconPicker

/**
 * @see NameIconStepPreview
 */
@Composable
internal fun NameIconStep(
    state: SceneWizardViewModel.WizardState,
    onSetName: (String) -> Unit,
    onSetIcon: (String) -> Unit,
    onSetColor: (String?) -> Unit,
    onSetOpacity: (Int) -> Unit,
    onBack: () -> Unit,
    onFinish: () -> Unit
) {
    WizardStepLayout(
        secondaryButton = WizardButton(text = stringResource(CoreUiStrings.back), onClick = onBack),
        primaryButton = WizardButton(
            text = stringResource(CoreUiStrings.scene_wizard_finish),
            onClick = onFinish,
            enabled = state.name.isNotBlank()
        )
    ) {
        Text(
            text = stringResource(CoreUiStrings.scene),
            style = MaterialTheme.typography.headlineSmall
        )
        Text(
            text = stringResource(CoreUiStrings.scene_wizard_name_info),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = state.name,
            onValueChange = onSetName,
            label = { Text(stringResource(CoreUiStrings.scene)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
        SceneIconPicker(
            selectedKey = state.icon,
            onIconSelected = onSetIcon
        )
        val elementColors = AapsTheme.elementColors
        LookColorPicker(
            color = lookColorOf(state.color),
            opacity = state.opacity,
            // Automatic is the colour of the scene's careportal event type, as the belt would draw it.
            automaticColor = if (state.carePortalEnabled) state.carePortalAction.type.beltColor(elementColors) else elementColors.note,
            onColorChange = { onSetColor(it?.toLookHex()) },
            onOpacityChange = onSetOpacity
        )
    }
}
