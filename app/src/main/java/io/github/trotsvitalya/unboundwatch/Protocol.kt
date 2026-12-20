package io.github.trotsvitalya.unboundwatch

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.time.*

fun Byte.u() = toInt() and 255

fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

fun Int.le() = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(this).array()

fun String.utf8(limit: Int): ByteArray {
    val data = toByteArray()
    if (data.size <= limit) return data
    var end = limit
    while (end > 0 && data[end].u() and 192 == 128) end--
    return data.copyOf(end)
}

data class ActivitySample(val steps: Int, val metres: Int, val kcal: Int, val minutes: Int?)

data class Sleep(val light: Int, val deep: Int, val rem: Int) {
    val total
        get() = light + deep + rem
}

internal enum class SleepStage {
    AWAKE,
    LIGHT,
    DEEP,
    REM,
}

internal data class SleepInterval(val stage: SleepStage, val start: Int, val end: Int) {
    val minutes: Int
        get() = end - start
}

internal data class SleepTimeline(val intervals: List<SleepInterval>) {
    val start: Int
        get() = intervals.first().start

    val end: Int
        get() = intervals.last().end

    fun minutes(stage: SleepStage) = intervals.sumOf { if (it.stage == stage) it.minutes else 0 }

    val summary: Sleep
        get() = Sleep(minutes(SleepStage.LIGHT), minutes(SleepStage.DEEP), minutes(SleepStage.REM))
}

object Protocol {
    // Internal frame. WatchLink.encode selects the negotiated wire header before a single write.
    fun command(id: Int, vararg payload: Int) = frame(id, bytes(*payload))

    fun frame(id: Int, payload: ByteArray): ByteArray {
        require(id in 0..255 && payload.size <= 250)
        return bytes(0xfe, 0xea, 0x10, payload.size + 5, id) + payload
    }

    fun clock(now: ZonedDateTime = ZonedDateTime.now()): List<ByteArray> {
        val local = now.toLocalDateTime().toEpochSecond(ZoneOffset.ofHours(8)).toInt()
        return listOf(
            frame(49, ByteBuffer.allocate(4).putInt(local).array() + bytes(8)),
            frame(187, bytes(7, 0) + now.offset.totalSeconds.le()),
        )
    }

    fun goal(value: Int) =
        frame(22, ByteBuffer.allocate(4).putInt(value.coerceIn(100, 99999)).array())

    fun alarm(slot: Int, enabled: Boolean, time: LocalTime): ByteArray {
        require(slot in 0..2)
        return command(17, slot, if (enabled) 1 else 0, 1, time.hour, time.minute, 0, 0, 127)
    }

    fun activity(data: ByteArray): ActivitySample? {
        val steps = StepCount.decode(data) ?: return null
        fun field(i: Int) = data[i].u() + (data[i + 1].u() shl 8) + (data[i + 2].u() shl 16)
        return ActivitySample(steps, field(3), field(6), if (data.size == 12) field(9) else null)
    }

    fun sleep(data: ByteArray, nap: Boolean = false): Sleep? = decodeSleep(data, nap)?.summary

    internal fun sleepTimeline(data: ByteArray): SleepTimeline? = decodeSleep(data, nap = false)

    private fun decodeSleep(data: ByteArray, nap: Boolean): SleepTimeline? {
        val offset = if (nap) 2 else 0
        if (
            nap &&
                (data.size < 8 || data[0].u() != 1 || data[1].u() != 0 || (data.size - 2) % 6 != 0)
        )
            return null
        if (data.size - offset < 6 || (data.size - offset) % 3 != 0) return null
        val intervals = mutableListOf<SleepInterval>()
        var start = 0
        var phase: SleepStage? = null
        for (i in offset until data.size step 3) {
            val h = data[i + 1].u()
            val m = data[i + 2].u()
            val nextPhase = SleepStage.entries.getOrNull(data[i].u()) ?: return null
            if (h > 47 || m > 59) return null
            val point = h % 24 * 60 + m
            val elapsed = (point - start % 1440 + 1440) % 1440
            if (phase != null && elapsed > 0) {
                intervals.add(SleepInterval(phase, start, start + elapsed))
            }
            start = if (phase == null) point else start + elapsed
            phase = nextPhase
        }
        return SleepTimeline(intervals).takeIf {
            it.summary.total in 1..1440 && (nap || it.end - it.start <= 1440)
        }
    }

    fun faces(data: ByteArray): List<Int>? {
        if (data.size < 2 || data[0].u() != 1 || (data.size - 2) % 4 != 0) return null
        return (2 until data.size step 4).map { data[it].u() }.filter { it != 255 }.distinct()
    }

    fun workouts(data: ByteArray, zone: ZoneId = ZoneId.systemDefault()): List<Pair<Long, Int>> {
        if (data.isEmpty() || data[0].u() != 1 || data.size % 5 != 1) return emptyList()
        return (1 until data.size step 5).mapNotNull { i ->
            val seconds =
                ByteBuffer.wrap(data, i, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and
                    0xffffffffL
            if (seconds <= 1) null
            else {
                val local = LocalDateTime.ofEpochSecond(seconds, 0, ZoneOffset.ofHours(8))
                local.atZone(zone).toInstant().toEpochMilli() to data[i + 4].u()
            }
        }
    }

    fun pulse(data: ByteArray): Int? {
        if (data.size < 2) return null
        val bpm =
            if (data[0].u() and 1 == 0) data[1].u()
            else data[1].u() + ((data.getOrNull(2)?.u() ?: return null) shl 8)
        return bpm.takeIf { it in 1..255 }
    }
}

class FrameReader {
    private var buffer = byteArrayOf()

    fun clear() {
        buffer = byteArrayOf()
    }

    fun feed(part: ByteArray, receive: (Int, ByteArray) -> Unit) {
        if (part.size > 4096) return clear()
        buffer += part
        while (buffer.size >= 4) {
            if (buffer[0].u() != 254 || buffer[1].u() != 234 || buffer[2].u() shr 4 !in 1..2) {
                buffer = buffer.copyOfRange(1, buffer.size)
                continue
            }
            val length = (buffer[2].u() and 15) * 256 + buffer[3].u()
            if (length < 5) {
                clear()
                return
            }
            if (buffer.size < length) return
            val id = buffer[4].u()
            val payload = buffer.copyOfRange(5, length)
            buffer = buffer.copyOfRange(length, buffer.size)
            receive(id, payload)
        }
    }
}
