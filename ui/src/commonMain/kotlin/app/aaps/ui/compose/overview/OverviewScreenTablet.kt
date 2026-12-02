package app.aaps.ui.compose.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.aaps.core.data.model.ActiveSceneState
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TT
import app.aaps.core.interfaces.overview.graph.TbrState
import app.aaps.core.interfaces.overview.IsfStep
import app.aaps.core.ui.compose.AapsSpacing
import app.aaps.core.ui.compose.LocalAapsScale
import app.aaps.core.ui.compose.AapsTheme
import app.aaps.core.ui.compose.LocalConfig
import app.aaps.core.ui.compose.navigation.NavigationRequest
import app.aaps.core.ui.compose.preference.PreferenceSubScreenDef
import app.aaps.ui.compose.main.TempTargetChipState
import app.aaps.ui.compose.manageSheet.ManageViewModel
import app.aaps.ui.compose.overview.aapsClient.AapsClientStatusCard
import app.aaps.ui.compose.overview.chips.ChipsViewModel
import app.aaps.ui.compose.overview.graphs.GraphViewModel
import app.aaps.ui.compose.overview.graphs.GraphsSection
import app.aaps.ui.compose.overview.statusLights.StatusViewModel
import app.aaps.ui.compose.scenes.ActiveSceneBanner

/**
 * Tablet variant of the overview screen.
 *
 * Differs from [OverviewScreenSplit] (phone landscape) by a [LargeClock] above the chips, which carries
 * the age of the BG reading, so the BG circle leaves its own age line out. At night a tablet is a clock
 * and BG display. The split layout has no large clock: it is lower than 600 dp.
 */
