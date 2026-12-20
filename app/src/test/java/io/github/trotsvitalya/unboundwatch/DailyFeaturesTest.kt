package io.github.trotsvitalya.unboundwatch

import java.time.LocalTime
import org.junit.Assert.*
import org.junit.Test

class DailyFeaturesTest {
    @Test
    fun quietHoursIncludeStartAndExcludeEndAcrossMidnight() {
        val start = LocalTime.of(22, 0)
        val end = LocalTime.of(7, 0)
        assertFalse(quietAt(start.minusMinutes(1), start, end))
        assertTrue(quietAt(start, start, end))
        assertTrue(quietAt(LocalTime.MIDNIGHT, start, end))
        assertTrue(quietAt(end.minusMinutes(1), start, end))
        assertFalse(quietAt(end, start, end))
        assertTrue(quietAt(LocalTime.NOON, start, start))
    }

    @Test
    fun daytimeQuietHoursHaveTheSameBoundaryRules() {
        val start = LocalTime.of(12, 0)
        val end = LocalTime.of(14, 0)
        assertFalse(quietAt(start.minusMinutes(1), start, end))
        assertTrue(quietAt(start, start, end))
        assertFalse(quietAt(end, start, end))
        assertFalse(quietAt(LocalTime.MIDNIGHT, start, end))
    }

    @Test
    fun deduplicationIsPerAppPerMessageAndExpires() {
        val recent = RecentAlerts()
        recent.record("chat", "first", 1_000L)
        recent.record("chat", "second", 6_000L)
        assertTrue(recent.contains("chat", "first", 30_999L))
        assertFalse(recent.contains("other", "first", 30_999L))
        assertFalse(recent.contains("chat", "first", 31_000L))
        assertTrue(recent.contains("chat", "second", 31_000L))
        recent.clear()
        assertFalse(recent.contains("chat", "second", 31_000L))
    }

    @Test
    fun weatherUsesElapsedTimeAndWaitsForConfiguredInterval() {
        assertTrue(weatherDue(50_000, null, 30))
        assertFalse(weatherDue(1_849_999, 50_000, 30))
        assertTrue(weatherDue(1_850_000, 50_000, 30))
        assertFalse(weatherDue(1_850_000, 50_000, 60))
    }

    @Test
    fun walkPaceAndDurationUseRecordedTime() {
        assertNull(walkPace(10_000, 0))
        assertEquals(600L, walkPace(1_200_000, 2_000))
        assertEquals("10:00", elapsedLabel(600))
        assertEquals("1:00:02", elapsedLabel(3602))
    }

    @Test
    fun gpxKeepsOrderAndUsesUtcForTimestamps() {
        val text = routeGpx(listOf(WalkPoint(50.0, 30.0, 1000), WalkPoint(50.1, 30.1, 2000)))
        val first = "<trkpt lat=\"50.0\" lon=\"30.0\"><time>1970-01-01T00:00:01Z</time></trkpt>"
        val second = "<trkpt lat=\"50.1\" lon=\"30.1\"><time>1970-01-01T00:00:02Z</time></trkpt>"
        assertTrue(text.indexOf(first) >= 0)
        assertTrue(text.indexOf(second) > text.indexOf(first))
    }
}
