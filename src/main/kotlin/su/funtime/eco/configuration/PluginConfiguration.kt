package su.funtime.eco.configuration

import org.spongepowered.configurate.ConfigurationNode
import su.funtime.eco.economy.currency.CurrencyRegistry
import su.funtime.eco.economy.currency.CurrencyType
import su.funtime.library.configuration.Configuration
import su.funtime.library.configuration.ConfigurationManager
import su.funtime.library.configuration.annotation.ConfigFile
import su.funtime.library.configuration.serializer.ConfigurationSerializer
import java.time.Duration

data class DatabaseSettings(val type: String, val host: String, val port: Int, val name: String,
                            val username: String, val password: String) {
    override fun toString() = "$type/$name"
}

@ConfigFile("config.yml")
class PluginConfiguration : Configuration() {
    var database = Database()
    var currencies = mapOf<String, CurrencyType>()

    class Database {
        var type = ""
        var host = ""
        var name = ""
        var username = ""
        var password = ""

        fun settings(): DatabaseSettings {
            val address = host.split(':')
            require(type.lowercase() in setOf("mysql", "sqlite")) { "Неизвестный тип базы данных" }
            require(address.size == 2 && address.first().matches(Regex("[a-zA-Z0-9._-]+"))) { "Укажите адрес и порт базы данных" }
            val port = address.last().toIntOrNull()?.takeIf { it in 1..65535 } ?: error("Некорректный порт базы данных")
            require(name.matches(Regex("[a-zA-Z0-9_-]+"))) { "Некорректное имя базы данных" }
            return DatabaseSettings(type.lowercase(), address.first(), port, name, username, password)
        }
    }

    override fun validate() {
        database.settings()
        require(currencies.isNotEmpty()) { "Не задано ни одной валюты" }
    }
}

internal object CurrencySerializer : ConfigurationSerializer<CurrencyType>() {
    override fun read(node: ConfigurationNode): CurrencyType {
        val id = node.key().toString()
        require(id.matches(Regex("[a-z][a-z0-9_-]{0,63}"))) { "Недопустимый идентификатор валюты: $id" }
        fun string(key: String) = node.node(key).raw() as? String ?: error("Ожидалась строка currencies.$id.$key")
        val forms = string("name").split('|').map(String::trim)
        require(forms.size == 2 && forms.none { it.isBlank() }) { "Укажите два названия валюты $id через |" }
        val limit = node.node("maximum").raw()
        require(limit is Int || limit is Long) { "Лимит $id должен быть целым числом" }
        val maximum = (limit as Number).toLong()
        require(maximum > 0) { "Лимит $id должен быть положительным" }
        val lifetime = node.node("expiration").get(Duration::class.java)?.toMillis()
        if (lifetime != null) require(lifetime in 1..(Long.MAX_VALUE - System.currentTimeMillis())) { "Неверный срок валюты $id" }
        return CurrencyType(id, forms.first(), forms.last(), string("suffix"), maximum, lifetime)
    }

    override fun write(node: ConfigurationNode, value: CurrencyType) {
        node.node("name").raw(value.name + "|" + value.historyName)
        node.node("suffix").raw(value.suffix)
        node.node("maximum").raw(value.maximum)
        value.lifetimeMillis?.let { node.node("expiration").set(Duration::class.java, Duration.ofMillis(it)) }
    }
}

class Settings(val database: DatabaseSettings, val currencies: CurrencyRegistry, val messages: MessagesConfiguration) {
    companion object {
        fun load(manager: ConfigurationManager, reload: Boolean = false): Settings {
            manager.serializers.register(CurrencyType::class.java, CurrencySerializer)
            val config = manager.load<PluginConfiguration>()
            val messages = manager.load<MessagesConfiguration>()
            val main = if (reload) config.reload().getOrThrow() else config.value
            val templates = if (reload) messages.reload().getOrThrow() else messages.value
            return Settings(main.database.settings(), CurrencyRegistry(main.currencies.values), templates)
        }
    }
}
