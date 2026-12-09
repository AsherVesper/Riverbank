package com.riverbank.money.data

import androidx.room.withTransaction
import com.riverbank.money.core.AllocationRow
import com.riverbank.money.core.DebtRecord
import com.riverbank.money.core.EntryKind
import com.riverbank.money.core.EntryRecord
import com.riverbank.money.core.LedgerLine
import com.riverbank.money.core.LineRow
import com.riverbank.money.core.PendingRecord
import com.riverbank.money.core.PoolKind
import com.riverbank.money.core.PoolRow
import com.riverbank.money.core.deriveSnapshot
import java.time.LocalDate

sealed interface Outcome {
    data object Saved : Outcome
    data class Rejected(val reason: String) : Outcome
}

class Repository(private val db: AppDatabase) {

    private val poolDao = db.poolDao()
    private val entryDao = db.entryDao()
    private val debtDao = db.debtDao()
    private val pendingDao = db.pendingDao()

    suspend fun ensureSeeded() {
        if (poolDao.all().isNotEmpty()) return
        poolDao.insert(PoolEntity(name = "预分配", kind = PoolKind.PREALLOC.name, sort = 0))
        poolDao.insert(PoolEntity(name = "开支池", kind = PoolKind.SUSPENSE.name, sort = 1))
        listOf("房租", "还债", "维生", "交通", "应急").forEachIndexed { index, name ->
            poolDao.insert(PoolEntity(name = name, kind = PoolKind.PURPOSE.name, sort = index + 2))
        }
    }

    suspend fun load(today: LocalDate, windowDays: Int) = deriveSnapshot(
        pools = poolDao.all().map { PoolRow(it.id, it.name, PoolKind.valueOf(it.kind), it.sort, it.archived) },
        lines = entryDao.allLines().map { LineRow(it.entryId, it.poolId, it.delta) },
        entries = entryDao.all().map { EntryRecord(it.id, it.day, it.createdAt, EntryKind.valueOf(it.kind), it.note, it.amount) },
        debts = debtDao.all().map { DebtRecord(it.id, it.name, it.received, it.totalDue, it.nextDueDay, it.note, it.createdAt) },
        allocations = debtDao.allAllocations().map { AllocationRow(it.debtId, it.cents, it.day) },
        pending = pendingDao.all().map { PendingRecord(it.id, it.amount, it.expectedDay, it.note, it.done) },
        today = today,
        windowDays = windowDays,
    )

    private suspend fun cashNow(): Long = entryDao.allLines().sumOf { it.delta }

    /** Raw primitives for a backup file. Nothing derived is written out, on purpose. */
    suspend fun dump(): com.riverbank.money.core.LedgerDump = com.riverbank.money.core.LedgerDump(
        pools = poolDao.all().map { com.riverbank.money.core.PoolRow(it.id, it.name, PoolKind.valueOf(it.kind), it.sort, it.archived) },
        entries = entryDao.all().map { EntryRecord(it.id, it.day, it.createdAt, EntryKind.valueOf(it.kind), it.note, it.amount) },
        lines = entryDao.allLines().map { com.riverbank.money.core.LineRow(it.entryId, it.poolId, it.delta) },
        debts = debtDao.all().map { com.riverbank.money.core.DebtRecord(it.id, it.name, it.received, it.totalDue, it.nextDueDay, it.note, it.createdAt) },
        allocations = debtDao.allAllocations().map { com.riverbank.money.core.AllocationRow(it.debtId, it.cents, it.day, it.entryId) },
        pendings = pendingDao.all().map { PendingRecord(it.id, it.amount, it.expectedDay, it.note, it.done) },
    )

