package su.funtime.eco.economy

import java.util.UUID
import java.util.concurrent.*
import su.funtime.eco.economy.currency.*
import su.funtime.eco.economy.expiration.ExpirationPolicy
import su.funtime.eco.economy.transaction.TransactionType
import su.funtime.eco.storage.*

class EconomyManager(
    private val storage: EconomyStorage,
    private val registry: () -> CurrencyRegistry,
    private val publish: (EconomyOperation, Receipt) -> Unit,
    private val report: (Exception) -> Unit
) {
    val cache = EconomyCache()
    @Volatile private var running = true

    fun stop() {
        running = false
        cache.clear()
    }

    private fun <T> submit(action: () -> T): CompletableFuture<EconomyResult<T>> {
        if (!running) return CompletableFuture.completedFuture(EconomyResult.Failure(Reason.STOPPED))
        return storage.submit<EconomyResult<T>> {
            if (!running) throw Refusal(Reason.STOPPED)
            EconomyResult.Success(action())
        }.exceptionally { error ->
            val cause = (error as? CompletionException)?.cause ?: error
            when {
                cause is Refusal -> EconomyResult.Failure(cause.reason)
                !running -> EconomyResult.Failure(Reason.STOPPED)
                else -> {
                    if (cause is Exception) report(cause)
                    EconomyResult.Failure(Reason.STORAGE)
                }
            }
        }
    }

    private fun currency(id: String) = registry()[id] ?: throw Refusal(Reason.CURRENCY)

    fun balances(owner: UUID) = submit { storage.account(owner, registry().all.map { it.id }) }

    private fun read(owner: UUID, id: String): Long {
        val code = currency(id).id
        return storage.account(owner, listOf(code)).balances.getValue(code).amount
    }

    fun balance(owner: UUID, id: String) = submit { read(owner, id) }
    fun has(owner: UUID, id: String, amount: Long) = submit {
        if (amount < 0) throw Refusal(Reason.AMOUNT)
        read(owner, id) >= amount
    }

    fun history(owner: UUID, id: String, page: Int) = submit {
        if (page < 1) throw Refusal(Reason.ARGUMENT)
        storage.history(owner, currency(id).id, page)
    }

    fun entries(owner: UUID, id: String, page: Int) = submit {
        if (page < 1) throw Refusal(Reason.ARGUMENT)
        storage.entries(owner, currency(id).id, page)
    }

    private fun expiration(request: EconomyOperation, type: CurrencyType, now: Long): Long? {
        val expires = try {
            when (val policy = request.expiration) {
                ExpirationPolicy.Default -> type.lifetimeMillis?.let { Math.addExact(now, it) }
                ExpirationPolicy.Never -> null
                is ExpirationPolicy.At -> policy.instant.toEpochMilli()
                is ExpirationPolicy.After -> Math.addExact(now, policy.duration.toMillis())
            }
        } catch (_: ArithmeticException) {
            throw Refusal(Reason.EXPIRATION)
        }
        if (expires != null && expires <= now) throw Refusal(Reason.EXPIRATION)
        return expires
    }

    private fun committed(request: EconomyOperation, change: EconomyStorage.Change): Receipt {
        val receipt = change.receipt
        if (!running || receipt.replay) return receipt
        try {
            change.balances.forEach { (owner, balance) -> cache.update(owner, balance, change.version) }
            if (receipt.id != null) publish(request, receipt)
        } catch (e: Exception) {
            report(e)
        }
        return receipt
    }

    fun execute(operation: EconomyOperation) = submit {
        val type = currency(operation.currency)
        val request = operation.copy(currency = type.id)
        if (request.type == TransactionType.EXPIRE) throw Refusal(Reason.ARGUMENT)
        if (request.amount < 0 || request.amount == 0L && request.type != TransactionType.SET) throw Refusal(Reason.AMOUNT)
        if ((request.type == TransactionType.TRANSFER) != (request.recipient != null) ||
            request.owner == request.recipient) throw Refusal(Reason.TARGET)
        if (request.comment.length > 512 || request.initiator.length !in 1..128 ||
            request.key?.let { it.isBlank() || it.length > 256 } == true) throw Refusal(Reason.ARGUMENT)
        storage.execute(request, type.maximum) { expiration(request, type, it) }.let { committed(request, it) }
    }

    internal fun expire() = submit {
        storage.expire { owner, currency, change ->
            committed(EconomyOperation(owner, currency, TransactionType.EXPIRE, -change.receipt.delta), change)
        }
    }
}
