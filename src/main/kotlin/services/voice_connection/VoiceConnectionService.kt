package dev.rukhlovar.services.voice_connection

import dev.kord.common.entity.Snowflake
import dev.kord.core.entity.interaction.ChatInputCommandInteraction
import dev.kord.core.entity.interaction.Interaction
import dev.rukhlovar.models.ConnectionResult

interface VoiceConnectionService {

    suspend fun join(interaction: ChatInputCommandInteraction): ConnectionResult

    suspend fun leave(interaction: ChatInputCommandInteraction): ConnectionResult
}

internal suspend fun Interaction.getMemberChannelId(): Snowflake? {
    val guildId = data.guildId.value ?: return null
    return kord.defaultSupplier.getMemberVoiceStateOrNull(guildId, user.id)?.channelId
}
