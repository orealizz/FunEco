package su.funtime.eco.storage

import java.sql.Connection
import java.util.UUID
import su.funtime.eco.account.*
import su.funtime.eco.economy.*
import su.funtime.eco.economy.transaction.*

import java.security.MessageDigest
import java.util.HexFormat

import su.funtime.library.database.DatabaseManager
import su.funtime.library.database.DatabaseType
import su.funtime.library.database.provider.SQLDatabaseProvider

abstract class EconomyStorage(private val provider: SQLDatabaseProvider) : AutoCloseable {
    private val mysql = provider.type == DatabaseType.MYSQL
    private val database = DatabaseManager(if (mysql) 4 else 1, 512).apply { register("funeco", provider) }

    internal fun <T> submit(action: () -> T) = database.submit(provider) { action() }
    private fun <T> transaction(action: (Connection) -> T) = provider.transaction(action)
    override fun close() = database.close()

    fun initialize() = transaction { it.migrate(mysql) }

    fun account(owner: UUID, currencies: Collection<String>) = transaction { db ->
        val now = System.currentTimeMillis()
        EconomyAccount(owner, java.util.Map.copyOf(currencies.associateWith { balance(db, now, owner, it) }))
    }

    fun history(owner: UUID, currency: String, page: Int) =
        transaction { TranscationManager(it).history(owner, currency, page) }

    fun entries(owner: UUID, currency: String, page: Int) = transaction {
        java.util.List.copyOf(entries(it, System.currentTimeMillis(), owner, currency, false, (page - 1L) * 100))
    }

    private fun Connection.lock(owner: UUID) {
        val sql = if (mysql) "INSERT INTO fe_accounts VALUES (?) ON DUPLICATE KEY UPDATE owner=owner"
                  else "INSERT OR IGNORE INTO fe_accounts VALUES (?)"
        update(sql, owner.toString())
    }

