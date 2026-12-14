package su.funtime.eco.economy.transaction

import java.util.UUID
import su.funtime.eco.economy.*

data class EconomyTransaction(
    val id: UUID,
    val owner: UUID,
    val currency: String,
    val type: TransactionType,
    val delta: Long,
    val createdAt: Long,
    val initiator: String,
    val comment: String,
    val counterpart: UUID?,
    val status: TransactionStatus,
    val parts: List<Allocation>
)

data class Allocation(val entry: UUID, val amount: Long, val source: EconomySource, val expiresAt: Long?)
data class History(val rows: List<EconomyTransaction>, val page: Int, val pages: Int)
