package su.funtime.eco.command

import com.mojang.brigadier.arguments.StringArgumentType
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import su.funtime.eco.FunEco
import su.funtime.library.extension.sendFormatted
import su.funtime.eco.economy.*
import su.funtime.eco.economy.expiration.ExpirationPolicy
import su.funtime.eco.economy.transaction.TransactionType

internal class EcoCommand(plugin: FunEco) : EconomyCommand(plugin, "eco", listOf("eeco", "economy", "eeconomy")) {
    private val sources = EconomySource.entries.map { it.name.lowercase() }
    private val actions = listOf("add", "set", "take", "history", "reload")

    override fun Branch.build() {
        executes { source.usage("/eco <add|set|take|history|reload>") }
        arguments(emptyList())
    }

    private fun Branch.arguments(keys: List<String>) {
        val key = "arg" + keys.size
        val next = keys + key
        argument(key, StringArgumentType.word(), {
            val action = keys.firstOrNull()?.let { StringArgumentType.getString(this, it) }
            when (keys.size) {
                0 -> actions.filter { source.hasPermission("funeco.admin.$it") }
                1 -> if (action != "reload" && source.hasPermission("funeco.admin.$action")) names(source) else emptyList()
                2 -> currencies()
                4 -> if (action in listOf("add", "set")) sources + listOf("never", "30d") else emptyList()
                5 -> if (action in listOf("add", "set")) sources else emptyList()
                else -> emptyList()
            }
        }) {
            executes { handle(source, next.map { StringArgumentType.getString(this, it) }) }
            if (next.size < 6) arguments(next)
        }
    }

    private fun handle(sender: CommandSender, args: List<String>) {
        val action = args.first().lowercase()
        if (action !in actions) return sender.usage("/eco <add|set|take|history|reload>")
        if (!sender.hasPermission("funeco.admin.$action")) return sender.fail("Недостаточно прав.")
        if (action == "reload") {
            if (args.size != 1) return sender.usage("/eco reload")
            return plugin.reload { error ->
                if (error == null) sender.sendFormatted("<#00FF00>[✔] Настройки FunEco перезагружены.")
                else sender.fail(error)
            }
        }
        when (action) {
            "history" -> if (args.size !in 3..4) return sender.usage("/eco history <игрок> <валюта> [страница]")
            "take" -> if (args.size != 4) return sender.usage("/eco take <игрок> <валюта> <сумма>")
            else -> if (args.size !in 4..6) return sender.usage("/eco <add|set> <игрок> <валюта> <сумма> [срок] [источник]")
        }
        val target = sender.target(args[1]) ?: return
        val type = plugin.settings.currencies[args[2]] ?: return sender.fail("Неизвестная валюта.")
        if (action == "history") {
            val page = args.getOrElse(3) { "1" }.toIntOrNull() ?: 0
            return sender.history(target, type.id, page, "eco history " + args[1] + " " + type.id)
        }
        val amount = args[3].toLongOrNull() ?: return sender.fail("Укажите целую сумму.")
        val tail = args.drop(4).map { it.lowercase() }
        var source = if (action == "take") null else EconomySource.ADMIN
        var policy: ExpirationPolicy = ExpirationPolicy.Default
        if (tail.isNotEmpty()) {
            val first = tail.first()
            if (tail.size == 1 && first in sources) source = EconomySource.valueOf(first.uppercase())
            else {
                policy = when {
                    first == "never" -> ExpirationPolicy.Never
                    first.firstOrNull()?.isDigit() == true -> runCatching {
                        ExpirationPolicy.After(ExpirationPolicy.duration(first))
                    }.getOrNull() ?: return sender.fail("Некорректный срок.")
                    else -> return sender.fail("Укажите срок или источник admin, cashback, donate.")
                }
                if (tail.size == 2) source = EconomySource.entries.find { it.name.equals(tail.last(), true) }
                    ?: return sender.fail("Неизвестный источник.")
            }
        }
        val actor = (sender as? Player)?.uniqueId?.toString() ?: sender.name
        val operation = EconomyOperation(target.id, type.id, TransactionType.valueOf(action.uppercase()), amount,
            source, policy, initiator = actor)
        sender.respond(plugin.api.execute(operation)) { receipt ->
            if (receipt.id == null) sender.sendFormatted("<#FF6600>[i] <#FFFFE6>Баланс уже равен указанной сумме.")
            else sender.sendFormatted(
                "<#00FF00>[✔] <#FFFFE6>Баланс игрока <#FFFF00><target> <#FFFFE6>(<currency>): <#FFFF00><balance><#FFFFE6>.",
                "target" to target.name, "currency" to type.name, "balance" to receipt.balance)
        }
    }
}
