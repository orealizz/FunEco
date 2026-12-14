package su.funtime.eco

import su.funtime.library.configuration.ConfigurationManager
import su.funtime.library.scheduler.AsyncScheduler
import su.funtime.library.scheduler.ScheduleManager
import su.funtime.library.text.placeholder.PlaceholderRegistry
import su.funtime.library.utility.LoggerUtility
import org.bukkit.plugin.ServicePriority
import org.bukkit.plugin.java.JavaPlugin
import su.funtime.eco.account.AccountManager
import su.funtime.eco.api.FunEcoAPI
import su.funtime.eco.api.event.*
import su.funtime.eco.command.*
import su.funtime.eco.configuration.Settings
import su.funtime.eco.economy.*
import su.funtime.eco.economy.expiration.ExpirationManager
import su.funtime.eco.economy.transaction.TransactionType
import su.funtime.eco.listener.PlayerListener
import su.funtime.eco.storage.EconomyStorage
import su.funtime.eco.storage.impl.*
import su.funtime.library.command.CommandManager
import java.util.concurrent.*
import java.util.concurrent.atomic.AtomicBoolean

class FunEco : JavaPlugin() {
    @Volatile lateinit var settings: Settings
        private set
    lateinit var api: FunEcoAPI
        private set
    private var manager: EconomyManager? = null
    private var commands: CommandManager? = null
    private var unregister: (() -> Unit)? = null
    private lateinit var accounts: AccountManager
    private lateinit var configs: ConfigurationManager
    private val log by lazy { LoggerUtility(slF4JLogger) }
    private lateinit var schedule: ScheduleManager
    @Volatile private var stopping = false
    @Volatile private var storage: EconomyStorage? = null
    private val reloading = AtomicBoolean()
    private val workers = AsyncScheduler(4, 512)
    private val initialized = CompletableFuture<Unit>()

    override fun onEnable() {
        configs = ConfigurationManager(this)
        schedule = ScheduleManager(this, workers)
        saveDefaultConfig()
        if (!dataFolder.resolve("messages.yml").exists()) saveResource("messages.yml", false)
        val folder = dataFolder
        workers.execute {
            try {
                val config = Settings.load(configs)
                val db = config.database
                val connection = if (db.type == "sqlite") SQLiteEconomyStorage(folder.resolve(db.name + ".db").toPath())
                    else MySQLEconomyStorage(db)
                storage = connection
                connection.initialize()
                sync {
                    try {
                        start(config, connection)
                    } catch (e: Throwable) {
                        fail(e)
                    }
                }
            } catch (e: Throwable) {
                sync { fail(e) }
            } finally {
                initialized.complete(Unit)
            }
        }
    }

    private fun fail(error: Throwable) {
        log.error("Не удалось запустить экономику: " + diagnostic(error))
        server.pluginManager.disablePlugin(this)
    }

    private fun diagnostic(error: Throwable): String = when (error) {
        is su.funtime.library.configuration.exception.ConfigurationException -> {
            val reason = generateSequence(error.cause) { it.cause }.lastOrNull()
            val detail = if (reason is IllegalArgumentException || reason is IllegalStateException) reason.message else "Проверьте структуру YAML и типы значений"
            "Ошибка в файле " + error.path.fileName + ". " + detail
        }
        is IllegalArgumentException, is IllegalStateException -> error.message ?: "Ошибка настроек"
        else -> error.javaClass.simpleName
    }

    private fun start(config: Settings, connection: EconomyStorage) {
        settings = config
        val economy = EconomyManager(connection, { settings.currencies },
            ::publish, { log.error("Ошибка операции экономики: " + it.javaClass.simpleName) })
        manager = economy
        api = FunEcoAPI(economy)
        accounts = AccountManager(economy)
        registerBalances()
        commands = CommandManager(this)
        commands!!.register(BalanceCommand(this), ChargesCommand(this), EcoCommand(this))
        server.pluginManager.registerEvents(PlayerListener(accounts), this)
        server.onlinePlayers.forEach { accounts.load(it.uniqueId) }
        if (server.pluginManager.isPluginEnabled("PlaceholderAPI")) {
            val expansion = FunEcoExpansion(this, accounts)
            if (expansion.register()) {
                unregister = { expansion.unregister() }
            } else log.warning("Не удалось зарегистрировать плейсхолдеры FunEco")
        }
        schedule.timer(1L, 20L, ExpirationManager(economy)::run)
        server.servicesManager.register(FunEcoAPI::class.java, api, this, ServicePriority.Normal)
    }

    internal fun sync(action: () -> Unit) {
        if (!stopping) schedule.sync { if (!stopping) action() }
    }

    internal fun reload(done: (String?) -> Unit) {
        if (!reloading.compareAndSet(false, true)) return done("Перезагрузка уже выполняется.")
        try {
            workers.execute {
                val loaded = runCatching {
                    val updated = Settings.load(configs, true)
                    require(updated.database == settings.database) { "Для смены базы данных перезапустите сервер." }
                    updated
                }
                sync {
                    reloading.set(false)
                    loaded.onSuccess {
                        settings = it
                        manager?.cache?.clear()
                        registerBalances()
                        done(null)
                    }.onFailure { done("Не удалось загрузить настройки. " + diagnostic(it)) }
                }
            }
        } catch (_: RejectedExecutionException) {
            reloading.set(false)
            done("Очередь операций заполнена.")
        }
    }

    private fun publish(request: EconomyOperation, receipt: Receipt) = sync {
        val id = requireNotNull(receipt.id)
        val owner = request.owner
        val currency = request.currency
        val amount = kotlin.math.abs(receipt.delta)
        val balance = receipt.balance
        val event = when {
            request.type == TransactionType.EXPIRE -> EconomyExpireEvent(owner, currency, amount, id, balance)
            request.recipient != null -> EconomyTransferEvent(owner, currency, amount, id, balance,
                request.recipient, requireNotNull(receipt.recipientBalance))
            receipt.delta > 0 -> EconomyDepositEvent(owner, currency, amount, id, balance)
            else -> EconomyWithdrawEvent(owner, currency, amount, id, balance)
        }
        server.pluginManager.callEvent(event)
    }

    private fun registerBalances() {
        PlaceholderRegistry.clear(this)
        for (type in settings.currencies.all) {
            PlaceholderRegistry.registerPlayer("funeco_balance_" + type.id, this) {
                accounts.snapshot(it.uniqueId)?.balances?.get(type.id)?.amount?.toString()
            }
        }
    }

    override fun onDisable() {
        stopping = true
        manager?.stop()
        workers.close()
        initialized.thenRunAsync { storage?.close() }
        PlaceholderRegistry.clear(this)
        server.scheduler.cancelTasks(this)
        server.servicesManager.unregisterAll(this)
        unregister?.invoke()
        commands?.close()
    }
}
