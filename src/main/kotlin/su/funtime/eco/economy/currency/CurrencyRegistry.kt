package su.funtime.eco.economy.currency

class CurrencyRegistry(types: Collection<CurrencyType>) {
    private val currencies = java.util.Map.copyOf(types.associateBy { it.id })
    val all = java.util.List.copyOf(types)
    operator fun get(id: String) = currencies[id.lowercase()]
}
