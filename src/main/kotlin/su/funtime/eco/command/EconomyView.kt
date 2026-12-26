package su.funtime.eco.command

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import net.kyori.adventure.text.Component
import su.funtime.eco.account.EconomyAccount
import org.bukkit.command.CommandSender
import su.funtime.library.text.TextFormatter
import su.funtime.library.text.placeholder.PlaceholderContext
import su.funtime.eco.configuration.Settings
import su.funtime.eco.configuration.formatAmount
import su.funtime.eco.economy.currency.CurrencyType
import su.funtime.eco.economy.transaction.*

internal class EconomyView(private val config: Settings, private val sender: CommandSender?) {
    private val messages = config.messages.messages
    private fun parse(template: String, vararg values: Pair<String, Any>) =
        TextFormatter.miniMessage(template, PlaceholderContext(sender = sender, values = mapOf(*values)))
    private val date = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneId.of("Europe/Moscow"))

    fun balance(account: EconomyAccount, target: String, self: Boolean): List<Component> = buildList {
        add(parse(if (self) messages.balance.selfHeader else messages.balance.otherHeader, "target" to target))
        val values = config.currencies.all.associateWith { type ->
            formatAmount(messages.currencyAmountFormat, type, account.balances.getValue(type.id).amount, sender)
        }
        val tags = values.map { (type, amount) -> type.id to amount }.toTypedArray()
        val used = mutableSetOf<String>()
        for (line in messages.balance.footer) {
            val ids = Regex("<([a-z0-9_-]+)>").findAll(line).map { it.groupValues[1] }.toList()
            if (ids.any { config.currencies[it] == null && it in setOf("coin","token","charge","stock","snowflake") }) continue
            used.addAll(ids)
            add(parse(line, *tags))
        }
        values.forEach { (type, amount) ->
            if (type.id !in used) add(parse("<#FFFFE6><currencyName>: <#FFFF00><currencyAmount>",
                "currencyname" to type.name, "currencyamount" to amount))
        }
    }

    fun single(type: CurrencyType, target: String, balance: Long) =
        parse(messages.balance.other, "currencyname" to type.name, "target" to target,
            "currencyamount" to formatAmount(messages.currencyAmountFormat, type, balance, sender), "currencysuffix" to type.suffix)

    fun history(history: History, type: CurrencyType, target: String, command: String): List<Component> = buildList {
        val page = history.page
        var header = parse(messages.history.header, "currencyname" to type.historyName.lowercase(), "target" to target,
            "page" to page, "maxpage" to history.pages)
        fun button(key: String, destination: Int): Component {
            val action = net.kyori.adventure.text.event.ClickEvent.runCommand("/$command $destination")
            return parse(messages.history.page.getValue(key)).clickEvent(action)
        }
        if (page > 1) header = header.appendSpace().append(button("previous", page - 1))
        if (page < history.pages) header = header.appendSpace().append(button("next", page + 1))
        add(header)
        if (history.rows.isEmpty()) add(parse(messages.history.empty))
        for (row in history.rows) {
            val expires = row.parts.map { it.expiresAt }.distinct().singleOrNull()
            val format = when {
                row.status == TransactionStatus.CONSUMED -> "consumed"
                row.delta > 0 && expires != null && expires > System.currentTimeMillis() -> "expires"
                else -> "default"
            }
            val note = row.comment.ifBlank {
                when (row.type) {
                    TransactionType.ADD -> "Начисление"
                    TransactionType.TAKE -> "Списание"
                    TransactionType.TRANSFER -> "Перевод"
                    TransactionType.SET -> "Изменение баланса"
                    TransactionType.EXPIRE -> "Срок действия средств истёк"
                }
            }
            add(parse(messages.history.format.getValue(format), "date" to date.format(Instant.ofEpochMilli(row.createdAt)),
                "operation" to parse(messages.operations.getValue(if (row.delta < 0) "minus" else "plus")),
                "amount" to formatAmount(messages.currencyAmountFormat, type, kotlin.math.abs(row.delta), sender), "comment" to note,
                "expiredate" to (expires?.let { date.format(Instant.ofEpochMilli(it)) } ?: "")))
        }
    }
}
