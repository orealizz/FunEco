package su.funtime.eco.economy

import java.util.UUID
import su.funtime.eco.economy.transaction.TransactionType
import su.funtime.eco.economy.expiration.ExpirationPolicy

data class EconomyOperation(
    val owner: UUID,
    val currency: String,
    val type: TransactionType,
    val amount: Long,
    val source: EconomySource? = null,
    val expiration: ExpirationPolicy = ExpirationPolicy.Default,
    val recipient: UUID? = null,
    val initiator: String = "Внешний плагин",
    val comment: String = "",
    val key: String? = null
)
