package su.funtime.eco.storage

import java.util.UUID
import java.util.concurrent.CompletableFuture
import su.funtime.eco.account.AccountBalance
import su.funtime.eco.account.EconomyAccount
import su.funtime.eco.economy.EconomyResult

class EconomyCache(private val capacity: Int = 4096, private val clock: () -> Long = System::currentTimeMillis) {
    private class Slot {
        var loading: CompletableFuture<EconomyResult<EconomyAccount>>? = null
        var snapshot: EconomyAccount? = null
        var refreshAt = 0L
        var discardAt = 0L
        val versions = mutableMapOf<String, Long>()
    }

    private val slots = object : LinkedHashMap<UUID, Slot>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<UUID, Slot>) = size > capacity
    }

    @Synchronized fun invalidate(owner: UUID) { slots.remove(owner) }
    @Synchronized fun clear() = slots.clear()

    @Synchronized fun refreshAll() {
        for (slot in slots.values) {
            slot.refreshAt = 0
            slot.loading = null
        }
    }

    @Synchronized fun needsRefresh(owner: UUID): Boolean {
        val slot = slots[owner] ?: return true
        return slot.loading == null && clock() >= slot.refreshAt
    }

    @Synchronized fun snapshot(owner: UUID): EconomyAccount? {
        val slot = slots[owner] ?: return null
        val account = slot.snapshot ?: return null
        val now = clock()
        if (now >= slot.discardAt) return null
        if (account.balances.values.none { (it.nextExpiration ?: Long.MAX_VALUE) <= now }) return account
        return EconomyAccount(owner, java.util.Map.copyOf(account.balances.filterValues {
            (it.nextExpiration ?: Long.MAX_VALUE) > now
        }))
    }

    @Synchronized internal fun update(owner: UUID, balance: AccountBalance, version: Long) {
        val slot = slots.getOrPut(owner) { Slot() }
        if (version <= (slot.versions[balance.currency] ?: 0L)) return
        slot.versions[balance.currency] = version
        val now = clock()
        val previous = slot.snapshot.takeIf { now < slot.discardAt }
        val values = previous?.balances.orEmpty() + (balance.currency to balance)
        slot.snapshot = EconomyAccount(owner, java.util.Map.copyOf(values))
        slot.loading = null
        if (previous == null) {
            slot.discardAt = now + 60000
            slot.refreshAt = 0
        }
        slot.refreshAt = minOf(slot.refreshAt, balance.nextExpiration ?: Long.MAX_VALUE)
    }

    fun load(owner: UUID, fetch: () -> CompletableFuture<EconomyResult<EconomyAccount>>): CompletableFuture<EconomyResult<EconomyAccount>> {
        val pending = CompletableFuture<EconomyResult<EconomyAccount>>()
        val slot = synchronized(this) {
            val current = slots.getOrPut(owner) { Slot() }
            current.loading?.let { return it.copy() }
            val cached = current.snapshot
            if (cached != null && clock() < current.refreshAt && clock() < current.discardAt) {
                return CompletableFuture.completedFuture(EconomyResult.Success(cached))
            }
            current.loading = pending
            current
        }
        val request = try { fetch() } catch (error: Exception) { CompletableFuture.failedFuture(error) }
        request.whenComplete { result, error ->
            synchronized(this) {
                if (slot.loading === pending) {
                    slot.loading = null
                    val now = clock()
                    if (result is EconomyResult.Success) {
                        slot.snapshot = result.value
                        val due = result.value.balances.values.mapNotNull { it.nextExpiration }.minOrNull()
                        slot.refreshAt = minOf(now + 15000, due ?: Long.MAX_VALUE)
                        slot.discardAt = now + 60000
                    } else slot.refreshAt = now + 1000
                }
            }
            if (error != null) pending.completeExceptionally(error) else pending.complete(result)
        }
        return pending.copy()
    }
}
