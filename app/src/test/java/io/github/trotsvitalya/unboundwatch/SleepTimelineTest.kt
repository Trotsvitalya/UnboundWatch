package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.*
import org.junit.Test

class SleepTimelineTest {
    @Test
    fun keepsMeasuredStagesAndTimesAcrossMidnight() {
        val timeline =
            Protocol.sleepTimeline(bytes(1, 23, 30, 2, 0, 15, 0, 0, 45, 3, 0, 55, 0, 1, 15))!!
        assertEquals(
            listOf(
                SleepInterval(SleepStage.LIGHT, 1410, 1455),
                SleepInterval(SleepStage.DEEP, 1455, 1485),
                SleepInterval(SleepStage.AWAKE, 1485, 1495),
                SleepInterval(SleepStage.REM, 1495, 1515),
            ),
            timeline.intervals,
        )
        assertEquals(Sleep(45, 30, 20), timeline.summary)
        assertEquals(95, timeline.summary.total)
        assertEquals(10, timeline.minutes(SleepStage.AWAKE))
    }

    @Test
    fun handlesExtendedHourAndRepeatedTimestampWithoutInventingRem() {
        val timeline = Protocol.sleepTimeline(bytes(1, 23, 0, 2, 24, 0, 1, 24, 0, 0, 27, 0))!!
        assertEquals(
            listOf(SleepStage.LIGHT, SleepStage.LIGHT),
            timeline.intervals.map { it.stage },
        )
        assertEquals(240, timeline.summary.total)
        assertEquals(0, timeline.minutes(SleepStage.REM))
    }

    @Test
    fun rejectsInvalidAndOutOfOrderTimelines() {
        assertNull(Protocol.sleepTimeline(bytes(1, 10, 0, 2, 9, 0, 0, 11, 0)))
        assertNull(Protocol.sleepTimeline(bytes(4, 23, 0, 1, 8, 0)))
        assertNull(Protocol.sleepTimeline(bytes(1, 23, 0, 0, 8, 62)))
        assertNull(Protocol.sleepTimeline(bytes(0, 23, 0, 0, 8, 0)))
        assertNull(Protocol.sleepTimeline(bytes(1, 23, 0, 0, 8)))
    }
}
