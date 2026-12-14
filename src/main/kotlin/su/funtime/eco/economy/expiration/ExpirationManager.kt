package su.funtime.eco.economy.expiration

import java.util.concurrent.atomic.AtomicBoolean
import su.funtime.eco.economy.EconomyManager

class ExpirationManager(private val manager: EconomyManager) : Runnable {
    private val busy = AtomicBoolean()

    override fun run() {
        if (busy.compareAndSet(false, true)) manager.expire().whenComplete { _, _ -> busy.set(false) }
    }
}
