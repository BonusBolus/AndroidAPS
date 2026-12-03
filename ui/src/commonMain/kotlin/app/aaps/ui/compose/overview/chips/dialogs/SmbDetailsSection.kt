package app.aaps.ui.compose.overview.chips.dialogs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.aaps.ui.compose.overview.graphs.createPredictionLine
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.UiStrings

/** Basal IOB part of the room bar is drawn as a lighter shade, as in the IOB dialog. */
private const val SMB_ALPHA = 0.5f

/** What the SMB part of the SMB dialog shows. All values are display-ready. */
@Immutable
data class SmbDetailsUiState(
    /** Loop run time, "SMB given: 0.30 U" or why none was given. Shown by the dialog with its own top lines. */
    val lines: List<DialogLine>,
    /** The predictions of this run, the same chart as in the temp basal dialog. */
    val prediction: PredictionChart? = null,
    /** The low BG guard: allowed or blocked. Null when it was not checked (SMB off before it). */
    val guard: SmbGuard? = null,
    /** Notes why SMB was off or held back in this run (settings, max delta, SMB interval). */
    val notes: List<String> = emptyList(),
    /** Step 1, as in the temp basal dialog. */
    val needed: TbrNeeded? = null,
    /** From the insulin needed to the SMB. Null when the SMB part of the algorithm did not run. */
    val chain: SmbChain? = null,
    /** IOB, the SMB and max IOB. Null when not known. */
    val iobRoom: SmbIobRoom? = null,
    /** The SMBs of the last hour. Null when there were none. */
    val timeline: SmbTimeline? = null,
    /** "With this SMB: temp basal 0.00 U/h · 30 min". Empty when no SMB was given or no temp set. */
    val tempLine: String = "",
    /** The reason the algorithm gave, when no sum explains the result. */
    val reason: String = ""
)

/**
 * minGuardBG against the low threshold. Plain numbers in the BG unit. [checked] is false when SMB was
 * already off by the settings or conditions: then the algorithm did not use the guard in this run.
 */
@Immutable
data class SmbGuard(val guardBg: String, val low: String, val allowed: Boolean, val checked: Boolean = true)

/** `needed ÷ 2 = half`, `min( half , max SMB )`, then down to the pump step. Plain numbers in U. */
@Immutable
data class SmbChain(
    val needed: String,
    val half: String,
    val maxSmb: String,
    /** min(half, max SMB), before rounding to the pump step. */
    val limited: String,
    /** True when max SMB cut the half. */
    val cut: Boolean,
    val steps: String,
    val step: String,
    /** The micro bolus the algorithm asked for. */
    val smb: String,
    /** The minutes of basal of max SMB, e.g. "30". */
    val minutes: String,
    /** The current basal of the algorithm in U/h, e.g. "0.60". Empty on a client: then the max SMB sum is not shown. */
    val currentBasal: String,
    /** True when the UAM minutes were used (IOB > COB ÷ IC). */
    val uamMinutes: Boolean,
    /** True when rounding makes the shown numbers not give the next value exactly: "≈". */
    val approx: Boolean = false
)

/** IOB now plus the SMB against max IOB. Fractions 0..1 of the bar. */
@Immutable
data class SmbIobRoom(
    val iobEnd: Float,
    val smbEnd: Float,
    val maxIob: Float,
    /** "room 2.08 U". */
    val room: String,
    /** Screen reader text. */
    val description: String
)

/** SMBs of the last hour: x and height 0..1, and the time labels. */
@Immutable
data class SmbTimeline(val points: List<ChartPoint>, val xTicks: List<ScaleTick>, val yTicks: List<ScaleTick>, val description: String)

