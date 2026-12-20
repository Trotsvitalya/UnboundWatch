package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.*
import org.junit.Test

class WatchLinkTest {
    private val weather = WatchLink.weather("Київ", 3, -8, List(7) { Triple(3, -10, 2) })
    private val modern = WatchLink("MOYOUNG-V3", 517, true)
    private val legacy = WatchLink("MOYOUNG", 23, true)

    @Test
    fun noWritesBeforeReadiness() {
        val ping = Protocol.command(97)
        for (link in
            listOf(
                WatchLink(),
                WatchLink("other", 517, true),
                modern.copy(subscribed = false),
                modern.copy(mtu = 23),
                modern.copy(mtu = 0),
                modern.copy(mtu = 518),
            )) {
            assertNull(link.encode(ping))
            assertNull(link.encode(weather.first()))
        }
        assertEquals(16, legacy.encode(ping)!![2].u())
    }

    @Test
    fun noLongOrSensitiveLegacyCommands() {
        assertNull(legacy.encode(Protocol.command(65, 128, 65)))
        assertNull(legacy.encode(Protocol.command(68, 0, 65)))
        assertNull(legacy.encode(Protocol.frame(154, ByteArray(58))))
        assertTrue(weather.all { legacy.encode(it) == null })
        assertNull(legacy.textFrame("X20", 128, 100))
    }

    @Test
    fun mtuRoundingAndHeader() {
        assertEquals(244, modern.capacity)
        assertEquals(180, modern.copy(mtu = 185).capacity)
        assertEquals(24, modern.copy(mtu = 29).capacity)
        assertEquals(20, legacy.copy(mtu = 517).capacity)
        for (mtu in 23..517) {
            val link = WatchLink("MOYOUNG-V2", mtu, true)
            assertTrue(link.capacity <= mtu - 3)
            assertEquals(0, link.capacity % 4)
            assertEquals(link.canWeather, weather.all { link.encode(it) != null })
        }
        val original = weather.first()
        val out = modern.encode(original)!!
        assertEquals(32, out[2].u())
        assertEquals(16, original[2].u())
        assertEquals(24, out.size)
        assertEquals(26, modern.encode(weather.last())!!.size)
        assertEquals("    Київ", String(out.copyOfRange(8, out.size), Charsets.UTF_16BE))
    }

    @Test
    fun notificationLimitAndPlainText() {
        assertNull(WatchLink.messageLimit(bytes(11, 80)))
        assertNull(WatchLink.messageLimit(bytes(10, 80, 0)))
        assertNull(WatchLink.messageLimit(bytes(11, 10, 0)))
        assertEquals(300, WatchLink.messageLimit(bytes(11, 44, 1)))
        assertNull(modern.textFrame("X20", 128, null))
        assertNull(modern.textFrame("🙂", 128, 120))
        assertEquals("Київ UA", WatchLink.safeText("  Київ\n\t  UA☀️🙂\u0000"))
        val text = "Їжак 🙂".repeat(90)
        for (limit in 11..250) {
            val link = modern.copy(mtu = 35)
            val packet = link.textFrame(text, 14, limit) ?: continue
            val out = link.encode(packet)!!
            assertTrue(out.size <= 32)
            assertTrue(out.size - 6 <= limit - 10)
            assertEquals(14, out[5].u())
            assertFalse(String(out.copyOfRange(6, out.size)).contains('�'))
        }
    }

    @Test
    fun rejectsInconsistentWeatherAndFrames() {
        assertTrue(WatchLink.weather("A", 1, 2, emptyList()).isEmpty())
        assertTrue(WatchLink.weather("A", 1, 2, List(7) { Triple(1, 10, 0) }).isEmpty())
        assertNull(modern.encode(bytes(254, 234, 16, 6, 97)))
        assertNull(modern.encode(Protocol.command(66, 0)))
        assertNull(modern.encode(Protocol.command(181, 0)))
        assertNull(modern.encode(Protocol.frame(154, ByteArray(245))))
    }

    @Test
    fun noBurstAfterSuccessfulWrite() {
        val p = WritePacer()
        assertEquals(0L, p.waitMs(5))
        p.complete(67, 1000)
        assertEquals(800L, p.waitMs(1000))
        assertEquals(1L, p.waitMs(1799))
        assertEquals(0L, p.waitMs(1800))
        p.complete(65, 2000)
        p.clear()
        assertEquals(0L, p.waitMs(2001))
    }
}
