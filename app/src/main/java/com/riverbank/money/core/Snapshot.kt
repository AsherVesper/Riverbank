package com.riverbank.money.core

import java.time.LocalDate

data class PoolRow(val id: Long, val name: String, val kind: PoolKind, val sort: Int, val archived: Boolean)

data class LineRow(val entryId: Long, val poolId: Long, val delta: Long)

data class EntryRecord(
    val id: Long,
    val day: Long,
    val createdAt: Long,
    val kind: EntryKind,
    val note: String,
    val amount: Long,
)

data class DebtRecord(
    val id: Long,
    val name: String,
    val received: Long,
    val totalDue: Long,
    val nextDueDay: Long?,
    val note: String,
    val createdAt: Long,
)

data class AllocationRow(val debtId: Long, val cents: Long, val day: Long, val entryId: Long = 0L)

data class PendingRecord(val id: Long, val amount: Long, val expectedDay: Long, val note: String, val done: Boolean)

/** One ledger line joined to its entry, used by the pool detail view. */
data class PoolLineView(val entryId: Long, val day: Long, val kind: EntryKind, val note: String, val delta: Long)

data class PoolView(
    val id: Long,
    val name: String,
    val kind: PoolKind,
    val balance: Long,
    val archived: Boolean,
)

data class DebtView(
    val id: Long,
    val name: String,
    val received: Long,
    val totalDue: Long,
    val repaid: Long,
    val nextDueDay: Long?,
    val note: String,
) {
    val remaining: Long get() = (totalDue - repaid).coerceAtLeast(0L)
    val cost: Long get() = (totalDue - received).coerceAtLeast(0L)
    val settled: Boolean get() = totalDue > 0 && repaid >= totalDue
    val progress: Float
        get() = if (totalDue <= 0L) 0f else (repaid.toFloat() / totalDue.toFloat()).coerceIn(0f, 1f)
}

data class Snapshot(
    val pools: List<PoolView>,
    val cash: Long,
    val pendingReconcile: Long,
    val free: Long,
    val totalDebt: Long,
    val netWorth: Long,
    val windowDays: Int,
    val upcoming: List<PendingRecord>,
    val pendingAll: List<PendingRecord>,
    val upcomingTotal: Long,
    val dueDebts: List<DebtView>,
    val debts: List<DebtView>,
    val entries: List<EntryRecord>,
    val debtSeries: List<Long>,
) {
    val prealloc: PoolView? get() = pools.firstOrNull { it.kind == PoolKind.PREALLOC }
    val suspense: PoolView? get() = pools.firstOrNull { it.kind == PoolKind.SUSPENSE }
    val purposes: List<PoolView> get() = pools.filter { it.kind == PoolKind.PURPOSE && !it.archived }
}

/**
 * Single source of truth for the four headline numbers. Pure function over ledger rows so the
 * arithmetic can be tested without Android.
 */
fun deriveSnapshot(
    pools: List<PoolRow>,
    lines: List<LineRow>,
    entries: List<EntryRecord>,
    debts: List<DebtRecord>,
    allocations: List<AllocationRow>,
    pending: List<PendingRecord>,
    today: LocalDate,
    windowDays: Int,
): Snapshot {
    val ordered = pools.sortedWith(compareBy({ it.kind == PoolKind.SUSPENSE }, { it.kind == PoolKind.PURPOSE }, { it.sort }, { it.id }))
    val active = ordered.filter { !it.archived || it.kind != PoolKind.PURPOSE }
    val balances = Ledger.balances(active.map { it.id }, lines.map { LedgerLine(it.poolId, it.delta) })

    val cash = balances.values.sum()
    val preallocBalance = active.firstOrNull { it.kind == PoolKind.PREALLOC }?.let { balances[it.id] ?: 0L } ?: 0L
    val suspenseBalance = active.firstOrNull { it.kind == PoolKind.SUSPENSE }?.let { balances[it.id] ?: 0L } ?: 0L
    val pendingReconcile = -suspenseBalance

    val repaidByDebt = allocations.groupBy { it.debtId }.mapValues { it.value.sumOf { a -> a.cents } }
    val debtViews = debts.map { DebtView(it.id, it.name, it.received, it.totalDue, repaidByDebt[it.id] ?: 0L, it.nextDueDay, it.note) }
    val totalDebt = debtViews.sumOf { it.remaining }

    val windowEnd = today.plusDays(windowDays.toLong())
    val upcoming = pending.filter { !it.done && it.expectedDay <= windowEnd.toEpochDay() && it.expectedDay >= today.toEpochDay() }
        .sortedBy { it.expectedDay }
    val dueDebts = debtViews.filter {
        !it.settled && it.nextDueDay != null && it.nextDueDay <= windowEnd.toEpochDay() && it.nextDueDay >= today.toEpochDay()
    }.sortedBy { it.nextDueDay }

    return Snapshot(
        pools = active.map { PoolView(it.id, it.name, it.kind, balances[it.id] ?: 0L, it.archived) },
        cash = cash,
        pendingReconcile = pendingReconcile,
        // Negative purpose pools are money already promised elsewhere, so they reduce what is free.
        free = preallocBalance + suspenseBalance + active
            .filter { it.kind == PoolKind.PURPOSE }
            .sumOf { (balances[it.id] ?: 0L).coerceAtMost(0L) },
        totalDebt = totalDebt,
        netWorth = cash - totalDebt,
        windowDays = windowDays,
        upcoming = upcoming,
        pendingAll = pending.sortedWith(compareBy({ it.done }, { it.expectedDay })),
        upcomingTotal = upcoming.sumOf { it.amount },
        dueDebts = dueDebts,
        debts = debtViews.sortedWith(compareBy({ it.settled }, { it.nextDueDay ?: Long.MAX_VALUE })),
        entries = entries.sortedWith(compareByDescending<EntryRecord> { it.day }.thenByDescending { it.createdAt }),
        debtSeries = debtSeries(debts, allocations, today),
    )
}

/** Outstanding debt sampled at every event day, oldest first, ending at today. */
private fun debtSeries(debts: List<DebtRecord>, allocations: List<AllocationRow>, today: LocalDate): List<Long> {
    if (debts.isEmpty()) return emptyList()
    val todayEpoch = today.toEpochDay() * 86_400_000L
    val days = (debts.map { it.createdAt } + allocations.map { it.day * 86_400_000L } + todayEpoch)
        .distinct().sorted()
    return days.map { moment ->
        val due = debts.filter { it.createdAt <= moment }.sumOf { it.totalDue }
        val paid = allocations.filter { it.day * 86_400_000L <= moment }.sumOf { it.cents }
        (due - paid).coerceAtLeast(0L)
    }
}
