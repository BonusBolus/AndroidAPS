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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.ui.compose.overview.chips.dialogs.DialogLineText
import app.aaps.ui.compose.overview.chips.dialogs.LoopTimer
import app.aaps.ui.compose.overview.chips.dialogs.SmbDetailsSection
import app.aaps.ui.compose.overview.chips.dialogs.SmbDetailsUiState
import app.aaps.ui.UiStrings
import app.aaps.ui.compose.overview.chips.dialogs.DecisionLine
import app.aaps.ui.compose.overview.chips.dialogs.DecisionTone
import app.aaps.ui.compose.overview.chips.dialogs.SmbDecisionAt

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
            Column(modifier = Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(AapsSpacing.medium)) {
                // One centred block of top lines, as the other chip dialogs: the headline, the reasons, then this run
                Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    info.message.lines().filter { it.isNotBlank() }.forEachIndexed { i, line ->
                        Text(
                            text = line.htmlToAnnotatedString(),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (i == 0) FontWeight.Medium else null,
                            color = if (i == 0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }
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
                // SMB off in the settings: the decision is made here, before any step
                if (!info.useSmb) DecisionLine(stringResource(UiStrings.chip_details_smb_off_setting), "", DecisionTone.STOP)
                details?.let {
                    // SMB not allowed in this loop mode or by the limits: decided before the run, above its timer
                    if (info.useSmb && it.decisionAt == SmbDecisionAt.BEFORE_RUN) DecisionLine(it.decision, it.state?.reason.orEmpty(), it.decisionTone)
                    // The time of this loop run and the next one, then its details
                    it.timer?.let { timer -> LoopTimer(timer) }
                    it.lines.forEach { line -> DialogLineText(line) }
                    SmbDetailsSection(it, settingOff = !info.useSmb)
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
