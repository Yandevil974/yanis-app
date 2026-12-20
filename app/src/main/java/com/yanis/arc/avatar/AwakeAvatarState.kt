package com.yanis.arc.avatar

import com.yanis.arc.assistant.AssistantState
import com.yanis.arc.voice.ReplySpeechState

/** Intentions de présentation : ce ne sont ni des animations ni une preuve d'audibilité. */
internal enum class AvatarActivity { REST, LISTENING, THINKING, EXECUTING, WAITING_FOR_SPEECH, SPEAKING, UNCERTAIN, ERROR }
internal data class AwakeAvatarState(
    val activity: AvatarActivity,
    val wantsAwake: Boolean,
    val heartLit: Boolean,
    // Tant qu'aucun avatar approuvé n'est disponible, ne jamais quitter le repos.
    val mayShowAvatar: Boolean
)

internal object AwakeAvatarRules {
    fun resolve(
        assistant: AssistantState,
        speech: ReplySpeechState,
        hologramVisible: Boolean,
        avatarReadyAndApproved: Boolean
    ): AwakeAvatarState {
        // Un callback confirmé prévaut sur l'ancienne durée estimée de SPEAKING,
        // qui peut revenir à IDLE alors que la réponse est toujours en cours.
        val activity = when {
            speech == ReplySpeechState.SPEAKING -> AvatarActivity.SPEAKING
            assistant == AssistantState.LISTENING -> AvatarActivity.LISTENING
            assistant == AssistantState.THINKING -> AvatarActivity.THINKING
            assistant == AssistantState.EXECUTING -> AvatarActivity.EXECUTING
            assistant == AssistantState.ERROR -> AvatarActivity.ERROR
            speech == ReplySpeechState.PENDING -> AvatarActivity.WAITING_FOR_SPEECH
            assistant == AssistantState.SPEAKING && speech == ReplySpeechState.UNKNOWN -> AvatarActivity.UNCERTAIN
            assistant == AssistantState.SPEAKING && speech == ReplySpeechState.IDLE -> AvatarActivity.WAITING_FOR_SPEECH
            else -> AvatarActivity.REST
        }
        val awake = activity != AvatarActivity.REST
        return AwakeAvatarState(
            activity = activity,
            wantsAwake = awake,
            heartLit = activity == AvatarActivity.SPEAKING,
            mayShowAvatar = awake && hologramVisible && avatarReadyAndApproved
        )
    }
}
