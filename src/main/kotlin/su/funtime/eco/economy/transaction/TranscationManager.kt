package su.funtime.eco.economy.transaction

import java.sql.Connection
import java.sql.ResultSet
import java.util.UUID
import su.funtime.eco.account.*
import su.funtime.eco.economy.*
import su.funtime.eco.economy.transaction.*
import su.funtime.eco.storage.*

internal fun Connection.update(sql: String, vararg args: Any?): Int =
    prepareStatement(sql).use { stmt ->
        args.forEachIndexed { index, value -> stmt.setObject(index + 1, value) }
        stmt.executeUpdate()
    }

internal fun <T> Connection.rows(sql: String, vararg args: Any?, map: (ResultSet) -> T): List<T> =
    prepareStatement(sql).use { stmt ->
        args.forEachIndexed { index, value -> stmt.setObject(index + 1, value) }
        stmt.executeQuery().use { rs -> buildList { while (rs.next()) add(map(rs)) } }
    }

internal fun ResultSet.optionalLong(field: String) = getLong(field).takeUnless { wasNull() }

internal class TranscationManager(private val db: Connection) {
    fun record(id: UUID, owner: UUID, currency: String, type: TransactionType, delta: Long,
               now: Long, actor: String, comment: String, peer: UUID?, parts: List<Allocation>) {
        db.update("INSERT INTO fe_history VALUES (?,?,?,?,?,?,?,?,?)",
            id.toString(), owner.toString(), currency, type.name, delta, now, actor, comment, peer?.toString())
        parts.forEach {
            db.update("INSERT INTO fe_parts VALUES (?,?,?,?)", id.toString(), owner.toString(), it.entry.toString(), it.amount)
        }
    }

    fun history(owner: UUID, currency: String, requested: Int): History {
        val count = db.rows("SELECT COUNT(*) FROM fe_history WHERE owner=? AND currency=?", owner.toString(), currency) { it.getLong(1) }.single()
        val pages = ((count + 9) / 10).coerceIn(1, Int.MAX_VALUE.toLong()).toInt()
        val page = requested.coerceIn(1, pages)
        val rows = db.rows("""SELECT * FROM fe_history WHERE owner=? AND currency=?
            ORDER BY created DESC, op DESC LIMIT 10 OFFSET ?""", owner.toString(), currency, (page - 1L) * 10) { row ->
            val op = row.getString("op")
            val delta = row.getLong("delta")
            var spent = delta > 0
            var expired = false
            val parts = db.rows("""SELECT p.entry_id,p.amount,e.source,e.expires,e.left_amount,e.burned
                FROM fe_parts p JOIN fe_entries e ON e.id=p.entry_id WHERE p.op=? AND p.owner=?""", op, owner.toString()) {
                if (it.getLong("left_amount") > 0) spent = false
                if (it.getBoolean("burned")) expired = true
                Allocation(UUID.fromString(it.getString(1)), it.getLong(2),
                    EconomySource.valueOf(it.getString(3)), it.optionalLong("expires"))
            }
            val status = when {
                spent && expired -> TransactionStatus.EXPIRED
                spent -> TransactionStatus.CONSUMED
                else -> TransactionStatus.COMMITTED
            }
            EconomyTransaction(UUID.fromString(op), owner, currency, TransactionType.valueOf(row.getString("kind")),
                delta, row.getLong("created"), row.getString("actor"), row.getString("note"),
                row.getString("peer")?.let(UUID::fromString), status, java.util.List.copyOf(parts))
        }
        return History(java.util.List.copyOf(rows), page, pages)
    }
}
