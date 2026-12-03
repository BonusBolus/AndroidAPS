package app.aaps.ui.compose.overview.graphs

import androidx.compose.ui.graphics.Color
import app.aaps.core.data.model.TE
import app.aaps.core.interfaces.overview.TherapyEventLook
import app.aaps.core.interfaces.overview.graph.TherapyEventGraphPoint
import app.aaps.core.interfaces.overview.graph.TherapyEventType
import app.aaps.core.ui.compose.icons.IcNote
import app.aaps.core.ui.compose.navigation.LightElementColors
import app.aaps.ui.compose.scenes.SceneIcons
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The colour of each kind of event on the belt, see [beltColor], and the number on joined icons, see [beltCountColor]. */
class BeltColorsTest {

    private val colors = LightElementColors

    @Test
    fun eachGroupHasItsOwnColour() {
        assertEquals(colors.announcement, TE.Type.ANNOUNCEMENT.beltColor(colors))
        assertEquals(colors.exercise, TE.Type.EXERCISE.beltColor(colors))
        assertEquals(colors.question, TE.Type.QUESTION.beltColor(colors))
        listOf(TE.Type.SICKNESS, TE.Type.STRESS, TE.Type.PRE_PERIOD, TE.Type.CORTISONE)
            .forEach { assertEquals(colors.health, it.beltColor(colors), it.name) }
        listOf(TE.Type.FEELING_LOW, TE.Type.FEELING_HIGH).forEach { assertEquals(colors.feeling, it.beltColor(colors), it.name) }
        listOf(TE.Type.FALLING_ASLEEP, TE.Type.WAKING_UP).forEach { assertEquals(colors.sleep, it.beltColor(colors), it.name) }
        assertEquals(colors.alcohol, TE.Type.ALCOHOL.beltColor(colors))
        listOf(TE.Type.CANNULA_CHANGE, TE.Type.SENSOR_CHANGE, TE.Type.PUMP_BATTERY_CHANGE, TE.Type.INSULIN_CHANGE)
            .forEach { assertEquals(colors.deviceMaintenance, it.beltColor(colors), it.name) }
        assertEquals(colors.settingsExport, TE.Type.SETTINGS_EXPORT.beltColor(colors))
    }

    @Test
    fun notesAndEveryOtherTypeAreInTheNoteColour() {
        listOf(TE.Type.NOTE, TE.Type.NONE, TE.Type.BOLUS_WIZARD, TE.Type.APS_OFFLINE)
            .forEach { assertEquals(colors.note, it.beltColor(colors), it.name) }
    }

    @Test
    fun theGroupsCanBeToldApart() {
        val groups = listOf(
            colors.announcement, colors.exercise, colors.note, colors.question, colors.health,
            colors.feeling, colors.sleep, colors.alcohol, colors.deviceMaintenance, colors.settingsExport
        )
        assertEquals(groups.size, groups.distinct().size)
    }

    @Test
    fun anExerciseWithoutADurationIsAnIconNotABar() {
        assertFalse(TherapyEventGraphPoint(0, TherapyEventType.EXERCISE, "Exercise", 0, type = TE.Type.EXERCISE).isBeltBar())
        assertTrue(TherapyEventGraphPoint(0, TherapyEventType.EXERCISE, "Exercise", 60_000, type = TE.Type.EXERCISE).isBeltBar())
        assertTrue(TherapyEventGraphPoint(0, TherapyEventType.GENERAL_WITH_DURATION, "Sick", 60_000, type = TE.Type.SICKNESS).isBeltBar())
        assertFalse(TherapyEventGraphPoint(0, TherapyEventType.ANNOUNCEMENT, "Alarm", 60_000, type = TE.Type.ANNOUNCEMENT).isBeltBar())
    }

    @Test
    fun theNumberIsInTheColourOfItsEventsWhenTheyShareOne() {
        val grey = Color.Gray
        assertEquals(colors.note, beltCountColor(listOf(colors.note, colors.note), grey))
        // Sickness and stress are both health, so the number is in the health colour
        assertEquals(colors.health, beltCountColor(listOf(TE.Type.SICKNESS.beltColor(colors), TE.Type.STRESS.beltColor(colors)), grey))
    }

    @Test
    fun theNumberIsGreyWhenTheEventsAreOfDifferentKinds() {
        val grey = Color.Gray
        assertEquals(grey, beltCountColor(listOf(colors.alcohol, colors.health), grey))
    }

    private fun note(look: TherapyEventLook?, duration: Long = 0) =
        TherapyEventGraphPoint(0, TherapyEventType.GENERAL, "Note", duration, type = TE.Type.NOTE, look = look)

    @Test
    fun aLookColourWinsOverTheTypeColour() {
        assertEquals(Color(0xFF123456), note(TherapyEventLook(color = "#123456")).beltColor(colors))
    }

    @Test
    fun aMissingOrBrokenLookColourFallsBackToTheType() {
        assertEquals(colors.note, note(null).beltColor(colors))
        assertEquals(colors.note, note(TherapyEventLook()).beltColor(colors))
        assertEquals(colors.note, note(TherapyEventLook(color = "red")).beltColor(colors))
        assertEquals(colors.note, note(TherapyEventLook(color = "#12345")).beltColor(colors))
    }

    @Test
    fun aKnownLookIconWinsAndAnUnknownOneFallsBackToTheType() {
        assertEquals(SceneIcons.fromKey("bike").icon, note(TherapyEventLook(icon = "bike")).beltIcon())
        assertEquals(IcNote, note(TherapyEventLook(icon = "no_such_icon")).beltIcon())
        assertEquals(IcNote, note(null).beltIcon())
    }

    @Test
    fun theOpacityOnlyChangesTheBarLine() {
        val event = note(TherapyEventLook(color = "#123456", opacity = 40), duration = 60_000)
        assertEquals(1f, event.beltColor(colors).alpha)
        assertEquals(0.4f, event.beltBarLineColor(colors).alpha, 0.01f)
        // Without a look the bar is as before: the full type colour
        assertEquals(colors.note, note(null, duration = 60_000).beltBarLineColor(colors))
    }

    @Test
    fun theNumberComparesTheColoursWithTheirLooks() {
        val grey = Color.Gray
        val red = TherapyEventLook(color = "#FF0000")
        // Two notes, one with a red look: different colours, so grey
        assertEquals(grey, beltCountColor(listOf(note(null), note(red)).map { it.beltColor(colors) }, grey))
        // A note and an alcohol event, both red: the same colour
        val alcohol = TherapyEventGraphPoint(0, TherapyEventType.GENERAL, "Beer", 0, type = TE.Type.ALCOHOL, look = red)
        assertEquals(Color(0xFFFF0000), beltCountColor(listOf(note(red), alcohol).map { it.beltColor(colors) }, grey))
    }
}
