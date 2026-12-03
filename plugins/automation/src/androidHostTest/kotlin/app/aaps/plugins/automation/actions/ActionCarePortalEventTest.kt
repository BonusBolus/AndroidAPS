package app.aaps.plugins.automation.actions

import app.aaps.core.data.model.GlucoseUnit
import app.aaps.core.data.model.TE
import app.aaps.core.interfaces.db.PersistenceLayer
import app.aaps.core.interfaces.navigation.ElementType
import app.aaps.core.interfaces.overview.TherapyEventLook
import app.aaps.core.ui.CoreUiStrings
import app.aaps.plugins.automation.elements.InputCarePortalMenu
import app.aaps.plugins.automation.elements.InputDuration
import app.aaps.plugins.automation.elements.InputString
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyLong
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.skyscreamer.jsonassert.JSONAssert

class ActionCarePortalEventTest : ActionsTestBase() {

    private lateinit var sut: ActionCarePortalEvent

    @BeforeEach
    fun setup() {
        whenever(dateUtil.now()).thenReturn(0)
        whenever(profileFunction.getUnits()).thenReturn(GlucoseUnit.MGDL)
        runTest {
            whenever(persistenceLayer.insertPumpTherapyEventIfNewByTimestamp(anyOrNull(), anyLong(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull()))
                .thenReturn(PersistenceLayer.TransactionResult())
        }
        sut = ActionCarePortalEvent(aapsLogger, text, { pumpEnactResultProvider() }, persistenceLayer, profileFunction, dateUtil, glucoseStatusProvider, therapyEventLooks, sceneIconResolver)
        sut.cpEvent = InputCarePortalMenu()
        sut.cpEvent.value = InputCarePortalMenu.EventType.NOTE
        sut.note = InputString("Asd")
        sut.duration = InputDuration(5, InputDuration.TimeUnit.MINUTES)
    }

    @Test fun friendlyNameTest() {
        assertThat(sut.friendlyName()).isEqualTo(CoreUiStrings.careportal)
    }

    @Test fun shortDescriptionTest() {
        assertThat(sut.shortDescription()).isEqualTo("Note : Asd")
    }

    @Test fun doActionTest() = runTest {
        val result = sut.doAction()
        assertThat(result.success).isTrue()
    }

    @Test fun hasDialogTest() {
        assertThat(sut.hasDialog()).isTrue()
    }

    @Test fun toJSONTest() {
        JSONAssert.assertEquals(
            """{"data":{"note":"Asd","cpEvent":"NOTE","durationInMinutes":5,"showOnBelt":true,"lookColor":null,"lookOpacity":100,"lookIcon":null},"type":"ActionCarePortalEvent"}""",
            sut.toJSON(),
            true,
        )
    }

    @Test fun fromJSONTest() {
        sut.note = InputString("Asd")
        sut.fromJSON("""{"note":"Asd","cpEvent":"NOTE","durationInMinutes":5}""")
        assertThat(sut.note.value).isEqualTo("Asd")
        assertThat(sut.duration.value).isEqualTo(5)
        assertThat(sut.cpEvent.value).isEqualTo(InputCarePortalMenu.EventType.NOTE)
    }

    /** A rule can record a pump site change, for example after the driver recorded a reservoir change (#4548). */
    @Test fun cannulaChangeIsStoredAsPumpSiteChange() = runTest {
        sut.cpEvent.value = InputCarePortalMenu.EventType.CANNULA_CHANGE

        assertThat(sut.doAction().success).isTrue()

        val stored = argumentCaptor<TE>()
        verify(persistenceLayer).insertPumpTherapyEventIfNewByTimestamp(stored.capture(), anyLong(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
        assertThat(stored.firstValue.type).isEqualTo(TE.Type.CANNULA_CHANGE)
        assertThat(sut.elementType()).isEqualTo(ElementType.CANNULA_CHANGE)
    }

    @Test fun cannulaChangeSurvivesJsonRoundTrip() {
        sut.cpEvent.value = InputCarePortalMenu.EventType.CANNULA_CHANGE
        val restored = ActionCarePortalEvent(aapsLogger, text, { pumpEnactResultProvider() }, persistenceLayer, profileFunction, dateUtil, glucoseStatusProvider, therapyEventLooks, sceneIconResolver)

        restored.fromJSON(Json.parseToJsonElement(sut.toJSON()).jsonObject["data"].toString())

        assertThat(restored.cpEvent.value).isEqualTo(InputCarePortalMenu.EventType.CANNULA_CHANGE)
    }

    @Test fun aRuleSavedBeforeTheOptionIsShownOnTheBelt() {
        sut.look.showOnBelt = false
        sut.fromJSON("""{"note":"Asd","cpEvent":"NOTE","durationInMinutes":5}""")
        assertThat(sut.look.showOnBelt).isTrue()
    }

    @Test fun hiddenFromTheBeltSurvivesJsonRoundTrip() {
        sut.look.showOnBelt = false
        val restored = ActionCarePortalEvent(aapsLogger, text, { pumpEnactResultProvider() }, persistenceLayer, profileFunction, dateUtil, glucoseStatusProvider, therapyEventLooks, sceneIconResolver)

        restored.fromJSON(Json.parseToJsonElement(sut.toJSON()).jsonObject["data"].toString())

        assertThat(restored.look.showOnBelt).isFalse()
    }

    /** Hidden from the belt only: the event is still written, so it still goes to Nightscout. */
    @Test fun aHiddenNoteIsStillWrittenAndMarkedAtItsOwnTime() = runTest {
        whenever(dateUtil.now()).thenReturn(1_000L)
        sut.look.showOnBelt = false

        assertThat(sut.doAction().success).isTrue()

        verify(therapyEventLooks).put(1_000L, TherapyEventLook(hidden = true, source = TherapyEventLook.SOURCE_AUTOMATION))
        val stored = argumentCaptor<TE>()
        verify(persistenceLayer).insertPumpTherapyEventIfNewByTimestamp(stored.capture(), anyLong(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
        assertThat(stored.firstValue.timestamp).isEqualTo(1_000L)
    }

    @Test fun aShownNoteIsNotMarked() = runTest {
        sut.doAction()
        verify(therapyEventLooks, never()).put(anyLong(), any())
    }

    @Test fun aRuleSavedBeforeTheLookHasNoLook() {
        sut.look.color = "#123456"
        sut.look.opacity = 50
        sut.look.icon = "star"
        sut.fromJSON("""{"note":"Asd","cpEvent":"NOTE","durationInMinutes":5,"showOnBelt":false}""")
        assertThat(sut.look.showOnBelt).isFalse()
        assertThat(sut.look.color).isNull()
        assertThat(sut.look.opacity).isEqualTo(100)
        assertThat(sut.look.icon).isNull()
    }

    @Test fun theLookSurvivesJsonRoundTrip() {
        sut.look.color = "#123456"
        sut.look.opacity = 45
        sut.look.icon = "star"
        val restored = ActionCarePortalEvent(aapsLogger, text, { pumpEnactResultProvider() }, persistenceLayer, profileFunction, dateUtil, glucoseStatusProvider, therapyEventLooks, sceneIconResolver)

        restored.fromJSON(Json.parseToJsonElement(sut.toJSON()).jsonObject["data"].toString())

        assertThat(restored.look.color).isEqualTo("#123456")
        assertThat(restored.look.opacity).isEqualTo(45)
        assertThat(restored.look.icon).isEqualTo("star")
    }

    @Test fun aBrokenLookIsReadLeniently() {
        sut.fromJSON("""{"cpEvent":"NOTE","lookColor":"red","lookOpacity":500,"lookIcon":""}""")
        assertThat(sut.look.color).isNull()
        assertThat(sut.look.opacity).isEqualTo(100)
        assertThat(sut.look.icon).isNull()
        sut.fromJSON("""{"cpEvent":"NOTE","lookOpacity":"2"}""")
        assertThat(sut.look.opacity).isEqualTo(10)
    }

    /** One look, at the time of the event, written before the event, with the rule that gave it. */
    @Test fun theLookIsWrittenBeforeTheEventAtItsTime() = runTest {
        whenever(dateUtil.now()).thenReturn(2_000L)
        sut.title = "Gym"
        sut.ruleId = "rule-1"
        sut.look.color = "#123456"
        sut.look.opacity = 45
        sut.look.icon = "star"

        assertThat(sut.doAction().success).isTrue()

        val order = inOrder(therapyEventLooks, persistenceLayer)
        order.verify(therapyEventLooks).put(2_000L, TherapyEventLook(color = "#123456", opacity = 45, icon = "star", source = TherapyEventLook.SOURCE_AUTOMATION, id = "rule-1", name = "Gym"))
        val stored = argumentCaptor<TE>()
        order.verify(persistenceLayer).insertPumpTherapyEventIfNewByTimestamp(stored.capture(), anyLong(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
        assertThat(stored.firstValue.timestamp).isEqualTo(2_000L)
        verify(therapyEventLooks, times(1)).put(anyLong(), any())
    }

    @Test fun hiddenAndLookAreOneLook() = runTest {
        whenever(dateUtil.now()).thenReturn(3_000L)
        sut.look.showOnBelt = false
        sut.look.icon = "star"

        sut.doAction()

        verify(therapyEventLooks).put(3_000L, TherapyEventLook(hidden = true, icon = "star", source = TherapyEventLook.SOURCE_AUTOMATION))
        verify(therapyEventLooks, times(1)).put(anyLong(), any())
    }

    /** The editor shows no look for a cannula change, so a left over one is not used. */
    @Test fun aCannulaChangeGetsNoLook() = runTest {
        sut.cpEvent.value = InputCarePortalMenu.EventType.CANNULA_CHANGE
        sut.look.color = "#123456"

        sut.doAction()

        verify(therapyEventLooks, never()).put(anyLong(), any())
    }

    @Test fun aFailingLookStillWritesTheEvent() = runTest {
        sut.look.color = "#123456"
        whenever(therapyEventLooks.put(anyLong(), any())).thenThrow(IllegalStateException("disk full"))

        assertThat(sut.doAction().success).isTrue()

        verify(persistenceLayer).insertPumpTherapyEventIfNewByTimestamp(any(), anyLong(), anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
    }
}
