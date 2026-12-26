package su.funtime.eco.storage.impl

import java.nio.file.Path
import su.funtime.eco.storage.EconomyStorage
import su.funtime.library.database.provider.impl.SQLiteDatabaseProvider

class SQLiteEconomyStorage(file: Path) : EconomyStorage(SQLiteDatabaseProvider(file))
