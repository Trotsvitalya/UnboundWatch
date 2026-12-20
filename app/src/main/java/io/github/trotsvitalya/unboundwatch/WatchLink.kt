package io.github.trotsvitalya.unboundwatch

/**
 * One connection, one transport profile. No split writes, even for an old watch or when Android
 * rejects the MTU request. A GATT success only means transport success.
 */
data class WatchLink(val profile: String = "", val mtu: Int = 23, val subscribed: Boolean = false) {
    val modern
        get() = profile == "MOYOUNG-V2" || profile == "MOYOUNG-V3"

    val known
        get() = modern || profile == "MOYOUNG"

    val profileLabel
        get() = if (known) profile else "unknown"

    val capacity: Int
        get() = if (modern && mtu in 23..517) (minOf(250, mtu) - 3) / 4 * 4 else 20

    val canWrite
        get() = known && subscribed && (!modern || capacity > 20)

    val canRelay
        get() = canWrite && modern && capacity >= 24

    val canWeather
        get() = canRelay && capacity >= 28

    fun encode(frame: ByteArray): ByteArray? {
        if (
            !canWrite ||
                frame.size !in 5..capacity ||
                frame[0].u() != 254 ||
                frame[1].u() != 234 ||
                frame[2].u() != 16 ||
                frame[3].u() != frame.size
        )
            return null
        val code = frame[4].u()
        when (code) {
            65,
            68 -> if (!canRelay || frame.size !in 7..86) return null
            66 -> if (!canWeather || frame.size != 26) return null
            67 -> if (!canWeather || frame.size !in 18..24 || frame.size % 2 != 0) return null
            181 -> return null // extended weather is unverified
        }
        return frame.copyOf().also { it[2] = if (capacity > 20) 32 else 16 }
    }

    fun textFrame(text: String, type: Int, limit: Int?, song: Boolean = false): ByteArray? {
        if (!canRelay || type !in 0..254) return null
        // The firmware limit includes its envelope. Require the device's reply for messages.
        val max = if (song) 48 else (limit?.takeIf { it in 11..65535 } ?: return null) - 10
        val clean = safeText(text)
        val data = clean.utf8(minOf(80, capacity - 6, max))
        if (data.isEmpty()) return null
        return Protocol.frame(if (song) 68 else 65, bytes(if (song) 0 else type) + data)
    }

    companion object {
        // Keep plain, renderable BMP letters, digits and common punctuation. Remove
        // surrogate pairs, layout controls, pictographs and variation selectors.
        fun safeText(text: String) =
            buildString {
                    for (c in text.take(512)) when {
                        c.isWhitespace() -> if (isNotEmpty() && last() != ' ') append(' ')
                        c in '!'..'~' || c.isLetterOrDigit() || c in "’–—«»" -> append(c)
                    }
                }
                .trim()

        fun messageLimit(data: ByteArray): Int? {
            if (data.size < 3 || data[0].u() != 11) return null
            return (data[1].u() or (data[2].u() shl 8)).takeIf { it >= 11 }
        }

        fun weather(
            city: String,
            sky: Int,
            temperature: Int,
            days: List<Triple<Int, Int, Int>>,
        ): List<ByteArray> {
            val name = safeText(city).take(4)
            if (
                name.isBlank() ||
                    sky !in 0..7 ||
                    temperature !in -100..100 ||
                    days.size != 7 ||
                    days.any { (id, lo, hi) -> id !in 0..7 || lo !in -100..100 || hi !in lo..100 }
            )
                return emptyList()
            val today =
                Protocol.frame(
                    67,
                    bytes(0, sky, temperature) + ("    " + name).toByteArray(Charsets.UTF_16BE),
                )
            val forecast =
                Protocol.frame(
                    66,
                    days
                        .flatMap { listOf(it.first, it.second, it.third) }
                        .map { it.toByte() }
                        .toByteArray(),
                )
            return listOf(today, forecast)
        }
    }
}

class WritePacer {
    private var nextAt = 0L

    fun waitMs(now: Long) = (nextAt - now).coerceAtLeast(0)

    fun complete(code: Int, now: Long) {
        nextAt =
            now +
                when (code) {
                    65,
                    66,
                    67,
                    68 -> 800L
                    50,
                    51,
                    0xb6 -> 1500L
                    else -> 350L
                }
    }

    fun clear() {
        nextAt = 0L
    }
}
