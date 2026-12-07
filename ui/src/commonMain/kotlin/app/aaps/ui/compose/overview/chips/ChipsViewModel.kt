package app.aaps.ui.compose.overview.chips

import androidx.compose.runtime.Stable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.aaps.core.interfaces.InterfacesStrings
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.overview.SensitivityOverview
import app.aaps.core.interfaces.overview.graph.OverviewDataCache
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.utils.DecimalFormatter
import app.aaps.core.objects.extensions.round
import app.aaps.core.ui.CoreUiStrings
import app.aaps.core.ui.extensions.displayText
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import app.aaps.ui.compose.overview.chips.dialogs.AutosensDetailsBuilder
import app.aaps.ui.compose.overview.chips.dialogs.AutosensDetailsUiState
import app.aaps.ui.compose.overview.chips.dialogs.CobDetailsBuilder
import app.aaps.ui.compose.overview.chips.dialogs.CobDetailsUiState
import app.aaps.ui.compose.overview.chips.dialogs.IobDetailsBuilder
import app.aaps.ui.compose.overview.chips.dialogs.IobDetailsUiState
import app.aaps.ui.compose.overview.chips.dialogs.IsfDetailsBuilder
import app.aaps.ui.compose.overview.chips.dialogs.IsfDetailsUiState
import app.aaps.ui.compose.overview.chips.dialogs.SmbDetailsBuilder
import app.aaps.ui.compose.overview.chips.dialogs.SmbDetailsUiState
import app.aaps.ui.compose.overview.chips.dialogs.TargetDetailsBuilder
import app.aaps.ui.compose.overview.chips.dialogs.TargetDetailsUiState
import app.aaps.ui.compose.overview.chips.dialogs.TbrDetailsBuilder
import app.aaps.ui.compose.overview.chips.dialogs.TbrDetailsUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Stable
@AssistedInject
class ChipsViewModel(
    @Assisted cache: OverviewDataCache,
    private val iobCobCalculator: IobCobCalculator,
    private val loop: Loop,
    private val config: Config,
    private val persistenceLayer: PersistenceLayer,
    private val sensitivityOverview: SensitivityOverview,
    private val rh: TextResolver,
    private val decimalFormatter: DecimalFormatter,
    private val autosensDetailsBuilder: AutosensDetailsBuilder,
    private val isfDetailsBuilder: IsfDetailsBuilder,
    private val targetDetailsBuilder: TargetDetailsBuilder,
    private val iobDetailsBuilder: IobDetailsBuilder,
    private val tbrDetailsBuilder: TbrDetailsBuilder,
    private val cobDetailsBuilder: CobDetailsBuilder,
    private val smbDetailsBuilder: SmbDetailsBuilder
) : ViewModel() {

    private val cache = cache

    @AssistedFactory
    interface Factory {

        fun create(cache: OverviewDataCache): ChipsViewModel
    }

    private val iobCobTicker = flow {
        while (true) {
            emit(Unit)
            delay(150_000L) // 2.5 minutes
        }
    }.shareIn(viewModelScope, SharingStarted.WhileSubscribed(5000), replay = 1)

    val iobUiState: StateFlow<IobUiState> = iobCobTicker.combine(cache.iobGraphFlow) { _, _ ->
        val bolusIob = iobCobCalculator.calculateIobFromBolus().round()
        val basalIob = iobCobCalculator.calculateIobFromTempBasalsIncludingConvertedExtended().round()
        val total = bolusIob.iob + basalIob.basaliob
        IobUiState(
            text = rh.gs(InterfacesStrings.format_insulin_units, total),
            iobTotal = total
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = IobUiState()
    )

    val cobUiState: StateFlow<CobUiState> = iobCobTicker.combine(cache.cobGraphFlow) { _, _ ->
        val cobInfo = iobCobCalculator.getCobInfo("ChipsViewModel COB")
        var cobText = cobInfo.displayText(rh, decimalFormatter)
            ?: rh.gs(CoreUiStrings.value_unavailable_short)
        var carbsReq = 0

        val constraintsProcessed = loop.lastRun?.constraintsProcessed
        val lastRun = loop.lastRun
        if (config.APS && constraintsProcessed != null && lastRun != null) {
            if (constraintsProcessed.carbsReq > 0) {
                val lastCarbsTime = persistenceLayer.getNewestCarbs()?.timestamp ?: 0L
                if (lastCarbsTime < lastRun.lastAPSRun) {
                    cobText = rh.gs(CoreUiStrings.value_with_unit, cobText, rh.gs(CoreUiStrings.value_with_unit, constraintsProcessed.carbsReq.toString(), rh.gs(CoreUiStrings.required)))
                }
                carbsReq = constraintsProcessed.carbsReq
            }
        }

        CobUiState(text = cobText, carbsReq = carbsReq, cobValue = cobInfo.displayCob ?: 0.0)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = CobUiState()
    )

    // The IOB graph is published before the loop runs in the same calculation chain, so on its
    // own it would show the previous loop's ratio and variable ISF. Predictions are published
    // right after the loop ran on the master, and right after a device status came in on a
    // client, so they carry the fresh values on both sides.
    val sensitivityUiState: StateFlow<SensitivityUiState> = combine(iobCobTicker, cache.iobGraphFlow, cache.predictionsFlow) { _, _, _ ->
        buildSensitivityUiState()
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = SensitivityUiState()
    )

    private suspend fun buildSensitivityUiState(): SensitivityUiState {
        // Worked out in one place for the chip, its dialog and the watch - see SensitivityOverview
        val data = sensitivityOverview.build()
        return SensitivityUiState(
            asText = data.asText,
            algorithmAutosens = data.algorithmAutosens,
            isfFrom = data.isfFrom,
            isfTo = data.isfTo,
            wizardIsf = data.wizardIsf,
            isfStep = data.isfStep,
            ratio = data.ratio,
            isEnabled = data.isEnabled,
            hasData = data.hasData
        )
    }

    private val _details = MutableStateFlow<ChipDetails?>(null)

    /** The open chip detail dialog, null when none is open. */
    val details: StateFlow<ChipDetails?> = _details.asStateFlow()

    private var detailsJob: Job? = null

    private fun showDetails(build: suspend () -> ChipDetails) {
        detailsJob?.cancel()
        // Built again after each loop run while the dialog is open (the predictions are published right after it),
        // so an open dialog never shows an old run. Off the main thread: the autosens and COB builders take the
        // autosens data lock, which the calculation also holds.
        detailsJob = viewModelScope.launch {
            cache.predictionsFlow.collectLatest { _details.value = withContext(Dispatchers.Default) { build() } }
        }
    }

    fun showAutosensDetails() = showDetails { ChipDetails.Autosens(autosensDetailsBuilder.build()) }
    fun showIsfDetails() = showDetails { ChipDetails.Isf(isfDetailsBuilder.build()) }
    fun showTargetDetails() = showDetails { ChipDetails.Target(targetDetailsBuilder.build()) }
    fun showIobDetails() = showDetails { ChipDetails.Iob(iobDetailsBuilder.build()) }
    fun showTbrDetails() = showDetails { ChipDetails.Tbr(tbrDetailsBuilder.build(cache.basalGraphFlow.value)) }
    fun showCobDetails() = showDetails { ChipDetails.Cob(cobDetailsBuilder.build()) }

    fun dismissDetails() {
        detailsJob?.cancel()
        _details.value = null
    }

    private val _smbDetails = MutableStateFlow<SmbDetailsUiState?>(null)

    /** The SMB details shown in the SMB dialog, under its status text. */
    val smbDetails: StateFlow<SmbDetailsUiState?> = _smbDetails.asStateFlow()

    private var smbDetailsJob: Job? = null

    fun loadSmbDetails() {
        smbDetailsJob?.cancel()
        // Built again after each loop run while the SMB dialog is open, as the chip dialogs
        smbDetailsJob = viewModelScope.launch { cache.predictionsFlow.collectLatest { _smbDetails.value = smbDetailsBuilder.build() } }
    }

    fun clearSmbDetails() {
        smbDetailsJob?.cancel()
        _smbDetails.value = null
    }
}

/** Which chip detail dialog is open, with its content. */
sealed interface ChipDetails {

    data class Autosens(val state: AutosensDetailsUiState) : ChipDetails
    data class Isf(val state: IsfDetailsUiState) : ChipDetails
    data class Target(val state: TargetDetailsUiState) : ChipDetails
    data class Iob(val state: IobDetailsUiState) : ChipDetails
    data class Tbr(val state: TbrDetailsUiState) : ChipDetails
    data class Cob(val state: CobDetailsUiState) : ChipDetails
}
