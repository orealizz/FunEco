package su.funtime.eco.account

data class AccountBalance(val currency: String, val amount: Long, val nextExpiration: Long?)
