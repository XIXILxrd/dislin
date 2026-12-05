package dev.rukhlovar.services.voice_connection

import dev.kord.core.entity.interaction.ChatInputCommandInteraction
import dev.rukhlovar.event_handlers.getMemberChannelId
import dev.rukhlovar.models.ConnectionResult
import dev.rukhlovar.services.music.MusicService
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory

class VoiceConnectionServiceImpl(private val musicService: MusicService) : VoiceConnectionService {
    private val logger = LoggerFactory.getLogger(VoiceConnectionServiceImpl::class.java)

    override suspend fun join(interaction: ChatInputCommandInteraction): ConnectionResult = connectionResult {
        val guildId = interaction.data.guildId.value ?: return@connectionResult ConnectionResult.NoVoiceChannel
        val channelId = interaction.getMemberChannelId() ?: return@connectionResult ConnectionResult.NoVoiceChannel
        if (musicService.connectAudio(guildId, channelId)) ConnectionResult.Connected else ConnectionResult.Error
    }

    override suspend fun leave(interaction: ChatInputCommandInteraction): ConnectionResult = connectionResult {
        val guildId = interaction.data.guildId.value ?: return@connectionResult ConnectionResult.NoVoiceChannel
        if (musicService.disconnectAudio(guildId)) ConnectionResult.Disconnected else ConnectionResult.NoVoiceChannel
    }

    private suspend fun connectionResult(action: suspend () -> ConnectionResult): ConnectionResult = try {
        action()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        logger.warn("Could not change the voice connection", error)
        ConnectionResult.Error
    }
}
