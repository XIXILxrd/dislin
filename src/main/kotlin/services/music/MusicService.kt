package dev.rukhlovar.services.music

import dev.arbjerg.lavalink.protocol.v4.Track
import dev.kord.common.entity.Snowflake
import dev.rukhlovar.models.ConnectionResult
import java.util.UUID

class MusicService(private val playerManager: PlayerManager) {
    suspend fun enqueue(guildId: Snowflake, channelId: Snowflake, track: Track, textChannelId: Snowflake): Int? =
        playerManager.get(guildId)?.enqueue(channelId, track, textChannelId)

    suspend fun skip(guildId: Snowflake): Track? = playerManager.get(guildId)?.skip()

    suspend fun setPaused(guildId: Snowflake, paused: Boolean): Boolean =
        playerManager.get(guildId)?.setPaused(paused) ?: false

    suspend fun remove(guildId: Snowflake, entryId: UUID): Track? =
        playerManager.get(guildId)?.removeTrack(entryId)

    suspend fun removeAt(guildId: Snowflake, position: Long): Track? =
        playerManager.get(guildId)?.removeTrackAt(position)

    suspend fun getQueue(guildId: Snowflake): List<QueueEntry> =
        playerManager.get(guildId)?.queue().orEmpty()

    suspend fun search(guildId: Snowflake, query: String): List<Track> {
        check(playerManager.awaitNode()) { "Lavalink is unavailable" }
        return playerManager.getOrCreate(guildId).search(query, MAX_RESULT_LENGTH)
    }

    suspend fun connectAudio(guildId: Snowflake, channelId: Snowflake): ConnectionResult {
        if (!playerManager.awaitNode()) return ConnectionResult.LavalinkUnavailable
        return if (playerManager.getOrCreate(guildId).connectAudio(channelId)) {
            ConnectionResult.Connected(channelId)
        } else {
            ConnectionResult.TimedOut
        }
    }

    suspend fun disconnectAudio(guildId: Snowflake): Boolean =
        playerManager.get(guildId)?.disconnectAudio() ?: false

    companion object {
        private const val MAX_RESULT_LENGTH = 10
    }
}
