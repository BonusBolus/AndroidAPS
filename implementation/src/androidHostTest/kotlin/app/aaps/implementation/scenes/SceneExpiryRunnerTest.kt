package app.aaps.implementation.scenes

import app.aaps.core.data.model.ActiveSceneState
import app.aaps.core.data.model.RM
import app.aaps.core.data.model.Scene
import app.aaps.core.data.model.SceneEndAction
import app.aaps.core.interfaces.aps.Loop
import app.aaps.core.interfaces.configuration.InitProgress
import app.aaps.core.objects.workflow.WorkOutcome
import app.aaps.core.ui.CoreUiStrings
import app.aaps.shared.tests.TestBaseWithProfile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.Mock
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doSuspendableAnswer
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

/**
 * Was `SceneExpiryWorkerTest`. The body it covers is now [SceneExpiryRunner] in commonMain, so the test
 * no longer has to build a `WorkerParameters` or compare `ListenableWorker.Result` values - it names the
 * outcome the work reports instead.
 */
class SceneExpiryRunnerTest : TestBaseWithProfile() {

    @Mock lateinit var activeSceneManager: ActiveSceneManager
    @Mock lateinit var sceneExecutor: SceneExecutor
    @Mock lateinit var sceneRepository: SceneRepository
    @Mock lateinit var loop: Loop

    private fun runner() =
        SceneExpiryRunner(
            aapsLogger, activeSceneManager, sceneExecutor, sceneRepository,
            loop, activePlugin, profileFunction, baseText, notificationManager, config, dateUtil
        )

    /** A real timed state, for the overdue check, which reads the times. */
    private fun timedState(activatedAt: Long, durationMs: Long): ActiveSceneState {
        val scene: Scene = mock {
            on { name } doReturn "MyScene"
            on { id } doReturn "s1"
            on { endAction } doReturn SceneEndAction.Notification
        }
        return ActiveSceneState(scene = scene, activatedAt = activatedAt, durationMs = durationMs)
    }

    private fun stateWithEndAction(action: SceneEndAction): ActiveSceneState {
        val scene: Scene = mock {
            on { name } doReturn "MyScene"
            on { id } doReturn "s1"
            on { endAction } doReturn action
        }
        return mock { on { this.scene } doReturn scene }
    }

    @BeforeEach
    fun setup() {
        whenever(config.appInitialized).thenReturn(true)
    }

    @Test
    fun `no active state skips without expiry`() = runTest {
        whenever(activeSceneManager.getActiveState()).thenReturn(null)

        val outcome = runner().run("MyScene")

        assertThat(outcome).isInstanceOf(WorkOutcome.Skipped::class.java)
        verify(sceneExecutor, never()).onExpiry()
    }

    @Test
    fun `already expired skips without re-running onExpiry`() = runTest {
        whenever(activeSceneManager.getActiveState()).thenReturn(mock<ActiveSceneState>())
        whenever(activeSceneManager.isExpired()).thenReturn(true)

        val outcome = runner().run("MyScene")

        assertThat(outcome).isInstanceOf(WorkOutcome.Skipped::class.java)
        verify(sceneExecutor, never()).onExpiry()
    }

    /**
     * The gate that used to be `Result.retry()`. It has to stay a retry and not become a skip or a
     * failure: this run is the only thing that ends the scene, so dropping it leaves the scene's temp
     * target and profile switch applied with nothing left to remove them.
     */
    @Test
    fun `an app that has not finished starting asks to be run again`() = runTest {
        whenever(config.appInitialized).thenReturn(false)
        // awaitInitialized() waits on this flow when init has not finished. One that never reports done
        // is an app that never comes up, so the wait runs out - on runTest's virtual clock, at once.
        whenever(config.initProgressFlow).thenReturn(MutableStateFlow(InitProgress(done = false)))

        val outcome = runner().run("MyScene")

        assertThat(outcome).isInstanceOf(WorkOutcome.Retry::class.java)
        verify(sceneExecutor, never()).onExpiry()
    }

