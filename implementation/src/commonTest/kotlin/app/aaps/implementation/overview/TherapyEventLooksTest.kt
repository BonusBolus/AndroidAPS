package app.aaps.implementation.overview

import app.aaps.core.interfaces.overview.TherapyEventLook
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The looks JSON of [TherapyEventLooksImpl]: writing a look, reading it back, cleaning up, and broken data. */
class TherapyEventLooksTest {

    private val day = 24 * 60 * 60 * 1000L
    private val now = 200 * day
    private val hidden = TherapyEventLook(hidden = true)

    @Test
    fun aHiddenEventIsReadBack() {
        assertEquals(mapOf(now to hidden), looksIn(withLook("{}", now, hidden, now)))
    }

    @Test
    fun aFullLookIsReadBack() {
        val look = TherapyEventLook(color = "#2E7D32", opacity = 45, icon = "bike", source = TherapyEventLook.SOURCE_SCENE, id = "s1", name = "Sport")
        assertEquals(look, looksIn(withLook("{}", now, look, now))[now])
    }

    @Test
    fun writingKeepsTheOtherEvents() {
        val json = withLook(withLook("{}", now - day, hidden, now), now, hidden, now)
        assertEquals(setOf(now - day, now), looksIn(json).keys)
    }

    @Test
    fun looksOlderThan30DaysAreRemovedOnTheNextWrite() {
        val json = withLook(withLook("{}", now - 31 * day, hidden, now - 31 * day), now, hidden, now)
        assertEquals(setOf(now), looksIn(json).keys)
    }

    /** A broken look must never hide an event by mistake: what cannot be read is shown. */
    @Test
    fun brokenDataHidesNothing() {
        assertTrue(looksIn("not json").isEmpty())
        assertTrue(looksIn("[1,2]").isEmpty())
        assertTrue(looksIn("""{"x":{"hidden":true},"5":"y"}""").isEmpty())
        assertFalse(looksIn("""{"6":{"hidden":"maybe"}}""").getValue(6).hidden)
        assertEquals(setOf(now), looksIn(withLook("not json", now, hidden, now)).keys)
    }

    @Test
    fun aBadColourOrOpacityFallsBackToTheEventType() {
        val look = looksIn("""{"7":{"color":"red","opacity":500}}""").getValue(7)
        assertEquals(null, look.color)
        assertEquals(100, look.opacity)
        assertFalse(look.isVisual)
    }

    /** Hidden alone never goes to Nightscout, so who gave it is not kept: a frequent rule stays small. */
    @Test
    fun aHiddenOnlyLookKeepsJustHidden() {
        val json = withLook("{}", now, TherapyEventLook(hidden = true, source = TherapyEventLook.SOURCE_AUTOMATION, id = "rule-1", name = "Rule"), now)
        assertEquals(mapOf(now to hidden), looksIn(json))
        assertEquals("{\"$now\":{\"hidden\":true}}", json)
    }

    @Test
    fun theDefaultValueHasNoLooks() {
        assertTrue(looksIn("{}").isEmpty())
        assertTrue(looksIn("").isEmpty())
    }
}
