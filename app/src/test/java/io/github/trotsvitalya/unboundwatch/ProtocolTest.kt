package io.github.trotsvitalya.unboundwatch

import java.time.*
import org.junit.Assert.*
import org.junit.Test

class ProtocolTest {
    @Test
    fun packetAndFragments() {
        val first = Protocol.command(97)
        assertArrayEquals(bytes(254, 234, 16, 5, 97), first)
        val data = first + Protocol.command(107, 96)
        for (i in 0..data.size) {
            val reader = FrameReader()
            val result = mutableListOf<Int>()
            fun push(b: ByteArray) =
                reader.feed(b) { id, p ->
                    result.add(id)
                    result.addAll(p.map { it.u() })
                }
            push(data.copyOfRange(0, i))
            push(data.copyOfRange(i, data.size))
            assertEquals(listOf(97, 107, 96), result)
        }
    }

    @Test
    fun invalidLengthIsDiscarded() {
        FrameReader().feed(bytes(254, 234, 16, 0, 97)) { _, _ -> fail() }
    }

    @Test
    fun respectsUtf8Boundaries() {
        assertEquals("Ї", String("Ї😊".utf8(5)))
        assertEquals(6, "Ї😊".utf8(6).size)
    }

    @Test
    fun clockEncodesLocalWallTime() {
        val time = ZonedDateTime.parse("2025-01-01T10:00:00+02:00")
        val packet = Protocol.clock(time)
        assertEquals(
            time.toEpochSecond() - 21600,
            java.nio.ByteBuffer.wrap(packet[0], 5, 4).int.toLong(),
        )
        assertArrayEquals(bytes(32, 28, 0, 0), packet[1].takeLast(4).toByteArray())
    }

    @Test
    fun activityTriple() {
        assertEquals(
            ActivitySample(1000, 700, 25, null),
            Protocol.activity(bytes(232, 3, 0, 188, 2, 0, 25, 0, 0)),
        )
    }

    @Test
    fun midnightAndNaps() {
        assertEquals(Sleep(45, 90, 0), Protocol.sleep(bytes(1, 23, 30, 2, 0, 15, 0, 1, 45)))
        assertEquals(25, Protocol.sleep(bytes(1, 0, 1, 13, 5, 0, 13, 30), true)?.total)
        assertNull(Protocol.sleep(bytes(1, 12, 60, 0, 13, 0)))
    }

    @Test
    fun heartRateFlags() {
        assertEquals(88, Protocol.pulse(bytes(4, 88)))
        assertEquals(90, Protocol.pulse(bytes(1, 90, 0)))
        assertNull(Protocol.pulse(bytes(1, 90)))
    }

    @Test
    fun faceList() {
        assertEquals(listOf(4, 8), Protocol.faces(bytes(1, 2, 4, 0, 0, 0, 8, 0, 0, 0)))
        assertNull(Protocol.faces(bytes(1, 2, 4, 0)))
    }
}
