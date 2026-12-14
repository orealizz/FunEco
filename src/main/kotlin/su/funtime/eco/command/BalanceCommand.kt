package su.funtime.eco.command

import com.mojang.brigadier.arguments.StringArgumentType
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import su.funtime.eco.FunEco
import su.funtime.library.extension.sendFormatted
import su.funtime.eco.economy.EconomyResult
import su.funtime.library.command.AbstractCommand
import java.util.UUID
import java.util.concurrent.CompletableFuture

internal data class Target(val id: UUID, val name: String)

internal abstract class EconomyCommand(
    protected val plugin: FunEco, label: String, aliases: List<String> = emptyList()
) : AbstractCommand(label, aliases) {
    protected fun CommandSender.fail(reason: String) {
        sendFormatted("<#FF0000>[✘] <#FFFFE6><reason>", "reason" to reason)
    }

    protected fun CommandSender.usage(syntax: String) {
        sendFormatted("<#FF6600>[i] <#FFFFE6>Используйте <#FFFF00><syntax>", "syntax" to syntax)
    }

    protected fun CommandSender.target(input: String): Target? {
        val uuid = runCatching { UUID.fromString(input) }.getOrNull()?.takeIf { it.toString().equals(input, true) }
        if (uuid != null) return Target(uuid, input)
        val player = plugin.server.getPlayerExact(input) ?: plugin.server.getOfflinePlayerIfCached(input)
        if (player == null || !player.isOnline && !player.hasPlayedBefore()) {
            sendFormatted("<#FF0000>[✘] <#FFFFE6>Игрок <#FFFF00><target> <#FFFFE6>не найден.", "target" to input)
            return null
        }
        return Target(player.uniqueId, player.name ?: input)
    }

    protected fun names(sender: CommandSender) = plugin.server.onlinePlayers
        .filter { sender !is Player || sender.canSee(it) }.map { it.name }

    protected fun currencies() = plugin.settings.currencies.all.map { it.id }

    protected fun CommandSender.view() = EconomyView(plugin.settings, this)

    protected fun <T> CommandSender.respond(future: CompletableFuture<EconomyResult<T>>, action: (T) -> Unit) {
        val config = plugin.settings
        future.whenComplete { result, _ ->
            plugin.sync {
                if (this is Player && !isOnline) return@sync
                when (result) {
                    is EconomyResult.Success -> if (config === plugin.settings || result.value is su.funtime.eco.economy.Receipt)
                        action(result.value) else fail("Настройки изменились. Повторите запрос.")
                    is EconomyResult.Failure -> fail(result.reason.message)
                    null -> fail("Не удалось выполнить операцию.")
                }
            }
        }
    }

    protected fun CommandSender.history(target: Target, currency: String, page: Int, route: String) {
        val type = plugin.settings.currencies[currency] ?: return fail("Неизвестная валюта.")
        if (page < 1) return fail("Укажите положительный номер страницы.")
        respond(plugin.api.balance(target.id, type.id)) { amount ->
            respond(plugin.api.history(target.id, type.id, page)) { history ->
                val view = view()
                sendMessage(view.single(type, target.name, amount))
                view.history(history, type, target.name, route).forEach { sendMessage(it) }
            }
        }
    }
}

internal class BalanceCommand(plugin: FunEco) : EconomyCommand(plugin, "balance") {
    override fun Branch.build() {
        executes {
            val player = source as? Player
            if (player == null) source.usage("/balance <игрок> [валюта]")
            else show(player, Target(player.uniqueId, player.name), null)
        }
        argument("player", StringArgumentType.word(), { if (source.hasPermission("funeco.balance.others")) names(source) else listOf(source.name) }) {
            executes { lookup(source, StringArgumentType.getString(this, "player"), null) }
            argument("currency", StringArgumentType.word(), { currencies() }) {
                executes { lookup(source, StringArgumentType.getString(this, "player"), StringArgumentType.getString(this, "currency")) }
            }
        }
    }

    private fun lookup(sender: CommandSender, input: String, currency: String?) {
        if (!sender.hasPermission("funeco.balance.others") && (sender !is Player ||
            !input.equals(sender.name, true) && !input.equals(sender.uniqueId.toString(), true))) {
            return sender.fail("Нет права просматривать чужие балансы.")
        }
        val target = sender.target(input) ?: return
        show(sender, target, currency)
    }

    private fun show(sender: CommandSender, target: Target, currency: String?) {
        if (currency == null) sender.respond(plugin.api.balances(target.id)) { account ->
            sender.view().balance(account, target.name, (sender as? Player)?.uniqueId == target.id).forEach { sender.sendMessage(it) }
        } else {
            val type = plugin.settings.currencies[currency] ?: return sender.fail("Неизвестная валюта.")
            sender.respond(plugin.api.balance(target.id, currency)) { sender.sendMessage(sender.view().single(type, target.name, it)) }
        }
    }
}
