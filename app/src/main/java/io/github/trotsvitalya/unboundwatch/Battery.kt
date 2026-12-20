package io.github.trotsvitalya.unboundwatch

import java.util.UUID

object Battery {
    val service: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    val level: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

    fun decode(bytes: ByteArray): Int? =
        bytes.singleOrNull()?.toInt()?.takeIf { it in 0..100 }
}
