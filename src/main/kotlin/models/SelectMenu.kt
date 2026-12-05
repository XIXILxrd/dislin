package dev.rukhlovar.models

import dev.arbjerg.lavalink.protocol.v4.Track
import dev.kord.common.entity.Snowflake
import dev.rukhlovar.services.music.QueueEntry

sealed interface MenuChoice {
    val track: Track

    data class Play(override val track: Track, val channelId: Snowflake) : MenuChoice

    data class Remove(val entry: QueueEntry) : MenuChoice {
        override val track: Track get() = entry.track
    }
}
