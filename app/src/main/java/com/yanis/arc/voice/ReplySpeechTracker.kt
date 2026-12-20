package com.yanis.arc.voice

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Seuls les callbacks du moteur confirment le début et la fin d'une réponse. */
internal enum class ReplySpeechState { IDLE, PENDING, SPEAKING, UNKNOWN }

internal class ReplySpeechTracker {
    private var activeId: String? = null
    private val _state = MutableStateFlow(ReplySpeechState.IDLE)
    val state: StateFlow<ReplySpeechState> = _state.asStateFlow()
    private val _speaking = MutableStateFlow(false)
    val speaking: StateFlow<Boolean> = _speaking.asStateFlow()

    @Synchronized fun requested(id: String) {
        activeId = id
        update(ReplySpeechState.PENDING)
    }

    @Synchronized fun started(id: String?) {
        if (id != null && id == activeId) update(ReplySpeechState.SPEAKING)
    }

    @Synchronized fun finished(id: String?) {
        if (id != null && id == activeId) {
            activeId = null
            update(ReplySpeechState.IDLE)
        }
    }

    /** Délai dépassé sans fin confirmée : on ne prétend pas savoir si le son continue. */
    @Synchronized fun timedOut(id: String?) {
        if (id != null && id == activeId) {
            activeId = null
            update(ReplySpeechState.UNKNOWN)
        }
    }

    @Synchronized fun clear() {
        activeId = null
        update(ReplySpeechState.IDLE)
    }

    private fun update(value: ReplySpeechState) {
        _state.value = value
        _speaking.value = value == ReplySpeechState.SPEAKING
    }
}
