package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.*
import org.junit.Test

class RemoteControlsTest {
    @Test
    fun togglesRespectActualPlayback() {
        for (code in listOf(0, 6, 7)) {
            assertEquals(MediaAction.PAUSE, mediaAction(code, true))
            assertEquals(MediaAction.PLAY, mediaAction(code, false))
        }
        assertArrayEquals(bytes(254, 234, 16, 6, 123, 0), playerState(false))
        assertArrayEquals(bytes(254, 234, 16, 6, 123, 1), playerState(true))
    }

    @Test
    fun otherButtonsNeverTogglePlayback() {
        assertEquals(MediaAction.PREVIOUS, mediaAction(1, true))
        assertEquals(MediaAction.NEXT, mediaAction(2, false))
        assertEquals(MediaAction.LOUDER, mediaAction(4, false))
        assertEquals(MediaAction.QUIETER, mediaAction(5, true))
        for (code in listOf(3, 8, 255)) assertNull(mediaAction(code, true))
    }

    @Test
    fun cameraEnterShutterAndExit() {
        val events = mutableListOf<Int>()
        val frames = FrameReader()
        frames.feed(cameraMode(true) + bytes(254, 234, 32, 7, 83, 14, 0)) { code, data ->
            if (code == 102 || (code == 83 && cameraExit(data))) events.add(code)
        }
        assertEquals(listOf(102, 83), events)
        assertArrayEquals(bytes(254, 234, 16, 6, 83, 14), cameraMode(false))
        assertFalse(cameraExit(bytes(14)))
        assertFalse(cameraExit(bytes(1, 0)))
    }

    @Test
    fun savedGrantMatchesOneWatchAndFirmwareOnly() {
        val key = controlKey("A", "MOYOUNG-V3", "1")
        assertNotNull(key)
        for (other in
            listOf(
                controlKey("B", "MOYOUNG-V3", "1"),
                controlKey("A", "MOYOUNG-V2", "1"),
                controlKey("A", "MOYOUNG-V3", "2"),
                controlKey("A", "MOYOUNG-V3", null),
                null,
            )) {
            assertFalse(RestorePlan().shouldAuthorize(other, key))
        }
        assertFalse(RestorePlan().shouldAuthorize(null, null))
        assertNull(controlKey("A", "unknown", "1"))
        assertNull(controlKey(null, "MOYOUNG", "1"))
        val plan = RestorePlan()
        assertTrue(plan.shouldAuthorize(key, key))
        assertFalse(plan.shouldAuthorize(key, key))
    }

    @Test
    fun forwardingNeedsFreshLimitAndExplicitOptIn() {
        val plan = RestorePlan()
        assertFalse(plan.consumeLimit(true, true))
        assertFalse(plan.requestLimit(false, true))
        assertFalse(plan.requestLimit(true, false))
        assertFalse(plan.consumeLimit(true, true))
        assertTrue(plan.requestLimit(true, true))
        assertFalse(plan.consumeLimit(true, false))
        assertTrue(plan.requestLimit(true, true))
        assertFalse(plan.consumeLimit(false, true))
        assertTrue(plan.requestLimit(true, true))
        assertTrue(plan.consumeLimit(true, true))
        assertFalse(plan.consumeLimit(true, true))
        assertFalse(RestorePlan().consumeLimit(true, true))
    }
}
