package su.funtime.eco.account

import java.util.UUID
import su.funtime.eco.economy.EconomyManager

class AccountManager(private val manager: EconomyManager) {
    fun placeholder(owner: UUID, currency: String): String =
        snapshot(owner)?.balances?.get(currency)?.amount?.toString().orEmpty()

    fun load(owner: UUID) = manager.cache.load(owner) { manager.balances(owner) }
    fun release(owner: UUID) = manager.cache.invalidate(owner)
    fun snapshot(owner: UUID): EconomyAccount? {
        if (manager.cache.needsRefresh(owner)) load(owner)
        return manager.cache.snapshot(owner)
    }
}
