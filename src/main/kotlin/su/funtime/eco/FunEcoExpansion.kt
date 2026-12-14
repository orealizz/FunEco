package su.funtime.eco

import me.clip.placeholderapi.expansion.PlaceholderExpansion
import org.bukkit.OfflinePlayer
import su.funtime.eco.account.AccountManager

class FunEcoExpansion(private val plugin: FunEco, private val accounts: AccountManager) : PlaceholderExpansion() {
    override fun getIdentifier() = "funeco"
    override fun getAuthor() = "FunTime"
    override fun getVersion() = plugin.pluginMeta.version
    override fun persist() = true

    override fun onRequest(player: OfflinePlayer?, params: String): String? {
        if (player == null || !params.startsWith("balance_")) return null
        val currency = plugin.settings.currencies[params.removePrefix("balance_")] ?: return null
        return accounts.snapshot(player.uniqueId)?.balances?.get(currency.id)?.amount?.toString()
    }
}
