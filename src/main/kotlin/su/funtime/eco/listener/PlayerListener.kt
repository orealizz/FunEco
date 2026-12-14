package su.funtime.eco.listener

import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import su.funtime.eco.account.AccountManager

class PlayerListener(private val accounts: AccountManager) : Listener {
    @EventHandler fun join(event: PlayerJoinEvent) {
        accounts.load(event.player.uniqueId)
    }

    @EventHandler fun quit(event: PlayerQuitEvent) {
        accounts.release(event.player.uniqueId)
    }
}
