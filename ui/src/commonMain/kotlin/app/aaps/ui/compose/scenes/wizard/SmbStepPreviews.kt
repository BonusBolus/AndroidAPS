package app.aaps.ui.compose.scenes.wizard

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import app.aaps.core.data.model.SceneAction

@Preview(showBackground = true, showSystemUi = true)
@Composable
internal fun SmbStepPreview() {
    MaterialTheme {
        SmbStep(
            state = previewState.copy(smbEnabled = true, smbAction = SceneAction.SmbToggle(enabled = true, minutes = SceneAction.SmbMinutes(max = 60, uam = 45))),
            currentMinutes = SceneAction.SmbMinutes(max = 30, uam = 30),
            onToggle = {}, onUpdate = {},
            onBack = {}, onNext = {}
        )
    }
}
