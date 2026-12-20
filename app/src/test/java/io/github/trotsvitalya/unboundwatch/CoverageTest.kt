package io.github.trotsvitalya.unboundwatch

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.*
import org.junit.Assert.*
import org.junit.Test

class CoverageTest {
    @Test
    fun fragmentedMultiPacket() {
        val packet = Protocol.frame(65, bytes(128) + "Привіт 👋".repeat(12).utf8(100))
        val reader = FrameReader()
        var received = 0
        packet.toList().chunked(20).forEach {
            reader.feed(it.toByteArray()) { code, data ->
                received++
                assertEquals(65, code)
                assertEquals(128, data[0].u())
                assertFalse(String(data.drop(1).toByteArray()).contains('�'))
            }
        }
        assertEquals(1, received)
    }

    @Test
    fun dailyTotalsAreNotAddedTogether() {
        val now = LocalDate.of(2026, 1, 1)
        val start = now.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val points =
            listOf(
                Point("steps", start - 1, 3000),
                Point("steps", start + 1, 60),
                Point("steps", start + 2, 90),
            )
        val result = buckets(points, 7, now).map { it?.value }
        assertEquals(listOf(null, null, null, null, null, 3000, 90), result)
        assertEquals(90, buckets(points, 365, now).last()?.value)
    }

    @Test
    fun workoutsUseLittleEndianTime() {
        val expected = LocalDateTime.of(2025, 2, 2, 10, 5)
        val payload =
            bytes(1) + expected.toEpochSecond(ZoneOffset.ofHours(8)).toInt().le() + bytes(3)
        val result = Protocol.workouts(payload, ZoneOffset.UTC).single()
        assertEquals(expected.toEpochSecond(ZoneOffset.UTC) * 1000, result.first)
        assertEquals(3, result.second)
        assertTrue(Protocol.workouts(bytes(1, 255, 255)).isEmpty())
    }

    @Test
    fun alarmLayout() {
        val packet = Protocol.alarm(2, true, LocalTime.of(8, 30))
        assertArrayEquals(bytes(254, 234, 16, 13, 17, 2, 1, 1, 8, 30, 0, 0, 127), packet)
    }

    @Test
    fun calendarPacketKeepsUtf8AndTimestamp() {
        val e = Event("Зустріч", 1730000000000, 1730003600000, false)
        val b = e.packet()
        assertEquals(185, b[4].u())
        assertEquals(14, b[8].u())
        assertEquals("Зустріч", String(b.copyOfRange(9, 23)))
        assertEquals(
            1730000000,
            ByteBuffer.wrap(b, b.size - 4, 4).order(ByteOrder.LITTLE_ENDIAN).int,
        )
    }

    @Test
    fun invalidInputNeverBecomesReading() {
        val random = kotlin.random.Random(2026)
        repeat(512) { i ->
            val bytes = random.nextBytes(i)
            val s = Protocol.sleep(bytes)
            if (s != null) assertTrue(s.total in 1..1440)
            if (i != 9 && i != 12) assertNull(Protocol.activity(bytes))
            FrameReader().feed(bytes) { id, data -> assertTrue(id in 0..255 && data.size <= 4090) }
        }
    }
}
