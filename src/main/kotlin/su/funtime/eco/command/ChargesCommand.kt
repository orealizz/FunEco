package su.funtime.eco.command

import com.mojang.brigadier.arguments.StringArgumentType
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import su.funtime.eco.FunEco

internal class ChargesCommand(plugin: FunEco) : EconomyCommand(plugin, "charges") {
    override fun Branch.build() {
        executes { show(source, 1) }
        argument("page", StringArgumentType.word()) {
            executes { show(source, StringArgumentType.getString(this, "page").toIntOrNull() ?: 0) }
        }
    }

    private fun show(sender: CommandSender, page: Int) {
        if (sender !is Player) return sender.fail("Эта команда доступна только игрокам.")
        sender.history(Target(sender.uniqueId, sender.name), "charge", page, "charges")
    }
}
