@file:OptIn(KordPreview::class)

package dev.rukhlovar

import dev.kord.common.annotation.KordPreview
import dev.kord.common.annotation.KordVoice
import dev.kord.core.Kord
import dev.kord.core.event.gateway.ReadyEvent
import dev.kord.core.event.interaction.ChatInputCommandInteractionCreateEvent
import dev.kord.core.event.interaction.SelectMenuInteractionCreateEvent
import dev.kord.core.on
import dev.kord.core.supplier.EntitySupplyStrategy
import dev.kord.gateway.Intent
import dev.kord.gateway.PrivilegedIntent
import dev.rukhlovar.commands.Command
import dev.rukhlovar.commands.ConnectionCommand
import dev.rukhlovar.commands.MusicPlayedCommand
import dev.rukhlovar.event_handlers.ConnectionEventHandler
import dev.rukhlovar.event_handlers.MusicPlayerEventHandler
import dev.rukhlovar.event_handlers.SelectMenuListener
import dev.rukhlovar.services.voice_connection.VoiceConnectionServiceImpl
import dev.rukhlovar.services.CommandRegistry
import dev.rukhlovar.services.music.MusicService
import dev.rukhlovar.services.music.PlayerManager
import dev.schlaubi.lavakord.kord.lavakord
import dev.schlaubi.lavakord.plugins.lavasrc.LavaSrc
import kotlin.time.Duration.Companion.seconds

@OptIn(KordVoice::class)
suspend fun main() {
    val token = System.getProperty("bot.token", null) ?: error("Token for bot must be passed in local.properties")
    val address = System.getProperty("bot.address", null) ?: error("Lavalink address must be passed in local.properties")
    val password = System.getProperty("bot.pass", null) ?: error("Lavalink password must be passed in local.properties")

    val kord = Kord(token) {
        defaultStrategy = EntitySupplyStrategy.cacheWithRestFallback
        configureDiscordRestJson()
    }
    configureDiscordGatewayJson(kord.gateway.gateways.values)
    val lavakord = kord.lavakord {
        link {
            autoReconnect = true
            retry = linear(2.seconds, 60.seconds, 10)
        }
        plugins {
            install(LavaSrc)
        }
    }.apply {
        addNode(
            serverUri = "ws://$address",
            password = password
        )
    }

    val playerManager = PlayerManager(lavakord)
    val musicService = MusicService(playerManager)
    val selectMenuListener = SelectMenuListener(musicService)

    val voiceConnectionService = VoiceConnectionServiceImpl(musicService)
    val connectionHandler = ConnectionEventHandler(voiceConnectionService)
    val musicPlayerEventHandler = MusicPlayerEventHandler(musicService, voiceConnectionService)

    val commands: List<Command> = listOf(
        //--------------------------------------------------------------------------------------------------------------
        // Connection

        ConnectionCommand.Join(connectionHandler),
        ConnectionCommand.Leave(connectionHandler),

        //--------------------------------------------------------------------------------------------------------------
        // Music

        MusicPlayedCommand.Play(musicPlayerEventHandler),
        MusicPlayedCommand.Stop(musicPlayerEventHandler),
        MusicPlayedCommand.Resume(musicPlayerEventHandler),
        MusicPlayedCommand.Remove(musicPlayerEventHandler),
        MusicPlayedCommand.Skip(musicPlayerEventHandler),
        MusicPlayedCommand.Queue(musicPlayerEventHandler),
    )
    val commandRegistry = CommandRegistry(kord, commands)
    commandRegistry.register()

    kord.on<ChatInputCommandInteractionCreateEvent> {
        commandRegistry.handleEvent(this)
    }

    kord.on<SelectMenuInteractionCreateEvent> {
        selectMenuListener.handle(this)
    }

    kord.on<ReadyEvent> {
        println("Bot started")
    }

    kord.login {
        @OptIn(PrivilegedIntent::class)
        intents += Intent.MessageContent
        intents += Intent.GuildVoiceStates
    }
}
