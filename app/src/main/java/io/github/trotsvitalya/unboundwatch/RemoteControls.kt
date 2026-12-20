package io.github.trotsvitalya.unboundwatch

// The saved address is a local preference, never a credential or part of diagnostics.
internal fun controlKey(address: String?, profile: String, firmware: String?): String? {
    if (address.isNullOrBlank() || !WatchLink(profile).known) return null
    return "$address|$profile|${firmware.orEmpty()}"
}

internal class RestorePlan {
    private var checked = false
    private var awaitingLimit = false

    fun shouldAuthorize(current: String?, remembered: String?): Boolean {
        if (checked) return false
        checked = true
        return current != null && current == remembered
    }

    fun requestLimit(ready: Boolean, optedIn: Boolean): Boolean {
        awaitingLimit = ready && optedIn
        return awaitingLimit
    }

    fun consumeLimit(ready: Boolean, optedIn: Boolean): Boolean {
        val restore = awaitingLimit && ready && optedIn
        awaitingLimit = false
        return restore
    }
}

internal enum class MediaAction {
    PLAY,
    PAUSE,
    PREVIOUS,
    NEXT,
    LOUDER,
    QUIETER,
}

internal fun mediaAction(code: Int, playing: Boolean): MediaAction? =
    when (code) {
        0,
        6,
        7 -> if (playing) MediaAction.PAUSE else MediaAction.PLAY
        1 -> MediaAction.PREVIOUS
        2 -> MediaAction.NEXT
        4 -> MediaAction.LOUDER
        5 -> MediaAction.QUIETER
        else -> null
    }

internal fun playerState(playing: Boolean) = Protocol.command(123, if (playing) 1 else 0)

internal fun cameraMode(open: Boolean) =
    if (open) Protocol.command(102) else Protocol.command(83, 14)

internal fun cameraExit(payload: ByteArray) = payload.size >= 2 && payload[0].u() == 14
