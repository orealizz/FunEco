package su.funtime.eco.economy.currency

data class CurrencyType(
    val id: String,
    val name: String,
    val historyName: String,
    val suffix: String,
    val maximum: Long,
    val lifetimeMillis: Long?
)
