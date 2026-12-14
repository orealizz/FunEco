package su.funtime.eco.account

import java.util.UUID
import su.funtime.eco.economy.EconomyManager

class AccountManager(private val manager: EconomyManager) {
    fun load(owner: UUID) = manager.cache.load(owner) { manager.balances(owner) }
    fun release(owner: UUID) = manager.cache.invalidate(owner)
    fun snapshot(owner: UUID): EconomyAccount? {
        val account = manager.cache.snapshot(owner)
        if (account == null) load(owner)
        return account
    }
}
