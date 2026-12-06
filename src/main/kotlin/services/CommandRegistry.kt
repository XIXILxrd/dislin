package dev.rukhlovar.services

import dev.kord.common.entity.Snowflake
import dev.kord.core.Kord
import dev.kord.core.event.interaction.ChatInputCommandInteractionCreateEvent
import dev.rukhlovar.commands.Command
import kotlinx.coroutines.flow.collect

class CommandRegistry(private val kord: Kord, commands: List<Command>) {
    private val commandsByName = commands.associateBy(Command::name)
    private val localGuildId = Snowflake(435098282130276352)

    suspend fun register() {
        kord.createGuildApplicationCommands(localGuildId) {
            for (command in commandsByName.values) {
                input(command.name, command.description) { command.configure(this) }
            }
        }.collect { command -> println("Registered command ${command.name}") }
    }

    suspend fun handleEvent(event: ChatInputCommandInteractionCreateEvent) {
        commandsByName[event.interaction.command.rootName]?.execute(event)
    }
}
