package app.aaps.ui.compose.overview.graphs

import kotlin.test.Test
import kotlin.test.assertEquals

/** In which row of the belt bars and icons are drawn, see [beltBarRows] and [beltIconRow]. Times in minutes (x). */
class BeltRowsTest {

    @Test
    fun aSceneThatFollowsAnotherOneGoesOneRowLower() {
        assertEquals(listOf(BELT_ROW_HIGH, BELT_ROW_LOW), beltBarRows(listOf(0.0..60.0, 60.0..120.0)))
    }

    @Test
    fun aThirdSceneInARowGoesBackUp() {
        assertEquals(listOf(BELT_ROW_HIGH, BELT_ROW_LOW, BELT_ROW_HIGH), beltBarRows(listOf(0.0..60.0, 70.0..120.0, 130.0..200.0)))
    }

    @Test
    fun aBarFarFromTheOneBeforeStaysHigh() {
        assertEquals(listOf(BELT_ROW_HIGH, BELT_ROW_HIGH), beltBarRows(listOf(0.0..60.0, 200.0..260.0)))
    }

    @Test
    fun aBarThatStartsWhileTheOneBeforeRunsTakesTheOtherRow() {
        assertEquals(listOf(BELT_ROW_HIGH, BELT_ROW_LOW), beltBarRows(listOf(0.0..120.0, 30.0..60.0)))
    }

    @Test
    fun anIconIsAboveALowBarAndBelowAHighOne() {
        val bars = listOf(0.0..60.0, 60.0..120.0)
        val rows = beltBarRows(bars)
        assertEquals(BELT_ROW_LOW, beltIconRow(30.0, bars, rows))
        assertEquals(BELT_ROW_HIGH, beltIconRow(90.0, bars, rows))
        // No bar at that time: the middle, where the icons always were
        assertEquals(BELT_ROW_LOW, beltIconRow(300.0, bars, rows))
    }
}
