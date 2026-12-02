package app.aaps.ui.compose.main

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.aaps.core.keys.BooleanKey
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.htmlToAnnotatedString
import app.aaps.core.ui.compose.preference.ProvidePreferenceTheme
import app.aaps.core.ui.compose.preference.SwitchPreference
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.compose.overview.chips.dialogs.SmbDetailsSection
import app.aaps.ui.compose.overview.chips.dialogs.SmbDetailsUiState

/**
 * What limits SMB, with the "Enable SMB" switch of the settings below it when it can be changed here.
 * The switch shows the stored preference; a change goes through [onUseSmbChange], which asks for the
 * settings password first, so the switch only moves once the preference is really written.
 */
@Composable
fun SmbInfoDialog(
    info: SmbInfo,
    onUseSmbChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    /** How this loop run came to its SMB, under the status and the switch. Null while it loads or when unknown. */
    details: SmbDetailsUiState? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = stringResource(CoreUiStrings.smb_shortname),
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { heading() },
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(text = info.message.htmlToAnnotatedString())
                if (info.canChangeUseSmb) {
                    // The preference rows read their theme from here; the overview does not provide it.
                    ProvidePreferenceTheme {
                        SwitchPreference(
                            value = info.useSmb,
                            onValueChange = onUseSmbChange,
                            title = { Text(stringResource(BooleanKey.ApsUseSmb.title)) }
                        )
                    }
                }
                details?.let { SmbDetailsSection(it) }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(CoreUiStrings.ok))
            }
        }
    )
}
