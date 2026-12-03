package app.aaps.core.ui.compose

import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** How a look colour is stored and read back, see [toLookHex] and [lookColorOf], and the custom colour sliders. */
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
}
