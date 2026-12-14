package su.funtime.eco.economy.expiration

import java.time.Duration
import java.time.Instant

sealed interface ExpirationPolicy {
    data object Default : ExpirationPolicy
    data object Never : ExpirationPolicy
    data class After(val duration: Duration) : ExpirationPolicy
    data class At(val instant: Instant) : ExpirationPolicy

    companion object {
        fun duration(text: String): Duration {
            require(text.matches(Regex("[1-9][0-9]*[smhd]"))) { "Неверный срок: $text" }
            val scale = when (text.last()) {
                's' -> 1L
                'm' -> 60L
                'h' -> 3600L
                else -> 86400L
            }
            return Duration.ofSeconds(Math.multiplyExact(text.dropLast(1).toLong(), scale))
        }
    }
}
