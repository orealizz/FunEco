package su.funtime.eco.account

import java.util.UUID
import su.funtime.eco.economy.*

data class BalanceEntry(
    val id: UUID,
    val owner: UUID,
    val currency: String,
    val original: Long,
    val remaining: Long,
    val source: EconomySource,
    val createdAt: Long,
    val expiresAt: Long?,
    val operation: UUID,
    val parent: UUID?
) {
    init {
        require(original > 0 && remaining in 0..original) { "Недопустимый остаток поступления" }
    }
}
