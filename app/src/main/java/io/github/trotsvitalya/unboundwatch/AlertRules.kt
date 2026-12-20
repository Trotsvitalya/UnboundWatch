package io.github.trotsvitalya.unboundwatch

import android.content.SharedPreferences
import java.time.LocalTime

internal enum class AlertMode(val id: String) {
    OFF("off"),
    NAME("name"),
    TEXT("text"),
}

internal fun SharedPreferences.alertMode(pkg: String): AlertMode {
    val rule = getString("alertMode.$pkg", null)
    return AlertMode.entries.firstOrNull { it.id == rule }
        ?: when {
            pkg !in getStringSet("allowed", emptySet()).orEmpty() -> AlertMode.OFF
            getBoolean("hide", true) -> AlertMode.NAME
            else -> AlertMode.TEXT
        }
}

internal fun SharedPreferences.quietTime(key: String, fallback: LocalTime): LocalTime =
    runCatching { LocalTime.parse(getString(key, null)) }.getOrDefault(fallback)

internal fun quietAt(now: LocalTime, start: LocalTime, end: LocalTime): Boolean =
    if (start < end) now >= start && now < end else now >= start || now < end

internal fun SharedPreferences.alertsMuted(now: LocalTime): Boolean =
    getBoolean("alertsQuiet", false) &&
        quietAt(
            now,
            quietTime("quietFrom", LocalTime.of(22, 0)),
            quietTime("quietTo", LocalTime.of(7, 0)),
        )

internal class RecentAlerts(private val windowMs: Long = 30_000L) {
    private val seen = LinkedHashMap<Pair<String, Int>, Long>()

    fun contains(app: String, content: String, now: Long): Boolean {
        val key = app to content.hashCode()
        return seen[key]?.let { now - it in 0 until windowMs } ?: false
    }

    fun record(app: String, content: String, now: Long) {
        seen.entries.removeAll { now - it.value !in 0 until windowMs }
        val key = app to content.hashCode()
        seen.remove(key)
        if (seen.size >= 128) seen.remove(seen.keys.first())
        seen[key] = now
    }

    fun clear() = seen.clear()
}
