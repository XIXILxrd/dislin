package dev.rukhlovar.services.music

import dev.arbjerg.lavalink.protocol.v4.LoadResult
import dev.arbjerg.lavalink.protocol.v4.Message.EmittedEvent.TrackEndEvent.AudioTrackEndReason
import dev.arbjerg.lavalink.protocol.v4.Track
import dev.kord.common.entity.Snowflake
import dev.schlaubi.lavakord.audio.Link
import dev.schlaubi.lavakord.audio.TrackEndEvent
import dev.schlaubi.lavakord.rest.loadItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

data class QueueEntry(val id: UUID, val track: Track, val textChannelId: Snowflake)

class GuildPlayer(private val link: Link) {
    private data class Playback(val entry: QueueEntry, val encodedTrack: String)

    private val mutex = Mutex()
    private val queue = ArrayDeque<QueueEntry>()
    private var playback: Playback? = null

    suspend fun onTrackEnd(event: TrackEndEvent): QueueEntry? = mutex.withLock {
        val active = playback ?: return@withLock null
        if (!event.reason.mayStartNext || active.encodedTrack != event.track.encoded) return@withLock null

        playback = null
        startNextLocked()
        active.entry.takeIf { event.reason == AudioTrackEndReason.LOAD_FAILED }
    }

    /** Returns null if the voice connection changed, or the entry's position (0 if it started). */
    suspend fun enqueue(channelId: Snowflake, track: Track, textChannelId: Snowflake): Int? = mutex.withLock {
        if (!isConnectedTo(channelId)) return@withLock null

        val entry = QueueEntry(UUID.randomUUID(), track, textChannelId)
        queue.addLast(entry)
        if (playback == null) {
            try {
                startNextLocked()
            } catch (error: Exception) {
                queue.remove(entry)
                throw error
            }
        }
        queue.indexOf(entry) + 1
    }

    suspend fun skip(): Track? = mutex.withLock {
        val skipped = playback ?: return@withLock null
        if (queue.isEmpty()) {
            link.player.stopTrack()
            playback = null
        } else {
            startNextLocked()
        }
        skipped.entry.track
    }

    suspend fun setPaused(paused: Boolean): Boolean = mutex.withLock {
        if (playback == null) return@withLock false
        if (link.player.paused != paused) link.player.pause(paused)
        true
    }

    suspend fun removeTrack(id: UUID): Track? = mutex.withLock {
        val index = queue.indexOfFirst { it.id == id }
        if (index < 0) null else queue.removeAt(index).track
    }

    suspend fun removeTrackAt(position: Long): Track? = mutex.withLock {
        if (position in 1L..queue.size.toLong()) queue.removeAt(position.toInt() - 1).track else null
    }

    suspend fun queue(): List<QueueEntry> = mutex.withLock { queue.toList() }

    suspend fun search(query: String, length: Int): List<Track> =
        when (val result = link.loadItem(query)) {
            is LoadResult.PlaylistLoaded -> result.data.tracks.take(length)
            is LoadResult.SearchResult -> result.data.tracks.take(length)
            is LoadResult.TrackLoaded -> listOf(result.data)
            is LoadResult.LoadFailed -> error("Lavalink returned a track loading error (${result.data.severity})")
            else -> emptyList()
        }

    suspend fun connectAudio(channelId: Snowflake): Boolean = mutex.withLock {
        if (isConnectedTo(channelId)) return@withLock true

        withTimeoutOrNull(10_000) {
            link.connectAudio(channelId.value)
            while (!isConnectedTo(channelId)) delay(100)
            true
        } ?: false
    }

    suspend fun disconnectAudio(): Boolean = mutex.withLock {
        if (link.state == Link.State.NOT_CONNECTED) {
            playback = null
            queue.clear()
            return@withLock false
        }

        if (playback != null) {
            link.player.stopTrack()
            playback = null
        }
        link.disconnectAudio()
        queue.clear()
        true
    }

    private fun isConnectedTo(channelId: Snowflake): Boolean =
        link.state == Link.State.CONNECTED && link.lastChannelId == channelId.value

    private suspend fun startNextLocked() {
        val next = queue.firstOrNull() ?: return
        val track = resolveForPlayback(next.track)
        link.player.playTrack(track) {
            pause = playback != null && link.player.paused
        }
        playback = Playback(next, track.encoded)
        queue.removeFirst()
    }

    private suspend fun resolveForPlayback(selected: Track): Track {
        val uri = selected.info.uri ?: return selected
        val candidates = when (val result = link.loadItem(uri)) {
            is LoadResult.TrackLoaded -> listOf(result.data)
            is LoadResult.PlaylistLoaded -> result.data.tracks
            is LoadResult.SearchResult -> result.data.tracks
            else -> emptyList()
        }
        return candidates.firstOrNull {
            it.info.identifier == selected.info.identifier && it.info.sourceName == selected.info.sourceName
        } ?: selected
    }
}
