package dev.rukhlovar.services.music

import dev.kord.common.entity.Snowflake
import dev.kord.core.Kord
import dev.kord.core.behavior.channel.createMessage
import dev.kord.core.entity.channel.MessageChannel
import dev.schlaubi.lavakord.LavaKord
import dev.schlaubi.lavakord.audio.TrackEndEvent
import dev.schlaubi.lavakord.audio.on
import dev.schlaubi.lavakord.kord.getLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

class PlayerManager(private val lavakord: LavaKord, private val kord: Kord) {
    private val logger = LoggerFactory.getLogger(PlayerManager::class.java)
    private val players = ConcurrentHashMap<Snowflake, GuildPlayer>()

    init {
        lavakord.on<TrackEndEvent> {
            val failed = try {
                players[Snowflake(guildId)]?.onTrackEnd(this)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logger.warn("Could not start the next queued track", error)
                null
            } ?: return@on

            try {
                kord.getChannelOf<MessageChannel>(failed.textChannelId)?.createMessage {
                    content = if (failed.track.info.sourceName == "youtube") {
                        "YouTube не предоставил аудиопоток для выбранного трека. Попробуйте другой трек или SoundCloud."
                    } else {
                        "Не удалось воспроизвести выбранный трек."
                    }
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logger.warn("Could not report a playback failure to Discord", error)
            }
        }
    }

    fun get(guildId: Snowflake): GuildPlayer? = players[guildId]

    suspend fun awaitNode(): Boolean = withTimeoutOrNull(10_000) {
        while (lavakord.nodes.none { it.available }) delay(100)
        true
    } ?: false

    fun getOrCreate(guildId: Snowflake): GuildPlayer = players.computeIfAbsent(guildId) {
        GuildPlayer(lavakord.getLink(it))
    }
}
