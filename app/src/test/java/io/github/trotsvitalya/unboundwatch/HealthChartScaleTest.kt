package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.*
import org.junit.Test

class HealthChartScaleTest {
    @Test
    fun averagesRecordedValuesIncludingZeroAndIgnoresMissingValues() {
        val scale = requireNotNull(healthChartScale(listOf(0, null, 300, 600), bars = true))
        assertEquals(600, scale.top)
        assertEquals(600, scale.peak)
        assertEquals(300.0, scale.average, 0.0)
        assertEquals(0.5f, scale.fraction(scale.average), 0f)
        assertNull(healthChartScale(listOf(null, null), bars = true))
    }

    @Test
    fun fixedGoalCapsTheChartWithoutChangingTheRecordedPeak() {
        val scale = requireNotNull(healthChartScale(listOf(750, 1500), bars = true, goal = 1000))
        assertEquals(1000, scale.top)
        assertEquals(1500, scale.peak)
        assertEquals(1125.0, scale.average, 0.0)
        assertEquals(0.75f, scale.fraction(750.0), 0f)
        assertEquals(1f, scale.fraction(1500.0), 0f)
    }

    @Test
    fun singleReadingAndAllZeroValuesKeepANonemptyScale() {
        val pulse = requireNotNull(healthChartScale(listOf(85), bars = false))
        assertEquals(80, pulse.bottom)
        assertEquals(1f, pulse.fraction(85.0), 0f)
        val steps = requireNotNull(healthChartScale(listOf(0, 0), bars = true))
        assertEquals(1, steps.top)
        assertEquals(0f, steps.fraction(steps.average), 0f)
    }
}
