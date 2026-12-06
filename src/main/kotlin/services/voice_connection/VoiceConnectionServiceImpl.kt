package dev.rukhlovar.services.voice_connection

import dev.kord.core.entity.interaction.ChatInputCommandInteraction
import dev.kord.core.entity.interaction.Interaction
import dev.kord.rest.request.RestRequestException
import dev.rukhlovar.models.ConnectionResult
import dev.rukhlovar.services.music.MusicService
import dev.schlaubi.lavakord.InsufficientPermissionException
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory

class VoiceConnectionServiceImpl(private val musicService: MusicService) : VoiceConnectionService {
    private val logger = LoggerFactory.getLogger(VoiceConnectionServiceImpl::class.java)

    override suspend fun join(interaction: Interaction): ConnectionResult {
        val guildId = interaction.data.guildId.value ?: return ConnectionResult.NoVoiceChannel
        val channelId = try {
            interaction.getMemberChannelId()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logFailure("Could not read the user's Discord voice state", error)
            return ConnectionResult.VoiceStateUnavailable
        } ?: return ConnectionResult.NoVoiceChannel

        return try {
            musicService.connectAudio(guildId, channelId)
        } catch (error: CancellationException) {
            throw error
        } catch (error: InsufficientPermissionException) {
            logFailure("Discord voice channel rejected the bot's permissions", error)
            ConnectionResult.MissingPermissions
        } catch (error: RestRequestException) {
            logFailure("Discord rejected a request while connecting to voice", error)
            if (error.status.code == 403) ConnectionResult.MissingPermissions else ConnectionResult.JoinFailed
        } catch (error: Exception) {
            logFailure("Could not connect to Discord voice", error)
            ConnectionResult.JoinFailed
        }
    }

    override suspend fun leave(interaction: ChatInputCommandInteraction): ConnectionResult {
        val guildId = interaction.data.guildId.value ?: return ConnectionResult.AlreadyDisconnected
        return try {
            if (musicService.disconnectAudio(guildId)) ConnectionResult.Disconnected
            else ConnectionResult.AlreadyDisconnected
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logFailure("Could not disconnect from Discord voice", error)
            ConnectionResult.LeaveFailed
        }
    }

    private fun logFailure(message: String, error: Exception) {
        if (error is RestRequestException) {
            logger.warn("{} (HTTP {})", message, error.status.code)
        } else {
            logger.warn("{} ({})", message, error.javaClass.simpleName)
        }
    }
}