    @Test
    fun `non-chain end action runs onExpiry without chaining`() = runTest {
        val state = stateWithEndAction(SceneEndAction.Notification)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)

        val outcome = runner().run("MyScene")

        assertThat(outcome).isEqualTo(WorkOutcome.Success)
        verify(sceneExecutor).onExpiry()
        verify(sceneRepository, never()).getScene(any())
        // The banner says the scene ended and has to be closed anyway, so there is nothing to post.
        verifyNoInteractions(notificationManager)
    }

    @Test
    fun `chain to deleted target runs onExpiry and looks up target`() = runTest {
        val state = stateWithEndAction(SceneEndAction.ChainScene("target"))
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)
        whenever(sceneRepository.getScene("target")).thenReturn(null)

        val outcome = runner().run("MyScene")

        assertThat(outcome).isEqualTo(WorkOutcome.Success)
        verify(sceneExecutor).onExpiry()
        verify(sceneRepository).getScene("target")
        // The follow-up is gone. That goes on the banner, not into a second thing to confirm.
        verify(activeSceneManager).setChainSkipReason(baseText.gs(CoreUiStrings.scene_chain_skipped_deleted))
        verifyNoInteractions(notificationManager)
    }

    /** A replacing scene that should start [resumeId] again when it ends. */
    private fun resumingState(action: SceneEndAction, resumeId: String, resumeEndsAt: Long?): ActiveSceneState {
        val scene: Scene = mock {
            on { name } doReturn "MyScene"
            on { id } doReturn "s1"
            on { endAction } doReturn action
        }
        return ActiveSceneState(scene = scene, activatedAt = now - 60_000, durationMs = 30_000, resumeSceneId = resumeId, resumeEndsAt = resumeEndsAt)
    }

    private suspend fun readyToStart(): Scene {
        val prev: Scene = mock {
            on { name } doReturn "Prev"
            on { isEnabled } doReturn true
        }
        whenever(sceneRepository.getScene("prev")).thenReturn(prev)
        whenever(loop.runningMode()).thenReturn(RM.Mode.CLOSED_LOOP)
        whenever(profileFunction.getProfile()).thenReturn(effectiveProfile)
        whenever(sceneExecutor.activate(any(), any(), any())).thenReturn(SceneExecutionResult(success = true))
        return prev
    }

    @Test
    fun `the replaced scene starts again for the time it had left`() = runTest {
        val state = resumingState(SceneEndAction.Notification, "prev", now + 90 * 60_000L + 30_000L)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)
        val prev = readyToStart()

        runner().run("MyScene")

        verify(sceneExecutor).onExpiry()
        // Rounded down, so it never runs past its original end. Not resumed a second level.
        verify(sceneExecutor).activate(eq(prev), eq(90), eq(false))
    }

    @Test
    fun `a replaced scene with no end starts again with no end`() = runTest {
        val state = resumingState(SceneEndAction.Notification, "prev", null)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)
        val prev = readyToStart()

        runner().run("MyScene")

        verify(sceneExecutor).activate(eq(prev), eq(0), eq(false))
    }

    @Test
    fun `a replaced scene whose end has passed is not started again`() = runTest {
        val state = resumingState(SceneEndAction.Notification, "prev", now + 30_000L)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)

        runner().run("MyScene")

        verify(sceneExecutor).onExpiry()
        verify(sceneExecutor, never()).activate(any(), any(), any())
    }

    // Its end has passed, so what would have happened at that end happens now: its chain starts.
    @Test
    fun `a replaced scene whose end has passed starts its own chain`() = runTest {
        val state = resumingState(SceneEndAction.Notification, "prev", now + 30_000L)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)
        val prev: Scene = mock { on { endAction } doReturn SceneEndAction.ChainScene("next") }
        val next: Scene = mock {
            on { isEnabled } doReturn true
            on { defaultDurationMinutes } doReturn 45
        }
        whenever(sceneRepository.getScene("prev")).thenReturn(prev)
        whenever(sceneRepository.getScene("next")).thenReturn(next)
        whenever(loop.runningMode()).thenReturn(RM.Mode.CLOSED_LOOP)
        whenever(profileFunction.getProfile()).thenReturn(effectiveProfile)
        whenever(sceneExecutor.activate(any(), any(), any())).thenReturn(SceneExecutionResult(success = true))

        runner().run("MyScene")

        verify(sceneExecutor).activate(eq(next), eq(45), eq(false))
        verify(sceneExecutor, never()).activate(eq(prev), any(), any())
    }

    @Test
    fun `a replaced scene is not started while the loop is paused`() = runTest {
        val state = resumingState(SceneEndAction.Notification, "prev", null)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)
        readyToStart()
        whenever(loop.runningMode()).thenReturn(RM.Mode.DISCONNECTED_PUMP)

        runner().run("MyScene")

        verify(sceneExecutor, never()).activate(any(), any(), any())
        verify(activeSceneManager).setChainSkipReason(any())
    }

    // The loop check ended the scene and resumed another one. The scene's own late run must not end that one.
    @Test
    fun `a late run for another scene does not end the active one`() = runTest {
        val state = stateWithEndAction(SceneEndAction.Notification)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)

        val outcome = runner().run("OtherScene")

        assertThat(outcome).isInstanceOf(WorkOutcome.Skipped::class.java)
        verify(sceneExecutor, never()).onExpiry()
    }

    @Test
    fun `a chain set on the scene wins over resuming`() = runTest {
        val state = resumingState(SceneEndAction.ChainScene("target"), "prev", null)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)
        whenever(sceneRepository.getScene("target")).thenReturn(null)

        runner().run("MyScene")

        verify(sceneRepository).getScene("target")
        verify(sceneRepository, never()).getScene("prev")
    }

    /**
     * The scheduled end is a job that Android can keep waiting for quota, while the loop goes on. The
     * loop's check must end a scene whose time is over, so the loop does not dose with its SMB setting.
     */
    @Test
    fun `an overdue scene is ended by the loop check`() = runTest {
        val state = timedState(activatedAt = now - 60_000, durationMs = 30_000)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)

        runner().endIfOverdue()

        verify(sceneExecutor).onExpiry()
    }

    @Test
    fun `a scene that is still running is left alone by the loop check`() = runTest {
        val state = timedState(activatedAt = now - 10_000, durationMs = 30_000)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)

        runner().endIfOverdue()

        verify(sceneExecutor, never()).onExpiry()
    }

    /** A scene with no end time only ends by hand. */
    @Test
    fun `a scene with no end time is left alone by the loop check`() = runTest {
        val state = timedState(activatedAt = now - 3_600_000, durationMs = 0)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(false)

        runner().endIfOverdue()

        verify(sceneExecutor, never()).onExpiry()
    }

    @Test
    fun `an ended scene is not ended again by the loop check`() = runTest {
        val state = timedState(activatedAt = now - 60_000, durationMs = 30_000)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenReturn(true)

        runner().endIfOverdue()

        verify(sceneExecutor, never()).onExpiry()
    }

    /**
     * Both callers end the scene once between them, whichever comes first. A second end would start a
     * chained scene a second time.
     */
    @Test
    fun `the loop check and the scheduled end end a scene once`() = runTest {
        var expired = false
        val state = timedState(activatedAt = now - 60_000, durationMs = 30_000)
        whenever(activeSceneManager.getActiveState()).thenReturn(state)
        whenever(activeSceneManager.isExpired()).thenAnswer { expired }
        whenever(sceneExecutor.onExpiry()).doSuspendableAnswer { expired = true }
        val sut = runner()

        sut.endIfOverdue()
        val outcome = sut.run("MyScene")

        verify(sceneExecutor).onExpiry()
        assertThat(outcome).isInstanceOf(WorkOutcome.Skipped::class.java)
    }
}
