import java.util.UUID
import java.util.concurrent.CompletableFuture
import org.junit.jupiter.api.Test
import su.funtime.eco.account.AccountBalance
import su.funtime.eco.account.EconomyAccount
import su.funtime.eco.economy.EconomyResult
import su.funtime.eco.storage.EconomyCache

class EconomyCacheTest {
    private val owner = UUID.randomUUID()
    private var now = 100L
    private val cache = EconomyCache { now }
    private val original = EconomyAccount(owner, mapOf(
        "charge" to AccountBalance("charge", 42, 20000),
        "coin" to AccountBalance("coin", 7, null)
    ))

    private fun startRefresh(): CompletableFuture<EconomyResult<EconomyAccount>> {
        cache.load(owner) { CompletableFuture.completedFuture(EconomyResult.Success(original)) }.get()
        now += 15001
        check(cache.needsRefresh(owner))
        val slow = CompletableFuture<EconomyResult<EconomyAccount>>()
        cache.load(owner) { slow }
        check(!cache.needsRefresh(owner))
        cache.load(owner) { error("Запущен дублирующий запрос") }
        check(cache.snapshot(owner) == original)
        return slow
    }

    @Test fun delayedReadCannotOverwriteCommit() {
        val slow = startRefresh()
        cache.update(owner, AccountBalance("charge", 99, null), 2)
        cache.update(owner, AccountBalance("charge", 80, null), 1)
        slow.complete(EconomyResult.Success(original))
        check(cache.snapshot(owner)!!.balances.getValue("charge").amount == 99L)
        check(cache.snapshot(owner)!!.balances.getValue("coin").amount == 7L)
    }

    @Test fun failedReadDoesNotEraseUnexpiredCurrencies() {
        val slow = startRefresh()
        slow.completeExceptionally(IllegalStateException("Нет соединения"))
        check(cache.snapshot(owner) == original)
        now = 20000
        check(cache.snapshot(owner)!!.balances.keys == setOf("coin"))
        now = 60100
        check(cache.snapshot(owner) == null)
    }

    @Test fun lateReadAfterLogoutIsIgnored() {
        val slow = startRefresh()
        cache.invalidate(owner)
        slow.complete(EconomyResult.Success(original))
        check(cache.snapshot(owner) == null)
    }
}
