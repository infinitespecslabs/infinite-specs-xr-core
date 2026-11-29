package com.infinitespecs.xr.audio

/** The agent state changes worth a sound: everything else stays silent. */
enum class AgentCue { NEEDS_INPUT, FINISHED, ERROR }

/** Decides when an audio cue plays. Pure logic, no Android dependency. */
object AgentCueLogic {

    /** The cue for one bridge state update, or null when the update is not worth interrupting for. */
    fun cueFor(agentState: String, options: List<String>): AgentCue? = when {
        agentState == "AWAITING_INPUT" && options.isNotEmpty() -> AgentCue.NEEDS_INPUT
        agentState == "SUCCESS" -> AgentCue.FINISHED
        agentState == "FAILURE" -> AgentCue.ERROR
        else -> null
    }

    /**
     * Keeps cues sparse. Connecting to a session replays its history, which
     * would otherwise sound a burst of stale cues, so cues stay quiet for
     * [replayQuietMs] after each connect; after that they are spaced at least
     * [minIntervalMs] apart.
     */
    class Gate(
        private val replayQuietMs: Long = 2_000,
        private val minIntervalMs: Long = 1_500,
    ) {
        private var connectedAtMs: Long? = null
        private var lastCueAtMs: Long? = null

        fun onConnected(nowMs: Long) {
            connectedAtMs = nowMs
        }

        /** Returns true, and records the cue, if a cue may play at [nowMs]. */
        fun tryAcquire(nowMs: Long): Boolean {
            val connected = connectedAtMs
            if (connected != null && nowMs - connected < replayQuietMs) return false
            val last = lastCueAtMs
            if (last != null && nowMs - last < minIntervalMs) return false
            lastCueAtMs = nowMs
            return true
        }
    }
}
