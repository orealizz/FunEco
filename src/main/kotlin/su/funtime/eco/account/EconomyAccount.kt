package su.funtime.eco.account

import java.util.UUID

data class EconomyAccount(val owner: UUID, val balances: Map<String, AccountBalance>)
