package dev.rukhlovar.repositories

import dev.kord.common.entity.Snowflake
import dev.rukhlovar.models.MenuChoice
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object SessionStoreRepository {
    private const val PREFIX = "dislin:"
    private const val LIFETIME_SECONDS = 900L

    private data class Session(
        val userId: Snowflake,
        val guildId: Snowflake,
        val choices: List<MenuChoice>,
        val expiresAt: Instant,
    )

    private val sessions = ConcurrentHashMap<String, Session>()

    fun isSelection(componentId: String): Boolean =
        componentId.startsWith(PREFIX) || componentId in setOf("track_select", "track_remove")

    fun save(userId: Snowflake, guildId: Snowflake, choices: List<MenuChoice>): String {
        val now = Instant.now()
        sessions.values.removeIf { !now.isBefore(it.expiresAt) }

        val id = PREFIX + UUID.randomUUID()
        sessions[id] = Session(userId, guildId, choices, now.plusSeconds(LIFETIME_SECONDS))
        return id
    }

    fun take(id: String, userId: Snowflake, guildId: Snowflake, index: Int): MenuChoice? {
        val session = sessions[id] ?: return null
        if (!Instant.now().isBefore(session.expiresAt)) {
            sessions.remove(id, session)
            return null
        }
        if (session.userId != userId || session.guildId != guildId) return null
        val choice = session.choices.getOrNull(index) ?: return null
        return choice.takeIf { sessions.remove(id, session) }
    }
}