    /**
     * Whole-library replace, inside one transaction, keeping every original id so the ledger lines
     * still point at the right entries. clearAllTables runs with foreign keys deferred, so insert
     * order is free.
     */
    suspend fun restore(dump: com.riverbank.money.core.LedgerDump): Outcome =
        db.withTransaction {
            db.clearAllTables()
            dump.pools.forEach { poolDao.insert(PoolEntity(it.id, it.name, it.kind.name, it.sort, it.archived)) }
            dump.entries.forEach { entryDao.insert(EntryEntity(it.id, it.day, it.createdAt, it.kind.name, it.note, it.amount)) }
            if (dump.lines.isNotEmpty()) {
                entryDao.insertLines(dump.lines.map { LineEntity(entryId = it.entryId, poolId = it.poolId, delta = it.delta) })
            }
            dump.debts.forEach {
                debtDao.insert(DebtEntity(it.id, it.name, it.received, it.totalDue, it.nextDueDay, it.note, it.createdAt))
            }
            if (dump.allocations.isNotEmpty()) {
                debtDao.insertAllocations(
                    dump.allocations.map { AllocationEntity(debtId = it.debtId, entryId = it.entryId, cents = it.cents, day = it.day) }
                )
            }
            dump.pendings.forEach { pendingDao.insert(PendingEntity(it.id, it.amount, it.expectedDay, it.note, it.done)) }
            // The two structural pools are assumed everywhere else, so guarantee them.
            if (poolDao.byKind(PoolKind.PREALLOC.name) == null) {
                poolDao.insert(PoolEntity(name = "预分配", kind = PoolKind.PREALLOC.name, sort = 0))
            }
            if (poolDao.byKind(PoolKind.SUSPENSE.name) == null) {
                poolDao.insert(PoolEntity(name = "开支池", kind = PoolKind.SUSPENSE.name, sort = 1))
            }
            Outcome.Saved
        }

    suspend fun poolHistory(poolId: Long): List<com.riverbank.money.core.PoolLineView> {
        val entries = entryDao.all().associateBy { it.id }
        return entryDao.allLines()
            .filter { it.poolId == poolId }
            .mapNotNull { line -> entries[line.entryId]?.let { e ->
                com.riverbank.money.core.PoolLineView(e.id, e.day, EntryKind.valueOf(e.kind), e.note, line.delta)
            } }
            .sortedWith(compareByDescending<com.riverbank.money.core.PoolLineView> { it.day }.thenByDescending { it.entryId })
    }

    private suspend fun pool(id: Long): PoolEntity? = poolDao.all().firstOrNull { it.id == id }

    private suspend fun balanceOf(id: Long): Long =
        entryDao.allLines().filter { it.poolId == id }.sumOf { it.delta }

    private fun now(): Long = System.currentTimeMillis()

    private suspend fun singleLine(kind: EntryKind, poolId: Long, delta: Long, note: String, day: Long): Outcome {
        val after = cashNow() + delta
        if (after < 0) return Outcome.Rejected("总余额不够，这样记会让现金变成负数")
        entryDao.create(
            EntryEntity(day = day, createdAt = now(), kind = kind.name, note = note.trim(), amount = kotlin.math.abs(delta)),
            listOf(LineEntity(entryId = 0, poolId = poolId, delta = delta)),
        )
        return Outcome.Saved
    }

    private suspend fun prealloc(): PoolEntity? = poolDao.byKind(PoolKind.PREALLOC.name)

    private suspend fun suspense(): PoolEntity? = poolDao.byKind(PoolKind.SUSPENSE.name)

    suspend fun recordIncome(amount: Long, note: String, day: Long): Outcome {
        val target = prealloc() ?: return Outcome.Rejected("预分配池不存在")
        return singleLine(EntryKind.INCOME, target.id, amount, note, day)
    }

    /** Borrowing is money in but never income: it lifts cash and liability together. */
    suspend fun recordBorrow(amount: Long, creditor: String, totalDue: Long, note: String, day: Long): Outcome {
        val target = prealloc() ?: return Outcome.Rejected("预分配池不存在")
        if (cashNow() + amount < 0) return Outcome.Rejected("总余额不够")
        entryDao.create(
            EntryEntity(day = day, createdAt = now(), kind = EntryKind.BORROW.name, note = note.trim(), amount = amount),
            listOf(LineEntity(entryId = 0, poolId = target.id, delta = amount)),
        )
        debtDao.insert(
            DebtEntity(
                name = creditor.ifBlank { "未命名借款" },
                received = amount,
                totalDue = if (totalDue > 0) totalDue else amount,
                nextDueDay = null,
                note = note.trim(),
                createdAt = now(),
            )
        )
        return Outcome.Saved
    }

