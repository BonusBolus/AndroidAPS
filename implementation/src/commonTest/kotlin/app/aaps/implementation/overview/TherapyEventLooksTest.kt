package app.aaps.implementation.overview

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The looks JSON of [TherapyEventLooksImpl]: hiding an event, reading it back, cleaning up, and broken data. */
class TherapyEventLooksTest {

    private val day = 24 * 60 * 60 * 1000L
    private val now = 200 * day

    @Test
    fun aHiddenEventIsReadBack() {
        val json = withHidden("{}", now, now)
        assertEquals(setOf(now), hiddenIn(json))
    }

    @Test
    fun hidingKeepsTheOtherEvents() {
        val json = withHidden(withHidden("{}", now - day, now), now, now)
        assertEquals(setOf(now - day, now), hiddenIn(json))
    }

    @Test
    fun looksOlderThan90DaysAreRemovedOnTheNextWrite() {
        val json = withHidden(withHidden("{}", now - 91 * day, now - 91 * day), now, now)
        assertEquals(setOf(now), hiddenIn(json))
    }

    @Test
    fun brokenDataHidesNothingAndIsReplacedOnTheNextWrite() {
        assertTrue(hiddenIn("not json").isEmpty())
        assertTrue(hiddenIn("[1,2]").isEmpty())
        assertTrue(hiddenIn("""{"x":{"hidden":true},"5":"y","6":{"hidden":"maybe"}}""").isEmpty())
        assertEquals(setOf(now), hiddenIn(withHidden("not json", now, now)))
    }

    @Test
    fun theDefaultValueHidesNothing() {
        assertTrue(hiddenIn("{}").isEmpty())
        assertTrue(hiddenIn("").isEmpty())
    }
}
