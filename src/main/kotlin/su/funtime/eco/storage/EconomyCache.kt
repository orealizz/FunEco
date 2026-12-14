package su.funtime.eco.storage

import java.util.UUID
import java.util.concurrent.CompletableFuture
import su.funtime.eco.account.EconomyAccount
import su.funtime.eco.economy.EconomyResult

class EconomyCache(private val capacity: Int = 4096) {
    private class Slot {
        val future = CompletableFuture<EconomyResult<EconomyAccount>>()
        var snapshot: EconomyAccount? = null
        var validUntil = Long.MAX_VALUE
    }

    private val slots = LinkedHashMap<UUID, Slot>(64, 0.75f, true)

    @Synchronized fun invalidate(owner: UUID) { slots.remove(owner) }
    @Synchronized fun clear() = slots.clear()

    @Synchronized fun snapshot(owner: UUID): EconomyAccount? {
        val slot = slots[owner] ?: return null
        return slot.snapshot.takeIf { System.currentTimeMillis() < slot.validUntil }
    }

    fun load(owner: UUID, fetch: () -> CompletableFuture<EconomyResult<EconomyAccount>>): CompletableFuture<EconomyResult<EconomyAccount>> {
        val slot = synchronized(this) {
            val current = slots[owner]
            if (current != null && System.currentTimeMillis() < current.validUntil) return current.future.copy()
            slots[owner] = Slot()
            if (slots.size > capacity) slots.remove(slots.keys.first())
            slots.getValue(owner)
        }
        fetch().whenComplete { result, error ->
            synchronized(this) {
                val now = System.currentTimeMillis()
                slot.snapshot = (result as? EconomyResult.Success)?.value
                slot.validUntil = if (slot.snapshot == null) now + 1000 else
                    minOf(now + 15000, slot.snapshot!!.balances.values.mapNotNull { it.nextExpiration }.minOrNull() ?: Long.MAX_VALUE)
            }
            if (error != null) slot.future.completeExceptionally(error) else slot.future.complete(result)
        }
        return slot.future.copy()
    }
}