    private fun hash(value: String) = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.toByteArray()))

    private fun Connection.claim(token: String, request: EconomyOperation): Receipt? {
        val fingerprint = hash(listOf(request.owner, request.currency, request.type, request.amount, request.source,
            request.expiration, request.recipient, request.initiator, request.comment).joinToString("") {
            val text = it.toString()
            "${text.length}:$text"
        })
        val sql = if (mysql) "INSERT INTO fe_requests(token,fingerprint) VALUES (?,?) ON DUPLICATE KEY UPDATE token=token"
                  else "INSERT OR IGNORE INTO fe_requests(token,fingerprint) VALUES (?,?)"
        update(sql, token, fingerprint)
        return rows("SELECT * FROM fe_requests WHERE token=?" + if (mysql) " FOR UPDATE" else "", token) {
            if (it.getString("fingerprint") != fingerprint) throw Refusal(Reason.CONFLICT)
            val amount = it.optionalLong("balance")
            if (amount == null) null else Receipt(it.getString("op")?.let(UUID::fromString), amount,
                it.getLong("delta"), it.optionalLong("recipient_balance"), true)
        }.single()
    }

    internal data class Change(val receipt: Receipt, val version: Long, val balances: Map<UUID, AccountBalance>)
    private val sequence = java.util.concurrent.atomic.AtomicLong()

    internal fun execute(request: EconomyOperation, maximum: Long, resolve: (Long) -> Long?): Change = transaction { db ->
        val token = request.key?.let(::hash)
        if (token != null) db.claim(token, request)?.let { return@transaction Change(it, 0, emptyMap()) }
        listOfNotNull(request.owner, request.recipient).sorted().forEach { db.lock(it) }
        val now = System.currentTimeMillis()
        val receipt = applyOperation(db, now, request, maximum) { resolve(now) }
        if (token != null) check(db.update("""UPDATE fe_requests SET op=?,balance=?,delta=?,recipient_balance=?
            WHERE token=?""", receipt.id?.toString(), receipt.balance, receipt.delta, receipt.recipientBalance, token) == 1) {
            "Не удалось записать результат операции"
        }
        val balances = listOfNotNull(request.owner, request.recipient).associateWith {
            balance(db, now, it, request.currency)
        }
        Change(receipt, sequence.incrementAndGet(), balances)
    }

    internal fun expire(onCommit: (UUID, String, Change) -> Unit) {
        val due = transaction { db ->
            db.rows("""SELECT owner,currency,id FROM fe_entries WHERE expires<=? AND left_amount>0
                ORDER BY expires LIMIT 64""", System.currentTimeMillis()) {
                Triple(UUID.fromString(it.getString(1)), it.getString(2), UUID.fromString(it.getString(3)))
            }
        }
        for ((owner, currency, entry) in due) {
            val result = transaction { db ->
                db.lock(owner)
                expire(db, System.currentTimeMillis(), owner, currency, entry)
            }
            if (result != null) onCommit(owner, currency, result)
        }
    }

    private fun balance(db: Connection, now: Long, owner: UUID, currency: String): AccountBalance =
        db.rows("""SELECT COALESCE(SUM(left_amount),0),MIN(expires) AS next_due FROM fe_entries
            WHERE owner=? AND currency=? AND left_amount>0 AND (expires IS NULL OR expires>?)""",
            owner.toString(), currency, now) { AccountBalance(currency, it.getLong(1), it.optionalLong("next_due")) }.single()

    private fun entries(db: Connection, now: Long, owner: UUID, currency: String, active: Boolean, offset: Long = 0): List<BalanceEntry> {
        val filter = if (active) "AND left_amount>0 AND (expires IS NULL OR expires>?)" else ""
        val args = mutableListOf<Any>(owner.toString(), currency)
        if (active) args.add(now)
        args.add(offset)
        return db.rows("""SELECT * FROM fe_entries WHERE owner=? AND currency=? $filter
            ORDER BY CASE WHEN expires IS NULL THEN 1 ELSE 0 END, expires, created, id LIMIT 100 OFFSET ?""",
            *args.toTypedArray()) {
            BalanceEntry(UUID.fromString(it.getString("id")), owner, currency, it.getLong("original"),
                it.getLong("left_amount"), EconomySource.valueOf(it.getString("source")), it.getLong("created"),
                it.optionalLong("expires"), UUID.fromString(it.getString("op")), it.getString("parent_id")?.let(UUID::fromString))
        }
    }

    private fun credit(db: Connection, now: Long, op: UUID, owner: UUID, currency: String, amount: Long, source: EconomySource,
                       expires: Long?, parent: UUID? = null): Allocation {
        val entry = UUID.randomUUID()
        db.update("INSERT INTO fe_entries VALUES (?,?,?,?,?,?,?,?,?,?,0)", entry.toString(), owner.toString(),
            currency, amount, amount, source.name, now, expires, op.toString(), parent?.toString())
        return Allocation(entry, amount, source, expires)
    }

    private fun applyOperation(db: Connection, now: Long, request: EconomyOperation, maximum: Long, expiry: () -> Long?): Receipt {
        val owner = request.owner
        val currency = request.currency
        val peer = request.recipient
        val before = balance(db, now, owner, currency).amount
        val delta = when (request.type) {
            TransactionType.ADD -> request.amount
            TransactionType.SET -> request.amount - before
            TransactionType.TAKE, TransactionType.TRANSFER -> -request.amount
            TransactionType.EXPIRE -> throw Refusal(Reason.ARGUMENT)
        }
        if (delta == 0L) return Receipt(null, before, 0, null)
        if (delta < -before) throw Refusal(Reason.FUNDS)
        if (delta > 0 && delta > maximum - before) throw Refusal(Reason.LIMIT)
        val recipientBalance = peer?.let {
            val current = balance(db, now, it, currency).amount
            if (request.amount > maximum - current) throw Refusal(Reason.LIMIT)
            current + request.amount
        }
        val id = UUID.randomUUID()
        val outgoing = mutableListOf<Allocation>()
        val incoming = mutableListOf<Allocation>()
        if (delta > 0) {
            outgoing.add(credit(db, now, id, owner, currency, delta, request.source ?: throw Refusal(Reason.SOURCE), expiry()))
        } else {
            var needed = -delta
            while (needed > 0) {
                val batch = entries(db, now, owner, currency, true)
                check(batch.isNotEmpty()) { "Не найдены доступные поступления" }
                for (entry in batch) {
                    val amount = minOf(needed, entry.remaining)
                    check(db.update("UPDATE fe_entries SET left_amount=left_amount-? WHERE id=? AND left_amount=?",
                        amount, entry.id.toString(), entry.remaining) == 1) { "Остаток изменён" }
                    outgoing.add(Allocation(entry.id, amount, entry.source, entry.expiresAt))
                    if (peer != null) incoming.add(credit(db, now, id, peer, currency, amount, entry.source, entry.expiresAt, entry.id))
                    needed -= amount
                    if (needed == 0L) break
                }
            }
        }
        val journal = TranscationManager(db)
        journal.record(id, owner, currency, request.type, delta, now, request.initiator, request.comment, peer, outgoing)
        if (peer != null) journal.record(id, peer, currency, request.type, -delta, now, request.initiator, request.comment, owner, incoming)
        return Receipt(id, before + delta, delta, recipientBalance)
    }

    private fun expire(db: Connection, now: Long, owner: UUID, currency: String, entry: UUID): Change? {
        val part = db.rows("""SELECT left_amount,source,expires FROM fe_entries
            WHERE id=? AND owner=? AND currency=? AND left_amount>0 AND expires<=?""",
            entry.toString(), owner.toString(), currency, now) {
            Allocation(entry, it.getLong(1), EconomySource.valueOf(it.getString(2)), it.getLong(3))
        }.singleOrNull() ?: return null
        if (db.update("UPDATE fe_entries SET left_amount=0,burned=1 WHERE id=? AND left_amount=?",
                entry.toString(), part.amount) != 1) return null
        val op = UUID.randomUUID()
        TranscationManager(db).record(op, owner, currency, TransactionType.EXPIRE, -part.amount, now,
            "FunEco", "Срок действия средств истёк", null, listOf(part))
        val current = balance(db, now, owner, currency)
        return Change(Receipt(op, current.amount, -part.amount, null), sequence.incrementAndGet(), mapOf(owner to current))
    }

    private fun Connection.migrate(mysql: Boolean) {
        val engine = if (mysql) " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_bin" else ""
        fun table(name: String, fields: String) {
            update("CREATE TABLE IF NOT EXISTS $name ($fields)$engine")
        }
        table("fe_version", "version INTEGER PRIMARY KEY")
        val version = rows("SELECT MAX(version) FROM fe_version") { it.getInt(1) }.single()
        check(version in 0..1) { "Неизвестная версия базы данных: $version" }
        if (version == 1) return
        table("fe_accounts", "owner VARCHAR(36) PRIMARY KEY")
        table("fe_requests", """token VARCHAR(64) PRIMARY KEY, fingerprint VARCHAR(64) NOT NULL,
            op VARCHAR(36), balance BIGINT, delta BIGINT, recipient_balance BIGINT""")
        table("fe_entries", """id VARCHAR(36) PRIMARY KEY, owner VARCHAR(36) NOT NULL, currency VARCHAR(64) NOT NULL,
            original BIGINT NOT NULL, left_amount BIGINT NOT NULL, source VARCHAR(64) NOT NULL,
            created BIGINT NOT NULL, expires BIGINT, op VARCHAR(36) NOT NULL, parent_id VARCHAR(36),
            burned INTEGER NOT NULL, CHECK (original > 0 AND left_amount BETWEEN 0 AND original)""")
        table("fe_history", """op VARCHAR(36) NOT NULL, owner VARCHAR(36) NOT NULL, currency VARCHAR(64) NOT NULL,
            kind VARCHAR(16) NOT NULL, delta BIGINT NOT NULL, created BIGINT NOT NULL, actor VARCHAR(128) NOT NULL,
            note VARCHAR(512) NOT NULL, peer VARCHAR(36), PRIMARY KEY(op,owner)""")
        table("fe_parts", """op VARCHAR(36) NOT NULL, owner VARCHAR(36) NOT NULL, entry_id VARCHAR(36) NOT NULL,
            amount BIGINT NOT NULL CHECK(amount > 0), PRIMARY KEY(op,owner,entry_id),
            FOREIGN KEY(op,owner) REFERENCES fe_history(op,owner), FOREIGN KEY(entry_id) REFERENCES fe_entries(id)""")
        fun index(name: String, fields: String) {
            if (mysql && rows("""SELECT 1 FROM information_schema.statistics
                WHERE table_schema=DATABASE() AND table_name=? AND index_name=?""", fields.substringBefore('('), name) { true }.isNotEmpty()) return
            val guard = if (mysql) "" else "IF NOT EXISTS"
            update("CREATE INDEX $guard $name ON $fields")
        }
        index("fe_due", "fe_entries(expires,left_amount)")
        index("fe_owner", "fe_entries(owner,currency,left_amount)")
        index("fe_page", "fe_history(owner,currency,created,op)")
        update("INSERT INTO fe_version VALUES (1)")
    }
}
