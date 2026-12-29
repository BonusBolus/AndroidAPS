package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import app.aaps.ui.compose.testing.AapsScreenFixture
import app.aaps.ui.compose.testing.setAapsContent
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Each chip detail dialog draws its key values from its UiState. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class ChipDetailsDialogsTest {

    @get:Rule
    val compose = createComposeRule()

    private fun assertShown(vararg texts: String) = texts.forEach { compose.onAllNodesWithText(it).onFirst().assertExists() }

    /** Taps the value whose tap action has [label] (an equation term that opens a popup). */
    private fun tapAction(label: String) =
        compose.onNode(SemanticsMatcher("tap: $label") { it.config.getOrNull(SemanticsActions.OnClick)?.label == label }).performScrollTo().performClick()

    @Test
    fun `autosens dialog shows the bars and the sum`() {
        compose.setAapsContent(AapsScreenFixture()) { AutosensDetailsDialog(ChipDetailsSamples.autosens, onDismiss = {}) }
        assertShown("Autosens 100%", "Median 8 h", "1.05")
        // How the ratio comes from the TDD is shown in the dialog itself
        assertShown("Autosens in algorithm 115%", "38.2 U", "25.6 U", "268 g", "180 g", "×1.49", "1.29", "1.15", "Carbs × 60%")
        compose.onNodeWithContentDescription("Autosens range from 0.70 to 1.20. Ratio in the algorithm: 1.15").assertExists()
        // One description for both period charts
        compose.onAllNodesWithContentDescription("Deviations of the last 8 hours, median 0.02; of the last 24 hours, median 0.00").assertCountEquals(2)
        compose.onNodeWithContentDescription("Last 24 hours. Autosens now 1.00, algorithm ratio now 1.15").assertExists()
    }

    @Test
    fun `isf dialog shows the tdd parts, the sum and the average`() {
        compose.setAapsContent(AapsScreenFixture()) { IsfDetailsDialog(ChipDetailsSamples.isfMmol, onDismiss = {}) }
        assertShown("Variable ISF: 5.6", "31.3 U", "36.0 U", "34%", "100", "0.55", "1.05", "1469", "288", "5.1")
        compose.onAllNodesWithText("Divisor").assertCountEquals(0)
        compose.onNodeWithContentDescription("ISF at each BG. At BG 6.7 the ISF is 5.6").assertExists()
        compose.onNodeWithContentDescription("Variable ISF of the last 24 hours. Average 5.1, now 5.6").assertExists()
    }

    @Test
    fun `a tap on the bg part of the isf sum shows how it is made`() {
        compose.setAapsContent(AapsScreenFixture()) { IsfDetailsDialog(ChipDetailsSamples.isfMmol, onDismiss = {}) }
        compose.onNodeWithText("1.05").performScrollTo().performClick()
        assertShown("BG part of the variable ISF", "ln(", "Divisor", "3.6")
    }

    @Test
    fun `isf dialog without a variable isf in the newest result has no average part`() {
        compose.setAapsContent(AapsScreenFixture()) { IsfDetailsDialog(ChipDetailsSamples.isfMgdl, onDismiss = {}) }
        // BG and divisor are in the popup of the BG part now
        assertShown("1800", "101")
        compose.onAllNodesWithText("Sum 24 h").assertCountEquals(0)
    }

    @Test
    fun `target dialog shows the sum when the target was adjusted`() {
        compose.setAapsContent(AapsScreenFixture()) { TargetDetailsDialog(ChipDetailsSamples.target, onDismiss = {}) }
        assertShown("Target in algorithm: 4.8", "3.3", "1.49", "4.8")
        compose.onNodeWithContentDescription("Target moves from 5.6 to 4.8. It can not go below 4.4").assertExists()
        compose.onNodeWithContentDescription("Last 24 hours. Profile target 5.6, target in the algorithm now 4.8. It can not go below 4.4").assertExists()
    }

    @Test
    fun `target dialog shows only the lines when the target was not adjusted`() {
        compose.setAapsContent(AapsScreenFixture()) { TargetDetailsDialog(ChipDetailsSamples.targetUnchanged, onDismiss = {}) }
        assertShown("Target in algorithm: 4.4 (temp target)")
        compose.onAllNodesWithText("Fixed").assertCountEquals(0)
    }

    @Test
    fun `iob dialog shows bolus plus basal`() {
        compose.setAapsContent(AapsScreenFixture()) { IobDetailsDialog(ChipDetailsSamples.iob, onDismiss = {}) }
        assertShown("IOB: 0.92 U", "0.70", "0.22", "0.92")
        compose.onNodeWithContentDescription("Bolus IOB 0.70, basal IOB 0.22, total 0.92").assertExists()
    }

    @Test
    fun `temp basal dialog shows the calculation on the high temp path`() {
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(ChipDetailsSamples.tbrHighTemp, onDismiss = {}) }
        // The title of the situation, then the sum of the rate, before its rate charts
        assertShown("max 2.0 U/h", "Pred ↓", "High temp without SMB", "0.86", "0.89", "2.61", "Asked: 2.61 U/h")
        compose.onAllNodesWithText("Min IOB").assertCountEquals(0)
        compose.onNodeWithContentDescription("Predicted BG for +4h. Lowest 9.6, eventual 16.0, target 4.8").assertExists()
    }

    @Test
    fun `temp basal dialog shows the low temp step on the smb path`() {
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(ChipDetailsSamples.tbrSmb, onDismiss = {}) }
        compose.onNodeWithContentDescription("Naive 1.6, IOB lowest 3.2, average 2.4, target 4.8").assertExists()
        assertShown("Low temp: hold back basal after SMB", "Asked: -0.23 U · 23 min", "Pump: -0.23 U · 30 min")
        // The long text of a rate chart label opens on a tap
        compose.onNodeWithText("Pump: -0.23 U · 30 min").performScrollTo().performClick()
        assertShown("The pump holds back 0.23 U: 0.14 U/h for 30 min.")
    }

    @Test
    fun `temp basal dialog shows the BG checks and the basal chart`() {
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(ChipDetailsSamples.tbrSmb, onDismiss = {}) }
        // The guard line is a drawing: its values are in the screen-reader text
        compose.onNodeWithContentDescription("Guard 6.4, low limit 3.5", substring = true).assertExists()
        // Only min delta in the temp basal dialog, with the SMB state above it
        assertShown("Δ BG change", "SMB on", "Δ min", "expected -0.10", "New: 0 U/h · 30 min")
        compose.onAllNodesWithText("Δ max").assertCountEquals(0)
        compose.onNodeWithContentDescription("Basal from 3 hours ago to 2 hours from now. From now 0 U/h for 30 min").assertExists()
    }

    @Test
    fun `a prediction name opens its explanation and OK closes it`() {
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(ChipDetailsSamples.tbrSmb, onDismiss = {}) }
        // The three marker symbols above the chart with only their arrow, each with an explanation
        assertShown("→")
        compose.onAllNodesWithText("↓").assertCountEquals(1)
        compose.onAllNodesWithText("⏱↓").onFirst().performScrollTo().performClick()
        compose.onNodeWithText("The lowest value after the start time", substring = true).assertExists()
        compose.onAllNodesWithText("OK").onLast().performClick()
        compose.onNodeWithText("ZT").performScrollTo().performClick()
        assertShown("ZT line (zero temp)", "Not part of the SMB guard. Below the low limit it pulls the UAM part down.")
        compose.onAllNodesWithText("OK").onLast().performClick()
        compose.onAllNodesWithText("ZT line (zero temp)").assertCountEquals(0)
    }

    @Test
    fun `the naive popup shows how the naive eventual BG is made`() {
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(ChipDetailsSamples.tbrSmb, onDismiss = {}) }
        // The legend name under the chart comes before the label of the With SMB bar
        compose.onAllNodesWithText("Naive").onFirst().performScrollTo().performClick()
        assertShown("Naive eventual BG", "BG − IOB × ISF: where BG ends from the insulin on board alone.", "Includes", "Insulin on board", "Entered carbs", "6.7", "0.92", "≈")
    }

    @Test
    fun `temp basal dialog shows the minutes of a low glucose suspend`() {
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(ChipDetailsSamples.tbrOtherPath, onDismiss = {}) }
        // Straight to whole minutes (86), the steps this path allows, then the picture of 86 to 90 min
        assertShown("Zero temp: guard below low", "0.86", "86", "The zero temp is set in steps of 30 min: at least 30 min, at most 120 min.")
        compose.onNodeWithContentDescription("86 minutes round to 90 minutes").assertExists()
        compose.onAllNodesWithText("Lowest").assertCountEquals(0)
    }

    @Test
    fun `the guard of a low glucose suspend opens how the guard is made, without eventual BG`() {
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(ChipDetailsSamples.tbrOtherPath, onDismiss = {}) }
        tapAction("Guard calculation")
        assertShown("Guard calculation", "Guard = IOB lowest (no carbs, UAM off).")
        // Eventual BG is not part of this sum
        compose.onAllNodesWithText("Naive plus dev", substring = true).assertCountEquals(0)
    }

    @Test
    fun `eventual BG of the low path opens how it is made`() {
        val eventual = SmbEventual(naive = "4.0", dev = "0.4", cob = null, uam = null, eventual = "4.4", from = null, minDelta = "0.05")
        val needed = TbrNeeded(
            lowest = "4.4", target = "4.8", isf = "2.2", insulinReq = "-0.36", insulinReqText = "-0.36 U", lowPath = true, lowestIsEventual = true, eventualSum = eventual
        )
        val state = ChipDetailsSamples.tbrHighTemp.copy(calc = TbrCalc(TbrSituation.LOW_TEMP, needed = needed))
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(state, onDismiss = {}) }
        tapAction("→ Eventual BG: the highest end")
        assertShown("→ Eventual BG: the highest end", "0.4")
        compose.onAllNodesWithText("Naive plus dev, then raised", substring = true).onFirst().assertExists()
    }

    @Test
    fun `the dev popup shows three steps and the decision line after the one used`() {
        fun cases(from: Int) = DevCases(
            cases = (0..from).map { DevCase(it, "0.10", "1.0", used = it == from) },
            terms = listOf(DeltaTerm("0.10", DeltaKind.LAST), DeltaTerm("0.20", DeltaKind.SHORT_AVG), DeltaTerm("0.30", DeltaKind.LONG_AVG)),
            scale = DeltaScale(zero = 0.1f, terms = listOf(0.3f, 0.5f, 0.7f), result = 0.3f, limit = 0.3f),
            usedKinds = emptyList(), loser = null,
            mins = listOf(0.3f, 0.5f), minValues = listOf("0.10", "0.20"), minLosers = listOf(DeltaKind.SHORT_AVG, DeltaKind.LONG_AVG)
        )
        val eventual = SmbEventual(naive = "4.0", dev = "1.0", cob = null, uam = null, eventual = "5.0", from = null, minDelta = "0.10", exact = true, cases = cases(0))
        var shown by mutableStateOf(eventual)
        compose.setAapsContent(AapsScreenFixture()) { DevDialog(shown, onDismiss = {}) }
        assertShown("Δ min: 0.10", "Δ min avg: 0.20", "Δ long avg: 0.30", "Δ min used", "With Δ min, dev is 0 or more: the next steps are not needed.")
        shown = eventual.copy(deltaFrom = 2, cases = cases(2))
        compose.waitForIdle()
        assertShown("Δ long avg used")
        compose.onAllNodesWithText("Δ min used").assertCountEquals(0)
    }

    @Test
    fun `the lowest BG of the high temp opens the min step first`() {
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(ChipDetailsSamples.tbrHighTemp, onDismiss = {}) }
        tapAction("Lowest BG calculation")
        assertShown("Lowest value used", "Pred ↓ calculation", "16.0")
    }

    @Test
    fun `cob dialog shows the meals and the sum`() {
        compose.setAapsContent(AapsScreenFixture()) { CobDetailsDialog(ChipDetailsSamples.cob, onDismiss = {}) }
        assertShown("COB: 26(10) g", "6 / 40 g", "20 / 20(10) g", "Absorption per hour", "25 g/h", "0.56", "0.44", "10", "Avg ISF", "g / 5 min", "1.1", "13")
        compose.onNodeWithContentDescription("BG deviations since the first meal, per 5 minutes. Below 0.44, 0.44 is used").assertExists()
    }

    @Test
    fun `the BGI toggle adds its legend entry`() {
        compose.setAapsContent(AapsScreenFixture()) { CobDetailsDialog(ChipDetailsSamples.cob, onDismiss = {}) }
        compose.onAllNodesWithText("BGI (expected BG change from insulin)").assertCountEquals(0)
        compose.onNodeWithText("BGI").performScrollTo().performClick()
        assertShown("BGI (expected BG change from insulin)")
    }

    @Test
    fun `ok closes the dialog`() {
        var dismissed = 0
        compose.setAapsContent(AapsScreenFixture()) { IobDetailsDialog(ChipDetailsSamples.iob, onDismiss = { dismissed++ }) }
        compose.onNodeWithText("OK").performClick()
        assertThat(dismissed).isEqualTo(1)
    }

    @Test
    fun `a tap on max basal shows how it is made`() {
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(ChipDetailsSamples.tbrHighTemp, onDismiss = {}) }
        compose.onAllNodesWithText("max 2.0 U/h").onFirst().performScrollTo().performClick()
        assertShown("Max basal allowed", "Max daily basal", "Current basal", "← used", "2.40")
    }

    @Test
    fun `temp basal dialog shows the smb line and the decision line`() {
        compose.setAapsContent(AapsScreenFixture()) { TbrDetailsDialog(ChipDetailsSamples.tbrHighTemp, onDismiss = {}) }
        assertShown("SMB off: no SMB rule on", "High temp · 2.00 U/h · 30 min", "More insulin is needed.")
    }
}
