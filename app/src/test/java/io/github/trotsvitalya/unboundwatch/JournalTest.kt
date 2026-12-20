package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.*
import org.junit.Test

class JournalTest {
    @Test
    fun batteryForecastNeedsADischargeCycle() {
        val first = Point("battery", 1, 55)
        val last = Point("battery", 7200001, 50)
        assertEquals(20, estimateHours(listOf(first, last)))
        assertNull(estimateHours(listOf(first, Point("battery", 4000000, 40), last)))
        assertNull(estimateHours(listOf(last)))
    }
}
