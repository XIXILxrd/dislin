package dev.rukhlovar

import dev.kord.core.builder.kord.KordBuilder
import dev.kord.gateway.DefaultGateway
import dev.kord.gateway.Gateway
import dev.kord.rest.request.KtorRequestHandler
import kotlinx.serialization.json.Json
import kotlin.time.ExperimentalTime

internal val discordRestJson = Json {
    allowStructuredMapKeys = true
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

@OptIn(ExperimentalTime::class)
internal fun KordBuilder.configureDiscordRestJson() {
    requestHandler { resources ->
        KtorRequestHandler(
            client = resources.httpClient,
            parser = discordRestJson,
            token = resources.token,
        )
    }
}

internal fun configureDiscordGatewayJson(gateways: Collection<Gateway>) {
    // Kord 0.18.0 has no gateway parser option. Set it before login starts the shards.
    val parserField = DefaultGateway::class.java.getDeclaredField("jsonParser")
    parserField.isAccessible = true
    gateways.filterIsInstance<DefaultGateway>().forEach { shard ->
        val parser = parserField.get(shard) as Json
        parserField.set(shard, Json(parser) { coerceInputValues = true })
    }
}
