package dev.rukhlovar.event_handlers

import dev.kord.common.entity.Snowflake
import dev.kord.core.behavior.interaction.response.edit
import dev.kord.core.behavior.interaction.response.respond
import dev.kord.core.entity.interaction.SelectMenuInteraction
import dev.kord.core.event.interaction.SelectMenuInteractionCreateEvent
import dev.kord.rest.builder.message.AllowedMentionsBuilder
import dev.rukhlovar.models.ConnectionResult
import dev.rukhlovar.models.MenuChoice
import dev.rukhlovar.repositories.SessionStoreRepository
import dev.rukhlovar.services.music.MusicService
import dev.rukhlovar.services.voice_connection.VoiceConnectionService
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory

class SelectMenuListener(
    private val musicService: MusicService,
    private val voiceConnectionService: VoiceConnectionService,
) {
    private val logger = LoggerFactory.getLogger(SelectMenuListener::class.java)

    suspend fun handle(event: SelectMenuInteractionCreateEvent) {
        val interaction = event.interaction
        if (!SessionStoreRepository.isSelection(interaction.componentId)) return

        val guildId = interaction.data.guildId.value
        val index = interaction.values.singleOrNull()?.toIntOrNull()
        val choice = if (guildId != null && index != null) {
            SessionStoreRepository.take(interaction.componentId, interaction.user.id, guildId, index)
        } else {
            null
        }
        if (choice == null || guildId == null) {
            interaction.deferEphemeralResponse().respond {
                content = "Меню устарело или доступно только автору команды."
            }
            return
        }

        when (choice) {
            is MenuChoice.Play -> {
                val response = interaction.deferPublicMessageUpdate()
                val message = applySelection { play(interaction, guildId, choice) }
                response.edit {
                    content = message
                    components = mutableListOf()
                    allowedMentions = AllowedMentionsBuilder()
                }
            }
            is MenuChoice.Remove -> {
                val response = interaction.deferEphemeralResponse()
                val message = applySelection {
                    if (musicService.remove(guildId, choice.entry.id) != null) {
                        "Трек удалён из очереди."
                    } else {
                        "Этого трека уже нет в очереди."
                    }
                }
                response.respond { content = message }
            }
        }
    }

    private suspend fun play(
        interaction: SelectMenuInteraction,
        guildId: Snowflake,
        choice: MenuChoice.Play,
    ): String {
        val connection = voiceConnectionService.join(interaction)
        if (connection !is ConnectionResult.Connected) return connection.message

        val title = choice.track.info.title.take(1800)
        return when (val position = musicService.enqueue(guildId, connection.channelId, choice.track, interaction.channelId)) {
            null -> "Подключение изменилось. Вызовите /play ещё раз."
            0 -> "Сейчас играет «$title»."
            else -> "В очереди под номером $position — «$title»."
        }
    }

    private suspend fun applySelection(action: suspend () -> String): String =
        try {
            action()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logger.warn("Could not apply a track selection", error)
            "Не удалось выполнить действие. Повторите команду."
        }
}
