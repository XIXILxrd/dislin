package dev.rukhlovar.services.music

import dev.kord.common.entity.Snowflake
import dev.schlaubi.lavakord.LavaKord
import dev.schlaubi.lavakord.audio.TrackEndEvent
import dev.schlaubi.lavakord.audio.on
import dev.schlaubi.lavakord.kord.getLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.slf4j.LoggerFactory
import java.util.concurrent.ConcurrentHashMap

class PlayerManager(private val lavakord: LavaKord) {
    private val logger = LoggerFactory.getLogger(PlayerManager::class.java)
    private val players = ConcurrentHashMap<Snowflake, GuildPlayer>()

    init {
        lavakord.on<TrackEndEvent> {
            try {
                players[Snowflake(guildId)]?.onTrackEnd(this)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                logger.warn("Could not start the next queued track", error)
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
