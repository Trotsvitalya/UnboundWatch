package io.github.trotsvitalya.unboundwatch

import java.util.UUID

/** Experimental FEE1 snapshot. Only the first field is used until hardware validation. */
object StepCount {
    val service: UUID = UUID.fromString("0000feea-0000-1000-8000-00805f9b34fb")
    val snapshot: UUID = UUID.fromString("0000fee1-0000-1000-8000-00805f9b34fb")

    fun decode(bytes: ByteArray): Int? {
        if (bytes.size != 9 && bytes.size != 12) return null
        return (bytes[0].toInt() and 0xff) or
            ((bytes[1].toInt() and 0xff) shl 8) or
            ((bytes[2].toInt() and 0xff) shl 16)
    }
}
