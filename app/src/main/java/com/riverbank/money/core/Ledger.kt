package com.riverbank.money.core

enum class PoolKind { PREALLOC, SUSPENSE, PURPOSE }

enum class EntryKind { INCOME, BORROW, EXPENSE, ALLOCATE, TRANSFER, RECONCILE }

/**
 * The whole app rests on one invariant, enforced structurally rather than by validation:
 * every pool balance is the sum of its ledger lines, cash is the sum of all balances, and
 * the movements that only shuffle money between pools (ALLOCATE, TRANSFER, RECONCILE) always
 * have lines summing to exactly zero. Therefore they cannot change cash.
 */
object Ledger {

    fun balances(poolIds: List<Long>, lines: List<LedgerLine>): Map<Long, Long> {
        val totals = poolIds.associateWith { 0L }.toMutableMap()
        for (line in lines) totals[line.poolId] = (totals[line.poolId] ?: 0L) + line.delta
        return totals
    }

    fun cash(balances: Map<Long, Long>): Long = balances.values.sum()

    /** Lines that must net to zero because they only move money inside the app. */
    fun isInternal(kind: EntryKind): Boolean =
        kind == EntryKind.ALLOCATE || kind == EntryKind.TRANSFER || kind == EntryKind.RECONCILE

    fun violations(kind: EntryKind, lines: List<LedgerLine>): String? {
        if (lines.isEmpty()) return "至少需要一条记账行"
        if (isInternal(kind) && lines.sumOf { it.delta } != 0L) {
            return "记账行没有闭合，收支两端不相等"
        }
        return null
    }
}

data class LedgerLine(val poolId: Long, val delta: Long)
