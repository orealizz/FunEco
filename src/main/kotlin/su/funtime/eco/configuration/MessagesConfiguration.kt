package su.funtime.eco.configuration

import net.kyori.adventure.text.Component
import org.bukkit.command.CommandSender
import su.funtime.eco.economy.currency.CurrencyType
import su.funtime.library.configuration.Configuration
import su.funtime.library.configuration.annotation.ConfigFile
import su.funtime.library.text.TextFormatter
import su.funtime.library.text.placeholder.PlaceholderContext
import su.funtime.library.text.placeholder.PlaceholderParser

@ConfigFile("messages.yml")
class MessagesConfiguration : Configuration() {
    var messages = Messages()

    class Messages {
        var currencyAmountFormat = ""
        var balance = Balance()
        var operations = mapOf<String, String>()
        var history = History()
    }

    class Balance {
        var other = ""
        var selfHeader = ""
        var otherHeader = ""
        var footer = listOf<String>()
    }

    class History {
        var header = ""
        var empty = ""
        var page = mapOf<String, String>()
        var format = mapOf<String, String>()
    }

    override fun validate() {
        val balance = messages.balance
        val history = messages.history
        require(balance.footer.isNotEmpty()) { "Не задан messages.balance.footer" }
        val required = listOf(messages.currencyAmountFormat, balance.other, balance.selfHeader, balance.otherHeader,
            messages.operations["minus"], messages.operations["plus"], history.header, history.empty,
            history.page["next"], history.page["previous"], history.format["default"], history.format["expires"],
            history.format["consumed"])
        require(required.none { it.isNullOrBlank() }) { "В messages.yml отсутствуют обязательные сообщения" }
    }
}

internal fun formatAmount(template: String, type: CurrencyType, amount: Long, sender: CommandSender?): Component {
    val raw = amount.toString()
    val nested = "%formatter_number_format_<currencyAmount>%"
    val context = PlaceholderContext(sender = sender, values = mapOf("currencyamount" to raw))
    val number = if (nested in template) {
        val query = PlaceholderParser.parse(nested, context)
        runCatching { PlaceholderParser.parse(query, context) }.getOrNull()?.takeUnless { it.isBlank() || '%' in it } ?: raw
    } else raw
    val format = template.replace(nested, "<formatted_number>").let {
        if (type.suffix.isEmpty()) it.removeSuffix(" <currencySuffix>") else it
    }
    return TextFormatter.miniMessage(format, PlaceholderContext(sender = sender, values = mapOf(
        "formatted_number" to number, "currencyamount" to raw, "currencysuffix" to type.suffix, "currencyname" to type.name)))
}