    /** An expense lands in the suspense pool; pool attribution happens at 盘账. */
    suspend fun recordExpense(amount: Long, note: String, day: Long): Outcome {
        val target = suspense() ?: return Outcome.Rejected("开支池不存在")
        return singleLine(EntryKind.EXPENSE, target.id, -amount, note, day)
    }

    suspend fun allocate(shares: List<Pair<Long, Long>>, note: String, day: Long): Outcome {
        val source = prealloc() ?: return Outcome.Rejected("预分配池不存在")
        val cleaned = shares.filter { it.second > 0 }
        if (cleaned.isEmpty()) return Outcome.Rejected("还没有填任何分配金额")
        val total = cleaned.sumOf { it.second }
        val available = balanceOf(source.id)
        if (total > available) return Outcome.Rejected("超出预分配池 ${formatDiff(total - available)}")
        val lines = buildList {
            add(LineEntity(entryId = 0, poolId = source.id, delta = -total))
            cleaned.forEach { add(LineEntity(entryId = 0, poolId = it.first, delta = it.second)) }
        }
        entryDao.create(
            EntryEntity(day = day, createdAt = now(), kind = EntryKind.ALLOCATE.name, note = note.trim(), amount = total),
            lines,
        )
        return Outcome.Saved
    }

    suspend fun transfer(fromId: Long, toId: Long, amount: Long, note: String, day: Long): Outcome {
        if (fromId == toId) return Outcome.Rejected("来源和目标不能是同一个池")
        if (amount <= 0) return Outcome.Rejected("填一个大于零的金额")
        entryDao.create(
            EntryEntity(day = day, createdAt = now(), kind = EntryKind.TRANSFER.name, note = note.trim(), amount = amount),
            listOf(
                LineEntity(entryId = 0, poolId = fromId, delta = -amount),
                LineEntity(entryId = 0, poolId = toId, delta = amount),
            ),
        )
        return Outcome.Saved
    }

    /**
     * 盘账: distribute the suspense pool across purpose pools and, in the same act, settle debts.
     * Cash does not move — the lines close against the suspense pool exactly.
     */
    suspend fun reconcile(
        shares: List<Pair<Long, Long>>,
        debtPayments: List<Pair<Long, Long>>,
        note: String,
        day: Long,
    ): Outcome {
        val suspense = suspense() ?: return Outcome.Rejected("开支池不存在")
        val cleaned = shares.filter { it.second > 0 }
        val payments = debtPayments.filter { it.second > 0 }
        if (cleaned.isEmpty() && payments.isEmpty()) return Outcome.Rejected("先填至少一个池的金额")
        val pending = -balanceOf(suspense.id)
        val total = cleaned.sumOf { it.second }
        if (total != pending) {
            return if (total > pending) Outcome.Rejected("分配总额超出待盘账 ${formatDiff(total - pending)}")
            else Outcome.Rejected("还剩 ${formatDiff(pending - total)} 没有分配，用保底池收尾")
        }
        val entryId = entryDao.create(
            EntryEntity(day = day, createdAt = now(), kind = EntryKind.RECONCILE.name, note = note.trim(), amount = total),
            buildList {
                cleaned.forEach { add(LineEntity(entryId = 0, poolId = it.first, delta = -it.second)) }
                add(LineEntity(entryId = 0, poolId = suspense.id, delta = total))
            },
        )
        if (payments.isNotEmpty()) {
            debtDao.insertAllocations(
                payments.map { AllocationEntity(debtId = it.first, entryId = entryId, cents = it.second, day = day) }
            )
        }
        return Outcome.Saved
    }

    private fun formatDiff(cents: Long) = com.riverbank.money.core.formatMoney(cents)

    suspend fun editEntry(id: Long, amount: Long, note: String, day: Long): Outcome {
        val entry = entryDao.byId(id) ?: return Outcome.Rejected("记录不存在")
        if (LedgerKind.isMultiLine(entry.kind)) return Outcome.Rejected("这类记录不能直接改，请删除后重记")
        val lines = entryDao.linesOf(id)
        if (lines.size != 1) return Outcome.Rejected("记录结构异常，请删除后重记")
        val line = lines.first()
        val delta = if (line.delta >= 0) amount else -amount
        val after = cashNow() - line.delta + delta
        if (after < 0) return Outcome.Rejected("改完之后总余额会变成负数")
        entryDao.update(entry.copy(day = day, note = note.trim(), amount = amount))
        entryDao.deleteLinesOf(id)
        entryDao.insertLines(listOf(line.copy(id = 0, entryId = id, delta = delta)))
        return Outcome.Saved
    }

