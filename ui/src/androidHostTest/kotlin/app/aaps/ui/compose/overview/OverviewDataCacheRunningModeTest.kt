package app.aaps.ui.compose.overview

import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.TE
import app.aaps.core.data.pump.defs.PumpDescription
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.configuration.Config
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.db.ProcessedTbrEbData
import app.aaps.core.interfaces.iob.GlucoseStatusProvider
import app.aaps.core.interfaces.iob.IobCobCalculator
import app.aaps.core.interfaces.logging.AAPSLogger
import app.aaps.core.interfaces.nsclient.ProcessedDeviceStatusData
import app.aaps.core.interfaces.overview.TherapyEventLook
import app.aaps.core.interfaces.overview.TherapyEventLooks
import app.aaps.core.interfaces.overview.graph.GraphConfig
import app.aaps.core.interfaces.overview.graph.GraphConfigRepository
import app.aaps.core.interfaces.overview.graph.TimeRange
import app.aaps.core.interfaces.plugin.ActivePlugin
import app.aaps.core.interfaces.profile.ProfileFunction
import app.aaps.core.interfaces.profile.ProfileUtil
import app.aaps.core.interfaces.pump.PumpWithConcentration
import app.aaps.core.interfaces.resources.TextResolver
import app.aaps.core.interfaces.rx.bus.RxBus
import app.aaps.core.interfaces.ui.UiRestartImpl
import app.aaps.core.interfaces.utils.DateUtil
import app.aaps.core.interfaces.utils.DecimalFormatter
import app.aaps.core.interfaces.utils.Translator
import app.aaps.core.interfaces.utils.TrendCalculator
import app.aaps.core.interfaces.utils.fabric.FabricPrivacy
import app.aaps.core.interfaces.workflow.CalculationSignals
import app.aaps.core.keys.interfaces.Preferences
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.timeout
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/**
 * What the running mode chip is given when no running mode is stored.
 *
 * On the master that is not a guess: the loop runs in RM.DEFAULT_MODE then, so the chip must show it.
 * Showing "unknown" there broke the setup wizard E2E test, which opens the running mode menu from a
 * chip that says "loop". On a client nothing is known until a record is synced, so null is correct.
 *
 * runBlocking, not runTest: the cache works on the real IO dispatcher, which virtual time cannot reach.
 */
internal class OverviewDataCacheRunningModeTest {

    private val persistenceLayer: PersistenceLayer = mock()
    private val config: Config = mock()
    private val dateUtil: DateUtil = mock()
    private val activePlugin: ActivePlugin = mock()
    private val translator: Translator = mock()
    private val therapyEventLooks: TherapyEventLooks = mock()

    private lateinit var sut: OverviewDataCacheImpl

    @BeforeEach
    fun setUp() {
        whenever(dateUtil.now()).thenReturn(NOW)
        val graphConfigRepository: GraphConfigRepository = mock()
        whenever(graphConfigRepository.graphConfigFlow).thenReturn(MutableStateFlow(GraphConfig()))
        val signals: CalculationSignals = mock()
        whenever(signals.progress).thenReturn(MutableStateFlow(100))
        val iobCobCalculator: IobCobCalculator = mock()
        sut = OverviewDataCacheImpl(
            aapsLogger = mock<AAPSLogger>(),
            persistenceLayer = persistenceLayer,
            processedTbrEbData = mock<ProcessedTbrEbData>(),
            profileUtil = mock<ProfileUtil>(),
            profileFunction = mock<ProfileFunction>(),
            preferences = mock<Preferences>(),
            graphConfigRepository = graphConfigRepository,
            dateUtil = dateUtil,
            trendCalculator = mock<TrendCalculator>(),
            iobCobCalculatorProvider = { iobCobCalculator },
            glucoseStatusProvider = mock<GlucoseStatusProvider>(),
            loop = mock<Loop>(),
            config = config,
            processedDeviceStatusData = mock<ProcessedDeviceStatusData>(),
            rxBus = mock<RxBus>(),
            activePlugin = activePlugin,
            decimalFormatter = mock<DecimalFormatter>(),
            translator = translator,
            rh = mock<TextResolver>(),
            uiRestart = UiRestartImpl(),
            therapyEventLooks = therapyEventLooks,
            fabricPrivacy = mock<FabricPrivacy>(),
            signals = signals,
            // No database observers: the refresh below is the only reader under test.
            observeDatabase = false
        )
    }

