package app.aaps.ui.compose.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TT
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.overview.IsfStep
import app.aaps.core.interfaces.overview.graph.BgInfoData
import app.aaps.core.interfaces.overview.graph.TbrState
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.LocalClientRole
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.stringResource
import app.aaps.ui.compose.main.TempTargetChipState
import app.aaps.ui.compose.overview.chips.AutosensChip
import app.aaps.ui.compose.overview.chips.CobUiState
import app.aaps.ui.compose.overview.chips.IobChip
import app.aaps.ui.compose.overview.chips.IobCobChipsRow
import app.aaps.ui.compose.overview.chips.IobUiState
import app.aaps.ui.compose.overview.chips.ProfileChip
import app.aaps.ui.compose.overview.chips.RunningModeChip
import app.aaps.ui.compose.overview.chips.SensitivityUiState
import app.aaps.ui.compose.overview.chips.SmbChip
import app.aaps.ui.compose.overview.chips.TbrChip
import app.aaps.ui.compose.overview.chips.TempTargetChip

/** Width of [BgInfoSection] with a circle of [circleSize]: the circle and its padding on both sides. */
fun bgSectionWidth(circleSize: Dp): Dp = circleSize + AapsSpacing.small * 2

/**
 * The loop mode chip and the SMB chip, above the BG circle. The SMB
 * chip keeps its own width and the loop chip takes the rest, so the row is exactly as wide as the circle and
 * ends where the chips beside the circle start.
 */
@Composable
fun OverviewLoopSmbRow(
    runningMode: RM.Mode?,
    runningModeText: String,
    runningModeRemaining: String,
    runningModeProgress: Float,
    runningModeSceneManaged: Boolean = false,
    smbEnabled: Boolean = false,
    smbMaxMinutes: Int = 0,
    onNavigate: (NavigationRequest) -> Unit,
    onSmbChipClick: () -> Unit,
    // The running mode chip opens a mutating screen - its click is disabled on an unpaired client (same
    // MASTER_OR_PAIRED_CLIENT gate as nav/Manage), while the chip stays visible as status.
    commandsAllowed: Boolean = true,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small)
    ) {
        if (runningModeText.isNotEmpty()) {
            RunningModeChip(
                mode = runningMode,
                text = runningModeText,
                progress = runningModeProgress,
                remaining = runningModeRemaining,
                sceneManaged = runningModeSceneManaged,
                enabled = commandsAllowed && LocalClientRole.current.allows(ElementType.RUNNING_MODE.role),
                onClick = { onNavigate(NavigationRequest.Element(ElementType.RUNNING_MODE)) },
                modifier = Modifier.weight(1f)
            )
        }
        // Its own chip, not part of the loop mode: a tap shows what limits SMB.
        SmbChip(allowed = smbEnabled, maxMinutes = smbMaxMinutes, onClick = onSmbChipClick)
    }
}

/**
 * The BG circle with the loop mode and SMB chips above it. The column is as wide as the circle, so the
 * chips beside it start right where the SMB chip ends.
 */
@Composable
fun OverviewLoopAndBgColumn(
    bgInfo: BgInfoData?,
    timeAgoText: String,
    circleSize: Dp,
    loopSmbRow: @Composable () -> Unit,
    showTimeAgo: Boolean = true,
    /** Progress of the calculation after a new reading, 0..1, 0 = none. Drawn as a ring inside the BG ring. */
    updateProgress: Float = 0f,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.width(bgSectionWidth(circleSize)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        loopSmbRow()
        BgInfoSection(
            bgInfo = bgInfo,
            timeAgoText = timeAgoText,
            size = circleSize,
            showTimeAgo = showTimeAgo,
            updateProgress = updateProgress,
            // The trend triangles reach past the ring: down, so an up arrow clears the loop and SMB chips, and
            // left (into the row padding), so a flat arrow clears the IOB chip. No arrow points left.
            modifier = Modifier
                .padding(top = AapsSpacing.small)
                .offset(x = -(AapsSpacing.small + AapsSpacing.extraSmall))
        )
    }
}

/**
 * The chips beside the BG circle:
 * - profile, over the whole width
 * - temp basal, temp target
 * - IOB, COB
 * - autosens, ISF
 *
 * Temp basal, IOB and autosens get the same width, so temp target, COB and ISF do too and the last three
 * rows line up. The reserved block (`ReservedChip`) is not shown for now; it goes back after the temp
 * basal chip when its value comes.
 */
