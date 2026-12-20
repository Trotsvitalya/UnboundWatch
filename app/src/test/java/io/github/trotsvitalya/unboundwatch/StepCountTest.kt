package io.github.trotsvitalya.unboundwatch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StepCountTest {
    @Test
    fun decodesUnsignedLittleEndian() {
        val frame = byteArrayOf(0x10, 0x27, 0, 1, 2, 3, 4, 5, 6)
        assertEquals(10_000, StepCount.decode(frame))
        assertEquals(10_000, StepCount.decode(frame + byteArrayOf(7, 8, 9)))
        assertEquals(0x80fffe, StepCount.decode(byteArrayOf(-2, -1, -128, 0, 0, 0, 0, 0, 0)))
        assertEquals(0, StepCount.decode(ByteArray(9)))
    }

    @Test
    fun rejectsUnknownAndTruncatedLayouts() {
        for (size in 0..24) {
            if (size != 9 && size != 12) assertNull(StepCount.decode(ByteArray(size)))
        }
    }
}
