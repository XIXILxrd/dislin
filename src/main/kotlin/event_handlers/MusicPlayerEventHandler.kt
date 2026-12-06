package dev.rukhlovar.event_handlers

import dev.kord.common.annotation.KordPreview
import dev.kord.common.annotation.KordVoice
import dev.kord.common.entity.Snowflake
import dev.kord.core.behavior.interaction.response.respond
import dev.kord.core.entity.interaction.ChatInputCommandInteraction
import dev.kord.rest.builder.component.option
import dev.kord.rest.builder.message.actionRow
import dev.kord.rest.builder.message.embed
import dev.rukhlovar.commands.MusicPlayedCommand
import dev.rukhlovar.models.ConnectionResult
import dev.rukhlovar.models.MenuChoice
import dev.rukhlovar.models.TrackSource
import dev.rukhlovar.repositories.SessionStoreRepository
import dev.rukhlovar.services.music.MusicService
import dev.rukhlovar.services.music.QueueEntry
import dev.rukhlovar.services.voice_connection.VoiceConnectionService
import kotlinx.coroutines.CancellationException
import org.slf4j.LoggerFactory

@OptIn(KordPreview::class, KordVoice::class)
class MusicPlayerEventHandler(
    private val musicService: MusicService,
    private val voiceConnectionService: VoiceConnectionService,
) : Event.MusicPlayer {
    private val logger = LoggerFactory.getLogger(MusicPlayerEventHandler::class.java)

    override suspend fun play(interaction: ChatInputCommandInteraction) {
        val deferred = interaction.deferPublicResponse()
        val guildId = interaction.data.guildId.value
        val query = interaction.command.strings[MusicPlayedCommand.Play.QUERY_PARAM]?.trim()
        if (guildId == null || query.isNullOrEmpty()) {
            deferred.respond { content = "Укажите, какой трек искать." }
            return
        }

        val connection = voiceConnectionService.join(interaction)
        if (connection !is ConnectionResult.Connected) {
            deferred.respond { content = connection.message }
            return
        }

        val source = interaction.command.strings[MusicPlayedCommand.Play.SOURCE_PARAM] ?: TrackSource.YOUTUBE.prefix
        val choices = try {
            musicService.search(guildId, "$source:$query").map { MenuChoice.Play(it, connection.channelId) }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logger.warn("Lavalink track search failed (source {})", source, error)
            deferred.respond { content = "Бот подключился к каналу, но поиск треков завершился ошибкой." }
            return
        }

        if (choices.isEmpty()) {
            deferred.respond { content = "Ничего не найдено." }
            return
        }

        val menuId = SessionStoreRepository.save(interaction.user.id, guildId, choices)
        deferred.respond {
            content = "Выберите трек из результатов поиска."
            actionRow {
                stringSelect(menuId) {
                    choices.forEachIndexed { index, choice ->
                        option(optionLabel(index + 1, choice.track.info.title), index.toString())
                    }
                }
            }
        }
    }

    override suspend fun stop(interaction: ChatInputCommandInteraction) = setPaused(interaction, true)

    override suspend fun resume(interaction: ChatInputCommandInteraction) = setPaused(interaction, false)

    private suspend fun setPaused(interaction: ChatInputCommandInteraction, paused: Boolean) {
        reply(interaction) { guildId ->
            when {
                !musicService.setPaused(guildId, paused) -> "Сейчас нет трека для воспроизведения."
                paused -> "Воспроизведение на паузе. Продолжить можно командой /resume."
                else -> "Воспроизведение продолжено."
            }
        }
    }

    override suspend fun skip(interaction: ChatInputCommandInteraction) {
        reply(interaction) { guildId ->
            if (musicService.skip(guildId) == null) "Сейчас ничего не играет." else "Текущий трек пропущен."
        }
    }

    override suspend fun remove(interaction: ChatInputCommandInteraction) {
        val position = interaction.command.integers[MusicPlayedCommand.Remove.POSITION_PARAM]
        if (position != null) {
            reply(interaction) { guildId ->
                if (musicService.removeAt(guildId, position) == null) {
                    "Трека с таким номером нет в очереди."
                } else {
                    "Трек удалён из очереди."
                }
            }
            return
        }

        val deferred = interaction.deferPublicResponse()
        val guildId = interaction.data.guildId.value
        if (guildId == null) {
            deferred.respond { content = "Эта команда доступна только на сервере." }
            return
        }
        val queue = musicService.getQueue(guildId)
        val page = getPage(queue, interaction)
        if (page == null) {
            deferred.respond { content = queuePageError(queue) }
            return
        }

        val choices = page.entries.map { MenuChoice.Remove(it) }
        val menuId = SessionStoreRepository.save(interaction.user.id, guildId, choices)
        deferred.respond {
            content = "Выберите трек для удаления. Страница ${page.number} из ${page.total}."
            actionRow {
                stringSelect(menuId) {
                    choices.forEachIndexed { index, choice ->
                        option(optionLabel(page.offset + index + 1, choice.track.info.title), index.toString())
                    }
                }
            }
        }
    }

    override suspend fun queue(interaction: ChatInputCommandInteraction) {
        val deferred = interaction.deferPublicResponse()
        val guildId = interaction.data.guildId.value
        if (guildId == null) {
            deferred.respond { content = "Эта команда доступна только на сервере." }
            return
        }
        val queue = musicService.getQueue(guildId)
        val page = getPage(queue, interaction)
        if (page == null) {
            deferred.respond { content = queuePageError(queue) }
            return
        }

        deferred.respond {
            embed {
                title = "Очередь треков"
                description = page.entries.mapIndexed { index, entry ->
                    optionLabel(page.offset + index + 1, entry.track.info.title)
                }.joinToString("\n") + "\n\nСтраница ${page.number} из ${page.total}"
            }
        }
    }

    private suspend fun reply(interaction: ChatInputCommandInteraction, action: suspend (Snowflake) -> String) {
        val deferred = interaction.deferPublicResponse()
        val guildId = interaction.data.guildId.value
        val message = try {
            if (guildId == null) "Эта команда доступна только на сервере." else action(guildId)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            logger.warn("Playback command failed", error)
            "Не удалось выполнить команду."
        }
        deferred.respond { content = message }
    }

    private fun getPage(queue: List<QueueEntry>, interaction: ChatInputCommandInteraction): QueuePage? {
        val page = interaction.command.integers[MusicPlayedCommand.PAGE_PARAM] ?: 1L
        val total = pageCount(queue)
        if (page !in 1L..total.toLong()) return null
        val offset = (page.toInt() - 1) * PAGE_SIZE
        val end = offset + minOf(PAGE_SIZE, queue.size - offset)
        return QueuePage(page, total, offset, queue.subList(offset, end))
    }

    private fun queuePageError(queue: List<QueueEntry>): String =
        if (queue.isEmpty()) "Очередь пуста." else "Укажите страницу от 1 до ${pageCount(queue)}."

    private fun pageCount(queue: List<QueueEntry>): Int =
        ((queue.size.toLong() + PAGE_SIZE - 1) / PAGE_SIZE).toInt()

    private fun optionLabel(position: Int, title: String): String {
        val label = "$position. ${title.replace('\n', ' ').replace('\r', ' ').ifBlank { "Без названия" }}"
        if (label.length <= 100) return label
        val end = if (label[98].isHighSurrogate()) 98 else 99
        return label.take(end) + "…"
    }

    private data class QueuePage(val number: Long, val total: Int, val offset: Int, val entries: List<QueueEntry>)

    private companion object {
        const val PAGE_SIZE = 25
    }
}