@Composable
fun OverviewChipsColumn(
    profileName: String,
    isProfileModified: Boolean,
    profileProgress: Float,
    profileSceneManaged: Boolean = false,
    tempTargetText: String,
    profileTargetText: String = "",
    tempTargetStep: IsfStep = IsfStep.SAME,
    tempTargetState: TempTargetChipState,
    tempTargetProgress: Float,
    tempTargetReason: TT.Reason?,
    tempTargetSceneManaged: Boolean = false,
    tbrState: TbrState,
    tbrText: String = "",
    tbrProgress: Float = 0f,
    iobUiState: IobUiState,
    cobUiState: CobUiState,
    sensitivityUiState: SensitivityUiState,
    onNavigate: (NavigationRequest) -> Unit,
    onTbrChipClick: () -> Unit,
    onIobChipClick: () -> Unit,
    onCobChipClick: () -> Unit,
    /** Opens the autosens details. */
    onAutosensChipClick: () -> Unit,
    /** Opens the variable ISF details. */
    onIsfChipClick: () -> Unit,
    /** Long press on the target chip: opens the target details. Null: no long press. */
    onTargetChipLongClick: (() -> Unit)?,
    // The temp target chip opens a mutating screen - its click is disabled on an unpaired client, while the
    // chip stays visible as status.
    commandsAllowed: Boolean = true,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        ProfileChip(
            profileName = profileName.ifEmpty { stringResource(CoreUiStrings.no_profile_set) },
            isModified = isProfileModified,
            progress = profileProgress,
            onClick = { onNavigate(NavigationRequest.Element(ElementType.PROFILE_MANAGEMENT)) },
            sceneManaged = profileSceneManaged,
            isNoProfile = profileName.isEmpty(),
            // Stays clickable even on an unpaired client: profile management opens read-only there,
            // so this is a view affordance, not a command one (unlike the running-mode / TT chips).
            modifier = Modifier.fillMaxWidth()
        )
        AlignedChipRows(
            tbrChip = { width ->
                TbrChip(
                    state = tbrState,
                    text = tbrText,
                    progress = tbrProgress,
                    onClick = onTbrChipClick,
                    modifier = if (width != null) Modifier.width(width) else Modifier
                )
            },
            tempTargetChip = if (tempTargetText.isEmpty()) null else ({ modifier ->
                TempTargetChip(
                    targetText = tempTargetText,
                    profileTargetText = profileTargetText,
                    tempTargetStep = tempTargetStep,
                    state = tempTargetState,
                    progress = tempTargetProgress,
                    reason = tempTargetReason,
                    modifier = modifier,
                    onClick = { onNavigate(NavigationRequest.Element(ElementType.TEMP_TARGET_MANAGEMENT)) },
                    sceneManaged = tempTargetSceneManaged,
                    onLongClick = onTargetChipLongClick,
                    enabled = commandsAllowed && LocalClientRole.current.allows(ElementType.TEMP_TARGET_MANAGEMENT.role)
                )
            }),
            iobUiState = iobUiState,
            cobUiState = cobUiState,
            sensitivityUiState = sensitivityUiState,
            onIobChipClick = onIobChipClick,
            onCobChipClick = onCobChipClick,
            onAutosensChipClick = onAutosensChipClick,
            onIsfChipClick = onIsfChipClick
        )
    }
}

/**
 * Temp basal/temp target above IOB/COB above autosens/ISF. Temp basal, IOB and autosens all get the width of
 * the widest of the three, so temp target, COB and ISF, which take the rest of their rows, are equally wide
 * as well. [tbrChip] gets that width (null while it is only measured); [tempTargetChip] gets the modifier
 * that gives it the rest of the row.
 */
@Composable
private fun AlignedChipRows(
    tbrChip: @Composable (width: Dp?) -> Unit,
    tempTargetChip: (@Composable (modifier: Modifier) -> Unit)?,
    iobUiState: IobUiState,
    cobUiState: CobUiState,
    sensitivityUiState: SensitivityUiState,
    onIobChipClick: () -> Unit,
    onCobChipClick: () -> Unit,
    onAutosensChipClick: () -> Unit,
    onIsfChipClick: () -> Unit
) {
    SubcomposeLayout(modifier = Modifier.fillMaxWidth()) { constraints ->
        // Only measured, never placed: the width each of the three chips needs on one line.
        val leftWidth = subcompose("leftWidth") {
            tbrChip(null)
            IobChip(state = iobUiState, onClick = {}, showIcon = true)
            AutosensChip(state = sensitivityUiState, onClick = {})
        }.maxOf { it.maxIntrinsicWidth(constraints.maxHeight) }.toDp()
        val rows = subcompose("rows") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AapsSpacing.small)
                ) {
                    // Capped at half the row, as IobCobChipsRow caps IOB, so the columns still line up
                    tbrChip(minOf(leftWidth, ((constraints.maxWidth - AapsSpacing.small.roundToPx()) / 2).coerceAtLeast(0).toDp()))
                    tempTargetChip?.invoke(Modifier.weight(1f))
                }
                IobCobChipsRow(
                    iobUiState = iobUiState,
                    cobUiState = cobUiState,
                    onIobChipClick = onIobChipClick,
                    onCobChipClick = onCobChipClick,
                    iobMinWidth = leftWidth
                )
                SensitivityChipBlock(
                    state = sensitivityUiState,
                    onAutosensChipClick = onAutosensChipClick,
                    onIsfChipClick = onIsfChipClick,
                    autosensMinWidth = leftWidth,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }.single().measure(constraints)
        layout(rows.width, rows.height) { rows.place(0, 0) }
    }
}
