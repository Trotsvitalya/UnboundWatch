package io.github.trotsvitalya.unboundwatch

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class HealthSyncTest {
    private val today = LocalDate.of(2026, 12, 20)

    @Test
    fun sleepHistoryUsesBothRequestFormatsAndPrefersTriplets() {
        val sync = SleepHistorySync(today)
        val commands = sync.requests().map { it.drop(4).map(Byte::u) }
        assertEquals(listOf(0x33, 3), commands.first())
        assertEquals(listOf(0x33, 4), commands[1])
        assertEquals((1..6).map { listOf(0xb6, 1, it) }, commands.drop(2))
        fun packed(stage: Int, hour: Int, minute: Int): ByteArray {
            val value = stage or (hour shl 4) or (minute shl 10)
            return bytes(value, value ushr 8)
        }
        val night = packed(1, 23, 45) + packed(2, 0, 15) + packed(0, 0, 45)
        sync.receive(0xb6, bytes(1, 1) + night)
        sync.receive(0xb6, bytes(1, 6) + night)
        sync.receive(0xb6, bytes(2, 2) + night)
        sync.receive(0xb6, bytes(1, 7) + night)
        sync.receive(0x33, bytes(1, 1, 21, 0, 0, 5, 0))
        val rem = bytes(3, 1, 0, 0, 1, 30)
        sync.receive(0x33, bytes(3) + rem)
        sync.receive(0xb6, bytes(1, 1) + night)
        val readings = sync.readings()
        assertEquals(setOf(today.minusDays(1), today.minusDays(6)), readings.keys)
        assertArrayEquals(rem, readings.getValue(today.minusDays(1)).transitions)
        assertEquals(Sleep(0, 0, 30), readings.getValue(today.minusDays(1)).timeline.summary)
        assertEquals(Sleep(30, 30, 0), readings.getValue(today.minusDays(6)).timeline.summary)
    }

    @Test
    fun matchesWatchSleepDateCutoff() {
        assertEquals(today, sleepDate(today.atTime(19, 59)))
        assertEquals(today.plusDays(1), sleepDate(today.atTime(20, 0)))
    }

    @Test
    fun encodesPulseIntervalAndRejectsBadReadbacks() {
        assertArrayEquals(Protocol.command(0x1f, 4), TimedVital.PULSE.setInterval(20))
        assertArrayEquals(Protocol.command(0x1f, 0), TimedVital.PULSE.setInterval(0))
        assertEquals(30, TimedVital.PULSE.interval(bytes(6)))
        assertNull(TimedVital.PULSE.interval(bytes(255)))
        assertNull(TimedVital.PULSE.interval(bytes(1, 2)))
    }

    @Test
    fun pagedPulseHistoryIgnoresWrongPagesAndKeepsRealSampleTimes() {
        val sync = TimedVitalHistory(TimedVital.PULSE, today, ZoneOffset.UTC)
        val midnight = today.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli()
        assertNull(sync.receive(VitalHistoryPage(0, 1, listOf(80)), midnight))
        val first = TimedVital.PULSE.readPage(bytes(2, 0, 0, 65, 0, 70, 255))!!
        assertTrue(sync.receive(first, midnight).orEmpty().isEmpty())
        assertArrayEquals(Protocol.command(0xb6, 2, 0, 1), sync.request())
        for (page in 1..2) assertTrue(
            sync.receive(VitalHistoryPage(0, page, listOf(0)), midnight)!!.isEmpty()
        )
        val records = sync.receive(VitalHistoryPage(0, 3, listOf(90)), midnight + 600_000L)
        assertEquals(
            listOf(Point("pulse", midnight, 65), Point("pulse", midnight + 600_000, 70)),
            records,
        )
        assertArrayEquals(Protocol.command(0xb6, 2, 1, 0), sync.request())
    }

    @Test
    fun oxygenUsesItsOwnIntervalAndHistoryCommands() {
        assertArrayEquals(Protocol.command(0x7e, 6), TimedVital.OXYGEN.setInterval(30))
        assertArrayEquals(Protocol.command(0x7e, 0), TimedVital.OXYGEN.setInterval(0))
        assertArrayEquals(Protocol.command(0x3c, 7), TimedVital.OXYGEN.request(1, 3))
        val reply = TimedVital.OXYGEN.readPage(bytes(7, 0, 96, 97))
        assertEquals(VitalHistoryPage(1, 3, listOf(0, 96, 97)), reply)
        assertNull(TimedVital.OXYGEN.readPage(bytes(8, 99)))
        assertNull(TimedVital.PULSE.readPage(bytes(1, 0, 0, 99)))
    }
}