    @Test
    fun `master with nothing stored shows the default mode`() = runBlocking<Unit> {
        whenever(config.AAPSCLIENT).thenReturn(false)
        // What PersistenceLayerImpl.getRunningModeActiveAt answers for an empty table.
        whenever(persistenceLayer.getRunningModeActiveAt(any())).thenReturn(RM(timestamp = 0, mode = RM.DEFAULT_MODE, duration = 0))

        sut.refreshRunningMode()

        val shown = withTimeout(5_000) { sut.runningModeFlow.filterNotNull().first() }
        assertThat(shown.mode).isEqualTo(RM.DEFAULT_MODE)
        verify(persistenceLayer, never()).getRunningModeActiveAtOrNull(any())
    }

    @Test
    fun `master shows the stored mode`() = runBlocking<Unit> {
        whenever(config.AAPSCLIENT).thenReturn(false)
        whenever(persistenceLayer.getRunningModeActiveAt(any())).thenReturn(RM(timestamp = NOW, mode = RM.Mode.OPEN_LOOP, duration = 0))

        sut.refreshRunningMode()

        assertThat(withTimeout(5_000) { sut.runningModeFlow.filterNotNull().first() }.mode).isEqualTo(RM.Mode.OPEN_LOOP)
    }

    @Test
    fun `client with nothing stored shows nothing rather than a disabled loop`() = runBlocking<Unit> {
        whenever(config.AAPSCLIENT).thenReturn(true)
        whenever(persistenceLayer.getRunningModeActiveAtOrNull(any())).thenReturn(null)

        sut.refreshRunningMode()

        verify(persistenceLayer, timeout(5_000)).getRunningModeActiveAtOrNull(any())
        // The default-filling read must not be used on a client: it would claim "loop disabled".
        verify(persistenceLayer, never()).getRunningModeActiveAt(any())
        assertThat(sut.runningModeFlow.value).isNull()
    }

    @Test
    fun `client shows a synced mode`() = runBlocking<Unit> {
        whenever(config.AAPSCLIENT).thenReturn(true)
        whenever(persistenceLayer.getRunningModeActiveAtOrNull(any())).thenReturn(RM(timestamp = NOW, mode = RM.Mode.CLOSED_LOOP, duration = 0))

        sut.refreshRunningMode()

        assertThat(withTimeout(5_000) { sut.runningModeFlow.filterNotNull().first() }.mode).isEqualTo(RM.Mode.CLOSED_LOOP)
    }

    @Test
    fun `therapy events carry their look by timestamp, a hidden one too`() = runBlocking<Unit> {
        val pump: PumpWithConcentration = mock()
        whenever(pump.pumpDescription).thenReturn(PumpDescription())
        whenever(activePlugin.activePump).thenReturn(pump)
        whenever(persistenceLayer.getBolusesFromTimeToTime(any(), any(), any())).thenReturn(emptyList())
        whenever(persistenceLayer.getCarbsFromTimeToTimeExpanded(any(), any(), any())).thenReturn(emptyList())
        whenever(persistenceLayer.getExtendedBolusesStartingFromTimeToTime(any(), any(), any())).thenReturn(emptyList())
        whenever(persistenceLayer.getValidCalibrationEntriesSince(any())).thenReturn(emptyList())
        whenever(persistenceLayer.getTherapyEventDataFromToTime(any(), any())).thenReturn(
            listOf(NOW - 3_000, NOW - 2_000, NOW - 1_000).map { TE(timestamp = it, type = TE.Type.NOTE, glucoseUnit = GlucoseUnit.MGDL) }
        )
        whenever(translator.translate(any<TE.Type>())).thenReturn("Note")
        val red = TherapyEventLook(color = "#FF0000")
        whenever(therapyEventLooks.all()).thenReturn(mapOf(NOW - 2_000 to red, NOW - 1_000 to TherapyEventLook(hidden = true)))

        sut.updateTimeRange(TimeRange(fromTime = NOW - 3_600_000, toTime = NOW, endTime = NOW))

        val events = withTimeout(5_000) { sut.treatmentGraphFlow.first { it.therapyEvents.isNotEmpty() } }.therapyEvents
        // A hidden event stays in the data, so a finger stick at the same moment can never go missing: only the belt leaves it out
        assertThat(events.map { it.timestamp to it.look }).containsExactly(NOW - 3_000 to null, NOW - 2_000 to red, NOW - 1_000 to TherapyEventLook(hidden = true)).inOrder()
        // Read once for all events of a refresh, not once per event
        verify(therapyEventLooks, times(1)).all()
    }

    private companion object {

        const val NOW = 1_000_000_000L
    }
}
