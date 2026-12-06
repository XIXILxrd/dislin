package dev.rukhlovar

import dev.kord.core.builder.kord.KordBuilder
import dev.kord.gateway.DefaultGateway
import dev.kord.gateway.ratelimit.IdentifyRateLimiter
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

internal fun KordBuilder.configureDiscordGatewayJson() {
    // Kord 0.18.0 has no parser option and wraps each gateway in CachingGateway.
    // Configure the underlying parser before handing the gateway to Kord.
    val parserField = DefaultGateway::class.java.getDeclaredField("jsonParser")
    parserField.isAccessible = true
    gateways { resources, shards ->
        val sharedRateLimiter = IdentifyRateLimiter(resources.maxConcurrency, defaultDispatcher)
        shards.map {
            DefaultGateway {
                client = resources.httpClient
                identifyRateLimiter = sharedRateLimiter
            }.also { gateway ->
                val parser = parserField.get(gateway) as Json
                parserField.set(gateway, Json(parser) { coerceInputValues = true })
            }
        }
    }
}
