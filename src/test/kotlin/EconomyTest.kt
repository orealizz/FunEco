import java.nio.file.Files
import java.sql.DriverManager
import java.time.Duration
import java.util.UUID
import java.util.concurrent.*
import su.funtime.eco.api.FunEcoAPI
import su.funtime.eco.storage.impl.SQLiteEconomyStorage
import su.funtime.eco.economy.*
import su.funtime.eco.economy.currency.*
import su.funtime.eco.economy.expiration.ExpirationPolicy
import su.funtime.eco.economy.transaction.TransactionType

private fun <T> CompletableFuture<EconomyResult<T>>.value() = (get(10, TimeUnit.SECONDS) as EconomyResult.Success).value

class EconomyTest {
    @org.junit.jupiter.api.Test fun operations() {
        val path = Files.createTempFile("funeco", ".db")
        val url = "jdbc:sqlite:$path"
        val storage = SQLiteEconomyStorage(path)
        try {
            storage.initialize()
            val registry = CurrencyRegistry(listOf("charge", "coin").map { CurrencyType(it, it, it, "", 200, null) })
            val manager = EconomyManager(storage, { registry }, { _, _ -> }, {})
            val api = FunEcoAPI(manager)
            val a = UUID.randomUUID()
            val b = UUID.randomUUID()
            val c = "charge"
            val donate = EconomySource.DONATE
            val cashback = EconomySource.CASHBACK
            api.deposit(a, c, 50, donate, key = "a").value()
            check(api.deposit(a, c, 50, donate, key = "a").value().replay)
            check(api.deposit(a, c, 51, donate, key = "a").get() == EconomyResult.Failure(Reason.CONFLICT))
            check(api.balance(a, "coin").value() == 0L)
            api.deposit(a, c, 100, cashback, expiration = ExpirationPolicy.After(Duration.ofSeconds(2))).value()
            api.withdraw(a, c, 60).value()
            val first = api.entries(a, c).value().first()
            check(first.remaining == 40L && first.source == cashback)
            api.transfer(a, b, c, 10, key = "transfer").value()
            check(api.transfer(a, b, c, 10, key = "transfer").value().replay)
            val part = api.entries(b, c).value().single()
            check(part.source == cashback && part.expiresAt == first.expiresAt && part.parent == first.id)
            Thread.sleep((first.expiresAt!! - System.currentTimeMillis() + 50).coerceAtLeast(0))
            check(api.balance(a, c).value() == 50L)
            listOf(manager.expire(), manager.expire(), api.withdraw(a, c, 51)).forEach { it.get() }
            check(api.history(a, c).value().rows.single { it.type == TransactionType.EXPIRE }.delta == -30L)
            check(api.balance(b, c).value() == 0L)
            check(List(10) { api.withdraw(a, c, 10) }.count { it.get() is EconomyResult.Success } == 5)
            check(List(12) { api.deposit(a, c, 25, donate) }.count { it.get() is EconomyResult.Success } == 8)
            check(api.balance(a, c).value() == 200L)
            val history = api.history(a, c).value()
            check(history.pages == 2)
            val reopened = SQLiteEconomyStorage(path)
            reopened.initialize()
            check(reopened.history(a, c, 1) == history)
            check(reopened.account(a, listOf(c)).balances.getValue(c).amount == 200L)
            reopened.close()
            DriverManager.getConnection(url).use { db ->
                db.createStatement().use { it.execute("CREATE TRIGGER reject_history BEFORE INSERT ON fe_history WHEN NEW.delta>0 BEGIN SELECT RAISE(ABORT,'test'); END") }
            }
            check(api.transfer(a, b, c, 10).get() == EconomyResult.Failure(Reason.STORAGE))
            check(api.balance(a, c).value() == 200L && api.balance(b, c).value() == 0L)
            check(api.history(a, c).value() == history)
            manager.stop()
            check(api.balance(a, c).get() == EconomyResult.Failure(Reason.STOPPED))
            println("Проверки SQLite пройдены")
        } finally {
            storage.close()
            Files.deleteIfExists(path)
        }
    }
}
