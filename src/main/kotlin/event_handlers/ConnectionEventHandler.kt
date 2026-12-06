package dev.rukhlovar.event_handlers

import dev.kord.common.annotation.KordPreview
import dev.kord.common.annotation.KordVoice
import dev.kord.core.behavior.interaction.response.respond
import dev.kord.core.event.interaction.ChatInputCommandInteractionCreateEvent
import dev.rukhlovar.services.voice_connection.VoiceConnectionService

@OptIn(KordPreview::class, KordVoice::class)
class ConnectionEventHandler(private val voiceConnectionService: VoiceConnectionService) : Event.Connection {
    override suspend fun join(event: ChatInputCommandInteractionCreateEvent) {
        val response = event.interaction.deferPublicResponse()
        val result = voiceConnectionService.join(event.interaction)
        response.respond { content = result.message }
    }

    override suspend fun leave(event: ChatInputCommandInteractionCreateEvent) {
        val response = event.interaction.deferPublicResponse()
        val result = voiceConnectionService.leave(event.interaction)
        response.respond { content = result.message }
    }
}
