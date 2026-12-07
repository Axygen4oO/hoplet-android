package com.wdtt.client

internal enum class UnderlyingTransport(val label: String, val priority: Int) {
    ETHERNET("Ethernet", 3),
    WIFI("Wi-Fi", 2),
    CELLULAR("мобильная сеть", 1),
    OTHER("другая сеть", 0),
}

internal data class UnderlyingPath(
    val networkId: Long,
    val transport: UnderlyingTransport,
    val link: List<String>,
)

internal data class UnderlyingCandidate(val path: UnderlyingPath, val validated: Boolean)

internal fun selectUnderlyingPath(
    candidates: Collection<UnderlyingCandidate>,
    defaultNetworkId: Long?,
    previous: UnderlyingPath?,
): UnderlyingPath? {
    candidates.firstOrNull { it.path.networkId == defaultNetworkId }?.let { return it.path }
    return candidates.maxWithOrNull(
        compareBy<UnderlyingCandidate> { it.validated }
            .thenBy { it.path.transport.priority }
            .thenBy { it.path.networkId == previous?.networkId }
            .thenBy { it.path.networkId },
    )?.path
}

internal class UnderlyingNetworkState {
    var current: UnderlyingPath? = null
        private set
    var paused: Boolean = false
        private set

    enum class Action { NONE, PAUSE, RESUME, RESTART, STOP_ON_WIFI }

    fun apply(next: UnderlyingPath?, enabled: Boolean, stopOnWifi: Boolean): Action {
        val previous = current
        current = next
        if (!enabled) {
            paused = false
            return Action.NONE
        }
        if (next == null) {
            if (paused) return Action.NONE
            paused = true
            return Action.PAUSE
        }
        if (stopOnWifi && next.transport == UnderlyingTransport.WIFI &&
            (paused || previous != null && previous.transport != UnderlyingTransport.WIFI)
        ) {
            paused = false
            return Action.STOP_ON_WIFI
        }
        if (paused) {
            paused = false
            return Action.RESUME
        }
        return if (previous != null && previous != next) Action.RESTART else Action.NONE
    }
}