@Composable
fun OverviewScreenTablet(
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
    runningMode: RM.Mode?,
    runningModeText: String,
    runningModeRemaining: String,
    runningModeProgress: Float,
    runningModeSceneManaged: Boolean = false,
    tbrState: TbrState,
    tbrText: String = "",
    tbrProgress: Float = 0f,
    smbEnabled: Boolean,
    smbMaxMinutes: Int = 0,
    isSimpleMode: Boolean,
    graphViewModel: GraphViewModel,
    chipsViewModel: ChipsViewModel,
    manageViewModel: ManageViewModel,
    statusViewModel: StatusViewModel,
    statusLightsDef: PreferenceSubScreenDef,
    onNavigate: (NavigationRequest) -> Unit,
    onTbrChipClick: () -> Unit,
    onSmbChipClick: () -> Unit,
    onIobChipClick: () -> Unit,
    onCobChipClick: () -> Unit,
    /** Opens the autosens details. Null: the old sensitivity text dialog. */
    onAutosensChipClick: () -> Unit,
    /** Opens the variable ISF details. Null: the old sensitivity text dialog. */
    onIsfChipClick: () -> Unit,
    /** Long press on the target chip: opens the target details. Null: no long press. */
    onTargetChipLongClick: (() -> Unit)?,
    paddingValues: PaddingValues,
    activeSceneState: ActiveSceneState? = null,
    sceneExpired: Boolean = false,
    activeSceneChainTargetName: String? = null,
    onEndScene: () -> Unit = {},
    onDismissScene: () -> Unit = {},
    endSceneEnabled: Boolean = true,
    commandsAllowed: Boolean = true,
    formatDuration: (Long) -> String = { ms -> "${(ms / 60000L).toInt()}m" },
    /** The "time to eat" bar, under the scene bar. */
    eatReminderBanner: @Composable () -> Unit = {},
    /** Height of the bars drawn over the content in preview mode; both columns need it as extra space at their end. */
    overlaidBarsHeight: Dp = 0.dp,
    onScrollAtTopChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val config = LocalConfig.current
    val bgInfoState by graphViewModel.bgInfoState.collectAsStateWithLifecycle()
    val sensitivityUiState by chipsViewModel.sensitivityUiState.collectAsStateWithLifecycle()
    val iobUiState by chipsViewModel.iobUiState.collectAsStateWithLifecycle()
    val cobUiState by chipsViewModel.cobUiState.collectAsStateWithLifecycle()
    val statusState by statusViewModel.uiState.collectAsStateWithLifecycle()

    var statusExpanded by rememberSaveable { mutableStateOf(true) }
    val leftScrollState = rememberScrollState()
    val rightScrollState = rememberScrollState()
    ReportScrollAtTop(leftScrollState, rightScrollState, onScrollAtTopChange = onScrollAtTopChange)

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(paddingValues)
    ) {
        ActiveSceneBanner(
            activeState = activeSceneState,
            expired = sceneExpired,
            chainTargetName = activeSceneChainTargetName,
            onEndClick = onEndScene,
            onDismiss = onDismissScene,
            endEnabled = endSceneEnabled,
            formatDuration = formatDuration
        )
        eatReminderBanner()

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = AapsSpacing.small)
        ) {
            // Left column — clock (top row), BG + chips row, status, NS card. Own scroll.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .revealTopChromeOnPull(
                        atTop = { leftScrollState.value == 0 && rightScrollState.value == 0 },
                        onReveal = { onScrollAtTopChange(true) }
                    )
                    .verticalScroll(leftScrollState)
                    .padding(end = AapsSpacing.small),
                verticalArrangement = Arrangement.spacedBy(AapsSpacing.small)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AapsSpacing.small),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OverviewLoopAndBgColumn(
                        bgInfo = bgInfoState.bgInfo,
                        timeAgoText = bgInfoState.timeAgoText,
                        circleSize = AapsSpacing.bgCircleSize * LocalAapsScale.current,
                        loopSmbRow = {
                            OverviewLoopSmbRow(
                                runningMode = runningMode,
                                runningModeText = runningModeText,
                                runningModeRemaining = runningModeRemaining,
                                runningModeProgress = runningModeProgress,
                                runningModeSceneManaged = runningModeSceneManaged,
                                smbEnabled = smbEnabled,
                                smbMaxMinutes = smbMaxMinutes,
                                onNavigate = onNavigate,
                                onSmbChipClick = onSmbChipClick,
                                commandsAllowed = commandsAllowed
                            )
                        },
                        showTimeAgo = false
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = AapsSpacing.medium)
                    ) {
                        LargeClock(
                            bgTimestamp = bgInfoState.bgInfo?.timestamp,
                            maxFontSize = 73.sp,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OverviewChipsColumn(
                            profileName = profileName,
                            isProfileModified = isProfileModified,
                            profileProgress = profileProgress,
                            profileSceneManaged = profileSceneManaged,
                            tempTargetText = tempTargetText,
                            profileTargetText = profileTargetText,
                            tempTargetStep = tempTargetStep,
                            tempTargetState = tempTargetState,
                            tempTargetProgress = tempTargetProgress,
                            tempTargetReason = tempTargetReason,
                            tempTargetSceneManaged = tempTargetSceneManaged,
                            tbrState = tbrState,
                            tbrText = tbrText,
                            tbrProgress = tbrProgress,
                            iobUiState = iobUiState,
                            cobUiState = cobUiState,
                            sensitivityUiState = sensitivityUiState,
                            onTbrChipClick = onTbrChipClick,
                            onIobChipClick = onIobChipClick,
                            onCobChipClick = onCobChipClick,
                            onAutosensChipClick = onAutosensChipClick,
                            onIsfChipClick = onIsfChipClick,
                            onTargetChipLongClick = onTargetChipLongClick,
                            onNavigate = onNavigate,
                            commandsAllowed = commandsAllowed
                        )
                    }
                }

                // On a client, the client status card comes before the status lights
                if (config.AAPSCLIENT) {
                    val nsClientStatus by graphViewModel.nsClientStatusFlow.collectAsStateWithLifecycle()
                    val flavorTint = when {
                        config.AAPSCLIENT3 -> AapsTheme.generalColors.flavorClient3Tint
                        config.AAPSCLIENT2 -> AapsTheme.generalColors.flavorClient2Tint
                        else               -> AapsTheme.generalColors.flavorClient1Tint
                    }
                    AapsClientStatusCard(
                        statusData = nsClientStatus,
                        flavorTint = flavorTint
                    )
                }

                OverviewStatusSection(
                    sensorStatus = statusState.sensorStatus,
                    insulinStatus = statusState.insulinStatus,
                    cannulaStatus = statusState.cannulaStatus,
                    batteryStatus = statusState.batteryStatus,
                    showFill = statusState.showFill,
                    showPumpBatteryChange = statusState.showPumpBatteryChange,
                    commandsAllowed = commandsAllowed,
                    onNavigate = onNavigate,
                    statusLightsDef = statusLightsDef,
                    expanded = statusExpanded,
                    onExpandedChange = { statusExpanded = it }
                )
                // The QuickLaunch toolbar is centred over both columns, so this one needs space at its end too,
                // like the graphs column has
                Spacer(Modifier.height(AapsSpacing.fabClearance + overlaidBarsHeight))
            }

            // Right column — graphs, own scroll
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .revealTopChromeOnPull(
                        atTop = { leftScrollState.value == 0 && rightScrollState.value == 0 },
                        onReveal = { onScrollAtTopChange(true) }
                    )
                    .verticalScroll(rightScrollState)
                    .padding(start = AapsSpacing.small)
            ) {
                GraphsSection(
                    graphViewModel = graphViewModel, isSimpleMode = isSimpleMode, iobText = iobUiState.text, cobText = cobUiState.text,
                    overlaidBarsHeight = overlaidBarsHeight
                )
            }
        }
    }
}
