package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BatteryTest {
    @Test
    fun acceptsAllPercentagesIncludingZero() {
        for (value in 0..100) assertEquals(value, Battery.decode(byteArrayOf(value.toByte())))
    }

    @Test
    fun rejectsEveryOtherByte() {
        for (value in 101..255) assertNull(Battery.decode(byteArrayOf(value.toByte())))
    }

    @Test
    fun requiresExactlyOneByte() {
        assertNull(Battery.decode(byteArrayOf()))
        assertNull(Battery.decode(byteArrayOf(90, 0)))
    }
}
