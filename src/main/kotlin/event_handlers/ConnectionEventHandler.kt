package dev.rukhlovar.event_handlers

import dev.kord.common.annotation.KordPreview
import dev.kord.common.annotation.KordVoice
import dev.kord.core.behavior.interaction.response.respond
import dev.kord.core.event.interaction.ChatInputCommandInteractionCreateEvent
import dev.rukhlovar.models.ConnectionResult
import dev.rukhlovar.services.voice_connection.VoiceConnectionService

@OptIn(KordPreview::class, KordVoice::class)
class ConnectionEventHandler(private val voiceConnectionService: VoiceConnectionService) : Event.Connection {
    override suspend fun join(event: ChatInputCommandInteractionCreateEvent) {
        val response = event.interaction.deferPublicResponse()
        val message = when (voiceConnectionService.join(event.interaction)) {
            ConnectionResult.Connected -> "Бот подключился к голосовому каналу."
            ConnectionResult.NoVoiceChannel -> "Сначала войдите в голосовой канал."
            else -> "Не удалось подключиться к голосовому каналу."
        }
        response.respond { content = message }
    }

    override suspend fun leave(event: ChatInputCommandInteractionCreateEvent) {
        val response = event.interaction.deferPublicResponse()
        val message = when (voiceConnectionService.leave(event.interaction)) {
            ConnectionResult.Disconnected -> "Бот вышел из голосового канала."
            ConnectionResult.NoVoiceChannel -> "Бот уже вне голосового канала."
            else -> "Не удалось выйти из голосового канала."
        }
        response.respond { content = message }
    }
}
