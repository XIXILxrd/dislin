package dev.rukhlovar.event_handlers

import dev.kord.core.behavior.interaction.response.respond
import dev.kord.core.event.interaction.SelectMenuInteractionCreateEvent
import dev.rukhlovar.models.MenuChoice
import dev.rukhlovar.repositories.SessionStoreRepository
import dev.rukhlovar.services.music.MusicService
import dev.rukhlovar.services.voice_connection.getMemberChannelId
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory

class SelectMenuListener(private val musicService: MusicService) {
    private val logger = LoggerFactory.getLogger(SelectMenuListener::class.java)

    suspend fun handle(event: SelectMenuInteractionCreateEvent) {
        val interaction = event.interaction
        if (!SessionStoreRepository.isSelection(interaction.componentId)) return

        val response = interaction.deferEphemeralResponse()
        val guildId = interaction.data.guildId.value
        val index = interaction.values.singleOrNull()?.toIntOrNull()
        val choice = if (guildId != null && index != null) {
            SessionStoreRepository.take(interaction.componentId, interaction.user.id, guildId, index)
        } else {
            null
        }
        if (choice == null || guildId == null) {
            response.respond { content = "Меню устарело или доступно только автору команды." }
            return
        }

        val message = try {
            when (choice) {
                is MenuChoice.Play -> {
                    if (interaction.getMemberChannelId() != choice.channelId) {
                        "Вернитесь в голосовой канал или снова вызовите /play."
                    } else {
                        val position = musicService.enqueue(guildId, choice.channelId, choice.track, interaction.channelId)
                        when (position) {
                            null -> "Подключение изменилось. Вызовите /play ещё раз."
                            0 -> "Запрос на воспроизведение отправлен."
                            else -> "Трек добавлен в очередь под номером $position."
                        }
                    }
                }
                is MenuChoice.Remove -> {
                    if (musicService.remove(guildId, choice.entry.id) != null) {
                        "Трек удалён из очереди."
                    } else {
                        "Этого трека уже нет в очереди."
                    }
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logger.warn("Could not apply a track selection", error)
            "Не удалось выполнить действие. Повторите команду."
        }
        response.respond { content = message }
    }
}
