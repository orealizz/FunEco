package su.funtime.eco.api

import java.util.UUID
import su.funtime.eco.economy.*
import su.funtime.eco.economy.expiration.ExpirationPolicy
import su.funtime.eco.economy.transaction.TransactionType

class FunEcoAPI(private val manager: EconomyManager) {
    fun balances(owner: UUID) = manager.balances(owner)
    fun balance(owner: UUID, currency: String) = manager.balance(owner, currency)
    fun has(owner: UUID, currency: String, amount: Long) = manager.has(owner, currency, amount)
    fun execute(operation: EconomyOperation) = manager.execute(operation)
    @JvmOverloads fun history(owner: UUID, currency: String, page: Int = 1) = manager.history(owner, currency, page)
    @JvmOverloads fun entries(owner: UUID, currency: String, page: Int = 1) = manager.entries(owner, currency, page)

    @JvmOverloads fun deposit(owner: UUID, currency: String, amount: Long, source: EconomySource,
        comment: String = "", expiration: ExpirationPolicy = ExpirationPolicy.Default, key: String? = null) =
        execute(EconomyOperation(owner, currency, TransactionType.ADD, amount, source, expiration, comment = comment, key = key))

    @JvmOverloads fun set(owner: UUID, currency: String, amount: Long, source: EconomySource,
        comment: String = "", expiration: ExpirationPolicy = ExpirationPolicy.Default, key: String? = null) =
        execute(EconomyOperation(owner, currency, TransactionType.SET, amount, source, expiration, comment = comment, key = key))

    @JvmOverloads fun withdraw(owner: UUID, currency: String, amount: Long, comment: String = "", key: String? = null) =
        execute(EconomyOperation(owner, currency, TransactionType.TAKE, amount, comment = comment, key = key))

    @JvmOverloads fun transfer(owner: UUID, recipient: UUID, currency: String, amount: Long,
        comment: String = "", key: String? = null) =
        execute(EconomyOperation(owner, currency, TransactionType.TRANSFER, amount, recipient = recipient, comment = comment, key = key))
}
