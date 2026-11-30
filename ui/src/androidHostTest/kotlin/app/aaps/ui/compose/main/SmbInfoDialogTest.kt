package app.aaps.ui.compose.main

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The SMB dialog is drawn over the overview, which provides no preference theme of its own. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SmbInfoDialogTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `the Enable SMB switch is drawn and a tap asks to change it`() {
        val asked = mutableListOf<Boolean>()
        compose.setAapsContent(AapsScreenFixture()) {
            SmbInfoDialog(
                info = SmbInfo(message = "SMB limits", useSmb = false, canChangeUseSmb = true),
                onUseSmbChange = { asked += it },
                onDismiss = {}
            )
        }

        compose.onNodeWithText("SMB limits").assertIsDisplayed()
        val switch = compose.onNode(isToggleable())
        switch.assertIsDisplayed().assertIsOff()
        switch.performClick()

        assertThat(asked).containsExactly(true)
    }

    @Test
    fun `no switch when it cannot be changed here`() {
        compose.setAapsContent(AapsScreenFixture()) {
            SmbInfoDialog(
                info = SmbInfo(message = "SMB limits", useSmb = true, canChangeUseSmb = false),
                onUseSmbChange = {},
                onDismiss = {}
            )
        }

        compose.onNodeWithText("SMB limits").assertIsDisplayed()
        compose.onNode(isToggleable()).assertDoesNotExist()
    }
}
