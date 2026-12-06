package dev.rukhlovar.models

import dev.kord.common.entity.Snowflake

sealed class ConnectionResult(val message: String) {
    data class Connected(val channelId: Snowflake) : ConnectionResult("Бот подключился к голосовому каналу.")
    data object Disconnected : ConnectionResult("Бот вышел из голосового канала.")
    data object AlreadyDisconnected : ConnectionResult("Бот уже вне голосового канала.")
    data object NoVoiceChannel : ConnectionResult("Сначала войдите в голосовой канал.")
    data object VoiceStateUnavailable : ConnectionResult("Не удалось определить ваш голосовой канал.")
    data object MissingPermissions : ConnectionResult(
        "Проверьте, что у бота есть права «Просматривать канал» и «Подключаться» и что канал не заполнен."
    )
    data object LavalinkUnavailable : ConnectionResult("Lavalink пока недоступен. Повторите команду чуть позже.")
    data object TimedOut : ConnectionResult("Discord не подтвердил подключение к голосовому каналу вовремя.")
    data object JoinFailed : ConnectionResult("Не удалось подключиться к голосовому каналу. Подробности в логах бота.")
    data object LeaveFailed : ConnectionResult("Не удалось выйти из голосового канала. Подробности в логах бота.")
}