/** The SMB details under the top text and the switch of the SMB dialog. Its [SmbDetailsUiState.lines] are shown by the dialog. */
@Composable
fun SmbDetailsSection(state: SmbDetailsUiState) {
    val insulin = AapsTheme.elementColors.insulin
    val limit = MaterialTheme.colorScheme.error
    var info by remember { mutableStateOf<PredictionInfo?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.extraLarge)) {
        HorizontalDivider()
        state.prediction?.let { PredictionSection(it, onInfo = { kind -> info = kind }) }
        val guard = state.guard
        if (guard != null || state.notes.isNotEmpty()) {
            EquationBox {
                guard?.let {
                    val result = when {
                        !it.checked -> UiStrings.chip_details_guard_not_checked
                        it.allowed  -> UiStrings.chip_details_smb_allowed
                        else        -> UiStrings.chip_details_smb_blocked
                    }
                    GuardRow(it.guardBg, it.low, allowed = it.allowed, result = stringResource(result), checked = it.checked)
                }
                state.notes.forEach { EquationNote(it) }
            }
        }
        state.needed?.let { needed -> EquationBox { NeededRow(needed) } }
        state.chain?.let { chain ->
            EquationBox {
                EquationRow {
                    EquationTerm(chain.needed, stringResource(UiStrings.chip_details_needed), insulin)
                    EquationOp(Op.DIVIDE)
                    EquationOp("2")
                    EquationOp(Op.EQUALS)
                    EquationTerm(chain.half, stringResource(UiStrings.chip_details_half), insulin)
                }
                EquationRow {
                    EquationOp(Op.MIN_OPEN)
                    EquationTerm(chain.half, stringResource(UiStrings.chip_details_half), insulin)
                    EquationOp(Op.COMMA)
                    EquationTerm(chain.maxSmb, stringResource(UiStrings.chip_details_max_smb), limit = chain.cut)
                    EquationOp(Op.CLOSE)
                    EquationOp(Op.EQUALS)
                    EquationTerm(chain.limited, stringResource(UiStrings.chip_details_limited))
                }
                EquationRow {
                    EquationTerm(chain.limited, stringResource(UiStrings.chip_details_limited))
                    EquationOp(Op.ARROW)
                    EquationTerm(chain.steps, stringResource(UiStrings.chip_details_steps_of, chain.step))
                    EquationOp(if (chain.approx) Op.APPROX else Op.EQUALS)
                    EquationTerm(chain.smb, stringResource(CoreUiStrings.smb_shortname), insulin, result = true)
                }
                // round( minutes × basal ÷ 60 , 1 ) = max SMB
                if (chain.currentBasal.isNotEmpty()) {
                    EquationRow {
                        EquationTerm(chain.minutes, stringResource(UiStrings.chip_details_minutes))
                        EquationOp(Op.TIMES)
                        EquationTerm(chain.currentBasal, stringResource(CoreUiStrings.basal), AapsTheme.elementColors.tempBasal)
                        EquationOp(Op.DIVIDE)
                        EquationOp("60")
                        EquationOp(Op.APPROX)
                        EquationTerm(chain.maxSmb, stringResource(UiStrings.chip_details_max_smb), result = true)
                    }
                    if (chain.uamMinutes) EquationNote(stringResource(UiStrings.chip_details_uam_minutes))
                }
                EquationNote(stringResource(UiStrings.chip_details_smb_not_max_basal))
            }
        }
        state.iobRoom?.let { room ->
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                SectionHeader(stringResource(UiStrings.chip_details_max_iob), insulin, value = room.room)
                BarTrack(
                    segments = listOf(TrackSegment(0f, room.iobEnd, insulin.copy(alpha = SMB_ALPHA)), TrackSegment(room.iobEnd, room.smbEnd, insulin)),
                    markerFraction = room.maxIob,
                    markerColor = limit,
                    modifier = Modifier.semantics { contentDescription = room.description }
                )
            }
        }
        state.timeline?.let { timeline ->
            Column(verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)) {
                SectionHeader(stringResource(UiStrings.chip_details_last_smbs), insulin, unit = stringResource(CoreUiStrings.insulin_unit_shortname))
                // One dot per SMB at its amount, as the prediction dots of the overview
                val dots = remember(insulin) { createPredictionLine(insulin) }
                DetailsChart(
                    series = listOf(ChartSeries(timeline.points, dots)),
                    xTicks = timeline.xTicks,
                    yTicks = timeline.yTicks,
                    description = timeline.description,
                    marks = timeline.points.map { ChartMark(it, insulin, size = 4.dp) }
                )
            }
        }
        if (state.tempLine.isNotEmpty()) EquationNote(state.tempLine)
        if (state.reason.isNotEmpty()) ReasonBox(state.reason)
    }
    info?.let { PredictionInfoDialog(it, state.prediction?.naive, onDismiss = { info = null }) }
}
