package io.github.trotsvitalya.unboundwatch

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

private const val HISTORY = 0xb6

internal data class PastSleep(
    val daysAgo: Int,
    val transitions: ByteArray,
    val timeline: SleepTimeline,
)

internal fun sleepDate(now: LocalDateTime): LocalDate =
    now.toLocalDate().plusDays(if (now.hour >= 20) 1 else 0)

internal class SleepHistorySync(private val today: LocalDate) {
    private val nights = sortedMapOf<Int, PastSleep>()

    fun requests(): Array<ByteArray> =
        (listOf(Protocol.command(0x33, 3), Protocol.command(0x33, 4)) +
                (1..6).map { Protocol.command(HISTORY, 1, it) })
            .toTypedArray()

    fun receive(code: Int, data: ByteArray) {
        val offset: Int
        val transitions: ByteArray
        when (code) {
            0x33 -> {
                offset = (data.firstOrNull()?.u() ?: return) - 2
                if (offset !in 1..2) return
                transitions = data.copyOfRange(1, data.size)
            }
            HISTORY -> {
                if (data.size < 2 || data[0].u() != 1) return
                offset = data[1].u()
                if (offset !in 1..6 || offset in nights || (data.size - 2) % 2 != 0) return
                transitions = ByteArray((data.size - 2) / 2 * 3)
                for (i in transitions.indices step 3) {
                    val at = 2 + i / 3 * 2
                    val packed = data[at].u() or (data[at + 1].u() shl 8)
                    transitions[i] = (packed and 15).toByte()
                    transitions[i + 1] = ((packed ushr 4) and 63).toByte()
                    transitions[i + 2] = (packed ushr 10).toByte()
                }
            }
            else -> return
        }
        val timeline = Protocol.sleepTimeline(transitions) ?: return
        nights[offset] = PastSleep(offset, transitions, timeline)
    }

    fun readings() = nights.values.associateBy { today.minusDays(it.daysAgo.toLong()) }
}

internal enum class TimedVital(
    val kind: String,
    val settingsCode: Int,
    private val setCode: Int,
    val historyCode: Int,
    val intervals: List<Int>,
    val validValues: IntRange,
) {
    PULSE("pulse", 0x2f, 0x1f, HISTORY, listOf(0, 5, 10, 20, 30), 1..254),
    OXYGEN("oxygen", 0x8e, 0x7e, 0x3c, listOf(0, 30), 80..100);

    fun interval(data: ByteArray): Int? {
        val raw = data.singleOrNull()?.u()?.takeIf { it <= 127 } ?: return null
        val minutes = raw * 5
        return minutes.takeIf { this == OXYGEN || it in intervals }
    }

    fun setInterval(minutes: Int): ByteArray {
        require(minutes in intervals)
        return Protocol.command(setCode, minutes / 5)
    }

    fun request(dayOffset: Int, page: Int): ByteArray =
        if (this == PULSE) Protocol.command(historyCode, 2, dayOffset, page)
        else Protocol.command(historyCode, dayOffset * 4 + page)

    fun readPage(data: ByteArray): VitalHistoryPage? {
        val header = if (this == PULSE) 3 else 1
        if (data.size !in (header + 1)..(header + 72)) return null
        val day: Int
        val index: Int
        if (this == PULSE) {
            if (data[0].u() != 2) return null
            day = data[1].u()
            index = data[2].u()
        } else {
            day = data[0].u() / 4
            index = data[0].u() % 4
        }
        if (day !in 0..1 || index !in 0..3) return null
        return VitalHistoryPage(day, index, (header until data.size).map { data[it].u() })
    }
}

internal data class VitalHistoryPage(val dayOffset: Int, val index: Int, val samples: List<Int>)

internal class TimedVitalHistory(
    val vital: TimedVital,
    private val today: LocalDate,
    private val zone: ZoneId,
) {
    var dayOffset = 0
        private set

    var page = 0
        private set

    private val samples = mutableListOf<Int>()

    fun request() = vital.request(dayOffset, page)

    fun receive(reply: VitalHistoryPage, now: Long): List<Point>? {
        if (reply.dayOffset != dayOffset || reply.index != page) return null
        samples.addAll(reply.samples)
        if (page++ < 3) return emptyList()
        val date = today.minusDays(dayOffset.toLong())
        val readings =
            samples.mapIndexedNotNull { slot, value ->
                if (value !in vital.validValues) return@mapIndexedNotNull null
                val time = LocalTime.ofSecondOfDay(slot * 300L)
                val at = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
                if (at <= now) Point(vital.kind, at, value) else null
            }
        samples.clear()
        dayOffset++
        page = 0
        return readings
    }
}
