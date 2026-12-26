package su.funtime.eco.api.event

import java.util.UUID
import org.bukkit.event.Event
import org.bukkit.event.HandlerList

class EconomyTransferEvent(
    val owner: UUID,
    val currency: String,
    val amount: Long,
    val operationId: UUID,
    val balance: Long,
    val recipient: UUID,
    val recipientBalance: Long
) : Event() {
    override fun getHandlers() = handlersList

    companion object {
        private val handlersList = HandlerList()
        @JvmStatic fun getHandlerList() = handlersList
    }
}
