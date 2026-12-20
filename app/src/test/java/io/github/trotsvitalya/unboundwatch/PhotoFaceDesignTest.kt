package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.*
import org.junit.Test

class PhotoFaceDesignTest {
    @Test
    fun cropCoversTheDialAndClampsDrag() {
        val crop = FaceCrop(zoom = 1.5f)
        val dragged = crop.move(1200f, -1000f, 900, 600, 240f)
        val preview = dragged.placement(900, 600, 240f)
        assertEquals(.6f, preview.scale, .0001f)
        assertEquals(150f, preview.x, .0001f)
        assertEquals(-60f, preview.y, .0001f)
        val export = dragged.placement(900, 600, 466f)
        assertEquals(preview.x / 240f, export.x / 466f, .0001f)
        assertEquals(preview.y / 240f, export.y / 466f, .0001f)
    }

    @Test
    fun quarterTurnSwapsTheAxisAvailableForDragging() {
        val rotated = FaceCrop(horizontal = 1f, vertical = -1f, turns = 1)
        val placement = rotated.placement(900, 600, 240f)
        assertEquals(.4f, placement.scale, .0001f)
        assertEquals(0f, placement.x, .0001f)
        assertEquals(-60f, placement.y, .0001f)
    }

    @Test
    fun parsesOnlyOpaqueSixDigitColors() {
        assertEquals(0xff04a8fe.toInt(), parseFaceColor(" #04a8fE "))
        assertEquals(0xff000000.toInt(), parseFaceColor("000000"))
        assertNull(parseFaceColor("#520"))
        assertNull(parseFaceColor("#ffffff80"))
        assertNull(parseFaceColor("#ffzz00"))
    }
}