    suspend fun deleteEntry(id: Long): Outcome {
        entryDao.delete(id)
        return Outcome.Saved
    }

    suspend fun addPool(name: String) {
        if (name.isBlank()) return
        poolDao.insert(PoolEntity(name = name.trim(), kind = PoolKind.PURPOSE.name, sort = poolDao.maxSort() + 1))
    }

    suspend fun renamePool(id: Long, name: String) {
        pool(id)?.let { if (name.isNotBlank()) poolDao.update(it.copy(name = name.trim())) }
    }

    suspend fun movePool(id: Long, up: Boolean) {
        val movable = poolDao.all().filter { it.kind == PoolKind.PURPOSE.name }.sortedBy { it.sort }
        val index = movable.indexOfFirst { it.id == id }
        if (index < 0) return
        val target = if (up) index - 1 else index + 1
        if (target < 0 || target >= movable.size) return
        val a = movable[index]
        val b = movable[target]
        poolDao.update(a.copy(sort = b.sort))
        poolDao.update(b.copy(sort = a.sort))
    }

    suspend fun deletePool(id: Long): Outcome {
        val target = pool(id) ?: return Outcome.Rejected("池不存在")
        if (target.kind != PoolKind.PURPOSE.name) return Outcome.Rejected("预分配池和开支池不能删除")
        if (balanceOf(id) != 0L) return Outcome.Rejected("先把这个池的钱调拨干净再删除")
        poolDao.delete(id)
        return Outcome.Saved
    }

    suspend fun saveDebt(
        id: Long?,
        name: String,
        received: Long,
        totalDue: Long,
        nextDueDay: Long?,
        note: String,
    ): Outcome {
        if (name.isBlank()) return Outcome.Rejected("给这笔债起个名字")
        if (totalDue <= 0) return Outcome.Rejected("填一下含息的总应还")
        if (id == null) {
            debtDao.insert(
                DebtEntity(
                    name = name.trim(),
                    received = received,
                    totalDue = totalDue,
                    nextDueDay = nextDueDay,
                    note = note.trim(),
                    createdAt = now(),
                )
            )
        } else {
            val existing = debtDao.all().firstOrNull { it.id == id } ?: return Outcome.Rejected("债务不存在")
            debtDao.update(existing.copy(name = name.trim(), received = received, totalDue = totalDue, nextDueDay = nextDueDay, note = note.trim()))
        }
        return Outcome.Saved
    }

    suspend fun deleteDebt(id: Long) {
        debtDao.delete(id)
    }

    suspend fun addPending(amount: Long, expectedDay: Long, note: String): Outcome {
        if (amount <= 0) return Outcome.Rejected("填一个大于零的金额")
        pendingDao.insert(PendingEntity(amount = amount, expectedDay = expectedDay, note = note.trim()))
        return Outcome.Saved
    }

    suspend fun togglePending(id: Long, done: Boolean) {
        pendingDao.all().firstOrNull { it.id == id }?.let { pendingDao.update(it.copy(done = done)) }
    }

    suspend fun deletePending(id: Long) {
        pendingDao.delete(id)
    }

    /** 待付到期真的付了：变成一笔支出进开支池，归属仍然留给盘账。 */
    suspend fun settlePending(id: Long, day: Long): Outcome {
        val item = pendingDao.all().firstOrNull { it.id == id } ?: return Outcome.Rejected("找不到这条待付")
        val result = recordExpense(item.amount, item.note.ifBlank { "待付" }, day)
        if (result is Outcome.Saved) pendingDao.update(item.copy(done = true))
        return result
    }
}

private object LedgerKind {
    fun isMultiLine(kind: String): Boolean =
        kind == EntryKind.ALLOCATE.name || kind == EntryKind.TRANSFER.name || kind == EntryKind.RECONCILE.name
}
