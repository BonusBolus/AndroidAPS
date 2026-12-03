package app.aaps.core.ui.compose

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How a look colour is stored and read back, see [toLookHex] and [lookColorOf], and the custom colour wheel. */
class LookColorTest {

    @Test
    fun aColourIsStoredWithoutItsAlpha() {
        assertEquals("#2E7D32", Color(0x802E7D32).toLookHex())
        assertEquals("#000000", Color.Black.toLookHex())
    }

    @Test
    fun aStoredColourReadsBackFullyOpaque() {
        assertEquals(Color(0xFF2E7D32), lookColorOf("#2E7D32"))
        assertEquals(Color(0xFF2E7D32), lookColorOf(Color(0xFF2E7D32).toLookHex()))
    }

    @Test
    fun aBrokenColourIsNone() {
        listOf(null, "", "red", "#12345", "#GGGGGG", "2E7D32A").forEach { assertNull(lookColorOf(it), it.toString()) }
    }

    @Test
    fun theSlidersStartAtTheColourTheyChange() {
        for (color in listOf(Color(0xFF2E7D32), Color(0xFFC94367), Color(0xFF337BD0), Color.White, Color.Black)) {
            val (h, s, v) = color.toHsv().toList()
            val back = Color.hsv(h, s, v)
            assertTrue(abs(color.red - back.red) < 0.01f && abs(color.green - back.green) < 0.01f && abs(color.blue - back.blue) < 0.01f, color.toLookHex())
        }
    }

    /** Right of the centre is red, below it (screen y goes down) is 90 degrees on, the rim is full colour. */
    @Test
    fun aPointOnTheWheelGivesItsHueAndSaturation() {
        fun check(dx: Float, dy: Float, hue: Float, saturation: Float) {
            val (h, s) = wheelHueSaturation(dx, dy, 100f)
            assertEquals(hue, h, 0.01f)
            assertEquals(saturation, s, 0.01f)
        }
        check(100f, 0f, 0f, 1f)
        check(0f, 50f, 90f, 0.5f)
        check(0f, -100f, 270f, 1f)
        // Outside the wheel still picks the rim; the centre is grey
        check(300f, 0f, 0f, 1f)
        check(0f, 0f, 0f, 0f)
    }
}
