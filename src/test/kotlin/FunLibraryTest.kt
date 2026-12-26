import java.nio.file.Path
import java.util.UUID
import kotlin.io.path.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import su.funtime.eco.api.FunEcoAPI
import su.funtime.eco.command.EconomyView
import su.funtime.eco.configuration.Settings
import su.funtime.eco.configuration.formatAmount
import su.funtime.eco.economy.*
import su.funtime.eco.economy.expiration.ExpirationPolicy
import su.funtime.eco.economy.transaction.History
import su.funtime.eco.storage.impl.SQLiteEconomyStorage
import su.funtime.library.configuration.ConfigurationManager
import su.funtime.library.text.TextFormatter
import su.funtime.library.text.TextFormat
import su.funtime.library.text.placeholder.PlaceholderRegistry

class FunLibraryTest {
    @TempDir lateinit var folder: Path

    private fun configs(): ConfigurationManager {
        for (file in listOf("config.yml", "messages.yml")) {
            Path("src/main/resources", file).copyTo(folder.resolve(file))
        }
        return ConfigurationManager(folder)
    }

    @Test fun configurationAndMessages() {
        val manager = configs()
        val settings = Settings.load(manager)
        check(settings.currencies.all.map { it.id } == listOf("coin", "token", "charge", "stock", "snowflake"))
        val charge = settings.currencies["charge"]!!
        check(charge.lifetimeMillis == 7776000000L)
        val template = settings.messages.messages.currencyAmountFormat
        val rendered = formatAmount(template, charge, 3456, null)
        check(TextFormatter.serialize(rendered, TextFormat.PLAIN) == "3456 ✦")
        val header = EconomyView(settings, null).history(History(emptyList(), 2, 3), charge, "Alex", "charges").first()
        check(header.toString().contains("/charges 1") && header.toString().contains("/charges 3"))
        check(TextFormatter.serialize(header, TextFormat.PLAIN).contains("чарджей"))
        val file = folder.resolve("config.yml")
        check(folder.resolve("messages.yml").readText().contains("currency-amount-format:"))
        val original = file.readText()
        file.writeText(original.replace("90d", "7d") + "\n  gem:\n    name: 'Камни|Камней'\n    suffix: 'G'\n    maximum: 100\n")
        val changed = Settings.load(manager, true)
        check(changed.currencies["gem"]!!.maximum == 100L)
        check(changed.currencies["charge"]!!.lifetimeMillis == 604800000L)
        file.writeText(original.replace("90d", "0s"))
        check(runCatching { Settings.load(manager, true) }.isFailure)
        check(charge.lifetimeMillis == 7776000000L)
    }

    @Test fun sourcesAndPlaceholders() {
        val settings = Settings.load(configs())
        SQLiteEconomyStorage(folder.resolve("test.db")).use { storage ->
            storage.initialize()
            val manager = EconomyManager(storage, { settings.currencies }, { _, _ -> }, { throw it })
            val api = FunEcoAPI(manager)
            val player = UUID.randomUUID()
            for (source in EconomySource.entries) {
                check(api.deposit(player, "charge", 100, source).get() is EconomyResult.Success)
            }
            check(api.deposit(player, "charge", 1, EconomySource.ADMIN, expiration = ExpirationPolicy.Never).get() is EconomyResult.Success)
            val entries = storage.entries(player, "charge", 1)
            check(entries.size == 4 && entries.last().expiresAt == null)
            check(entries.take(3).all { it.expiresAt!! - it.createdAt == 7776000000L })
            val accounts = su.funtime.eco.account.AccountManager(manager)
            accounts.load(player).get()
            val key = "funeco_balance_charge"
            PlaceholderRegistry.register(key) { accounts.placeholder(player, "charge") }
            try {
                check(TextFormatter.serialize(TextFormatter.miniMessage("<funeco_balance_charge>"), TextFormat.PLAIN) == "301")
                val other = UUID.randomUUID()
                accounts.load(other).get()
                check(api.transfer(player, other, "charge", 100).get() is EconomyResult.Success)
                check(accounts.placeholder(player, "charge") == "201")
                check(accounts.placeholder(other, "charge") == "100")
                check(accounts.placeholder(player, "coin") == "0")
                check(api.deposit(player, "charge", 10, EconomySource.ADMIN).get() is EconomyResult.Success)
                check(TextFormatter.serialize(TextFormatter.miniMessage("<funeco_balance_charge>"), TextFormat.PLAIN) == "211")
                check(api.withdraw(player, "charge", 1).get() is EconomyResult.Success)
                check(accounts.placeholder(player, "charge") == "210")
                check(api.set(player, "charge", 0, EconomySource.ADMIN).get() is EconomyResult.Success)
                check(accounts.placeholder(player, "charge") == "0")
            } finally {
                PlaceholderRegistry.unregister(key)
            }
        }
    }
}
