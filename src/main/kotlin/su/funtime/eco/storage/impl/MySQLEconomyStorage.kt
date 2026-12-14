package su.funtime.eco.storage.impl

import su.funtime.eco.configuration.DatabaseSettings
import su.funtime.eco.storage.EconomyStorage
import su.funtime.library.database.provider.impl.MySQLDatabaseProvider

class MySQLEconomyStorage(settings: DatabaseSettings) : EconomyStorage(
    MySQLDatabaseProvider("jdbc:mysql://${settings.host}:${settings.port}/${settings.name}", settings.username, settings.password)
)
