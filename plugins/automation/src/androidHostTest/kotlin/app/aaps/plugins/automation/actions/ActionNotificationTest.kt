package app.aaps.plugins.automation.actions

import app.aaps.core.data.model.TE
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.notifications.NotificationId
import app.aaps.core.interfaces.overview.TherapyEventLook
import app.aaps.core.interfaces.overview.TherapyEventLooks
import app.aaps.core.interfaces.scenes.SceneIconResolver
import app.aaps.core.ui.CoreUiStrings
import app.aaps.plugins.automation.AutomationStringsValues
import app.aaps.plugins.automation.elements.InputString
import app.aaps.shared.tests.TestBaseWithProfile
import app.aaps.shared.tests.generatedTextResolver
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.Mock
import org.mockito.Mockito.mockingDetails
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.skyscreamer.jsonassert.JSONAssert

class ActionNotificationTest : TestBaseWithProfile() {

    @Mock lateinit var persistenceLayer: PersistenceLayer
    @Mock lateinit var therapyEventLooks: TherapyEventLooks
    @Mock lateinit var sceneIconResolver: SceneIconResolver

    /** Real English, so the expected description is the wording the user reads. */
    private val text = generatedTextResolver("automation" to AutomationStringsValues::textOf)

    private lateinit var sut: ActionNotification


    @BeforeEach
    fun setup() {
        runTest {
            whenever(persistenceLayer.insertPumpTherapyEventIfNewByTimestamp(any(), any(), any(), any(), any(), any()))
                .thenReturn(PersistenceLayer.TransactionResult())
        }

        sut = ActionNotification(aapsLogger, text, { pumpEnactResultProvider() }, rxBus, notificationManager, persistenceLayer, dateUtil, therapyEventLooks, sceneIconResolver)
    }

    @Test fun friendlyNameTest() {
        assertThat(sut.friendlyName()).isEqualTo(CoreUiStrings.notification)
    }

    @Test fun shortDescriptionTest() {
        sut.text = InputString("Asd")
        assertThat(sut.shortDescription()).isEqualTo("Notification: Asd")
    }

    @Test fun doActionTest() = runTest {
        val result = sut.doAction()
        assertThat(result.success).isTrue()
    }

    @Test fun hasDialogTest() {
        assertThat(sut.hasDialog()).isTrue()
    }

    @Test fun toJSONTest() {
        sut.text = InputString("Asd")
        JSONAssert.assertEquals(
            """{"data":{"text":"Asd","showOnBelt":true,"lookColor":null,"lookOpacity":100,"lookIcon":null},"type":"ActionNotification"}""",
            sut.toJSON(),
            true,
        )
    }

    @Test fun fromJSONTest() {
        sut.text = InputString("Asd")
        sut.fromJSON("""{"text":"Asd"}""")
        assertThat(sut.text.value).isEqualTo("Asd")
    }

    @Test fun aRuleSavedBeforeTheLookIsShownAsBefore() {
        sut.fromJSON("""{"text":"Asd"}""")
        assertThat(sut.look.showOnBelt).isTrue()
        assertThat(sut.look.color).isNull()
        assertThat(sut.look.opacity).isEqualTo(100)
        assertThat(sut.look.icon).isNull()
    }

    @Test fun theLookSurvivesJsonRoundTrip() {
        sut.text = InputString("Asd")
        sut.look.showOnBelt = false
        sut.look.color = "#ABCDEF"
        sut.look.opacity = 30
        sut.look.icon = "star"
        val restored = ActionNotification(aapsLogger, text, { pumpEnactResultProvider() }, rxBus, notificationManager, persistenceLayer, dateUtil, therapyEventLooks, sceneIconResolver)

        restored.fromJSON(Json.parseToJsonElement(sut.toJSON()).jsonObject["data"].toString())

        assertThat(restored.text.value).isEqualTo("Asd")
        assertThat(restored.look.showOnBelt).isFalse()
        assertThat(restored.look.color).isEqualTo("#ABCDEF")
        assertThat(restored.look.opacity).isEqualTo(30)
        assertThat(restored.look.icon).isEqualTo("star")
    }

    @Test fun aPlainNotificationWritesNoLook() = runTest {
        sut.text = InputString("Asd")
        sut.doAction()
        verify(therapyEventLooks, never()).put(anyLong(), any())
        assertNotified("Asd")
    }

    /** Hidden and coloured: one look, before the announcement, at the announcement's own time. */
    @Test fun theLookIsWrittenBeforeTheAnnouncementAtItsTime() = runTest {
        whenever(dateUtil.now()).thenReturn(5_000L)
        sut.text = InputString("Asd")
        sut.title = "Low"
        sut.look.showOnBelt = false
        sut.look.color = "#ABCDEF"

        assertThat(sut.doAction().success).isTrue()

        val order = inOrder(therapyEventLooks, persistenceLayer)
        order.verify(therapyEventLooks).put(5_000L, TherapyEventLook(hidden = true, color = "#ABCDEF", source = TherapyEventLook.SOURCE_AUTOMATION, name = "Low"))
        val stored = argumentCaptor<TE>()
        order.verify(persistenceLayer).insertPumpTherapyEventIfNewByTimestamp(stored.capture(), any(), any(), any(), anyOrNull(), any())
        assertThat(stored.firstValue.timestamp).isEqualTo(5_000L)
        assertThat(stored.firstValue.type).isEqualTo(TE.Type.ANNOUNCEMENT)
        verify(therapyEventLooks, times(1)).put(anyLong(), any())
    }

    @Test fun aFailingLookStillNotifiesAndWritesTheAnnouncement() = runTest {
        sut.text = InputString("Asd")
        sut.look.icon = "star"
        whenever(therapyEventLooks.put(anyLong(), any())).thenThrow(IllegalStateException("disk full"))

        assertThat(sut.doAction().success).isTrue()

        assertNotified("Asd")
        verify(persistenceLayer).insertPumpTherapyEventIfNewByTimestamp(any(), any(), any(), any(), anyOrNull(), any())
    }

    /** The phone notification as before. Checked by its arguments, because post has overloads with defaults. */
    private fun assertNotified(message: String) {
        val posted = mockingDetails(notificationManager).invocations.filter { it.method.name == "post" }
        assertThat(posted.map { it.arguments[0] to it.arguments[1] }).containsExactly(NotificationId.AUTOMATION_MESSAGE to message)
    }
}
