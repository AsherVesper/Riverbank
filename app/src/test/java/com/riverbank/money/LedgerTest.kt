package com.riverbank.money

import com.riverbank.money.core.AllocationRow
import com.riverbank.money.core.DebtRecord
import com.riverbank.money.core.DebtView
import com.riverbank.money.core.EntryKind
import com.riverbank.money.core.EntryRecord
import com.riverbank.money.core.Ledger
import com.riverbank.money.core.LedgerLine
import com.riverbank.money.core.LineRow
import com.riverbank.money.core.PendingRecord
import com.riverbank.money.core.PoolKind
import com.riverbank.money.core.PoolRow
import com.riverbank.money.core.Snapshot
import com.riverbank.money.core.centsToInput
import com.riverbank.money.core.deriveSnapshot
import com.riverbank.money.core.formatMoney
import com.riverbank.money.core.parseMoney
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The four headline numbers are the product, so they are tested as pure arithmetic: no Android, no
 * Room, ledger lines in and a snapshot out. Money literals below are cents (100 = ¥1.00).
 */
class LedgerTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 9)
    private val prealloc = 1L
    private val suspense = 2L
    private val rent = 3L
    private val life = 4L

    private val pools = listOf(
        PoolRow(prealloc, "预分配", PoolKind.PREALLOC, 0, false),
        PoolRow(suspense, "开支池", PoolKind.SUSPENSE, 1, false),
        PoolRow(rent, "房租", PoolKind.PURPOSE, 2, false),
        PoolRow(life, "维生", PoolKind.PURPOSE, 3, false),
    )

    private fun snap(
        lines: List<LineRow>,
        entries: List<EntryRecord> = emptyList(),
        debts: List<DebtRecord> = emptyList(),
        allocations: List<AllocationRow> = emptyList(),
        pending: List<PendingRecord> = emptyList(),
        windowDays: Int = 30,
    ): Snapshot = deriveSnapshot(pools, lines, entries, debts, allocations, pending, today, windowDays)

    private fun entry(id: Long, kind: EntryKind, amount: Long) =
        EntryRecord(id, today.toEpochDay(), id, kind, "", amount)

    private fun balance(snapshot: Snapshot, poolId: Long): Long =
        snapshot.pools.first { it.id == poolId }.balance

    @Test
    fun allocationShufflesLabelsWithoutTouchingCash() {
        val snapshot = snap(
            listOf(
                LineRow(1, prealloc, 100_00),
                LineRow(2, prealloc, -70_00),
                LineRow(2, rent, 70_00),
            ),
            listOf(entry(1, EntryKind.INCOME, 100_00), entry(2, EntryKind.ALLOCATE, 70_00)),
        )
        assertEquals(100_00L, snapshot.cash)
        assertEquals(30_00L, balance(snapshot, prealloc))
        assertEquals(70_00L, balance(snapshot, rent))
        assertEquals(0L, snapshot.pendingReconcile)
    }

    @Test
    fun expenseWaitsInSuspenseUntilReconciled() {
        val snapshot = snap(
            listOf(LineRow(1, prealloc, 100_00), LineRow(2, suspense, -40_00)),
            listOf(entry(1, EntryKind.INCOME, 100_00), entry(2, EntryKind.EXPENSE, 40_00)),
        )
        assertEquals(60_00L, snapshot.cash)
        assertEquals(40_00L, snapshot.pendingReconcile)
        assertEquals(60_00L, snapshot.free)
    }

    @Test
    fun reconcileAttributesPoolsAndLeavesCashAlone() {
        val snapshot = snap(
            listOf(
                LineRow(1, prealloc, 100_00),
                LineRow(2, suspense, -40_00),
                LineRow(3, life, -40_00),
                LineRow(3, suspense, 40_00),
            ),
            listOf(
                entry(1, EntryKind.INCOME, 100_00),
                entry(2, EntryKind.EXPENSE, 40_00),
                entry(3, EntryKind.RECONCILE, 40_00),
            ),
        )
        assertEquals(60_00L, snapshot.cash)
        assertEquals(0L, snapshot.pendingReconcile)
        assertEquals(-40_00L, balance(snapshot, life))
        assertEquals(60_00L, snapshot.free)
    }

    /** The overspend signal: a negative purpose pool is visible, but it never borrows 可自由调配. */
    @Test
    fun negativePurposePoolDoesNotEatFreeMoney() {
        val snapshot = snap(
            listOf(
                LineRow(1, prealloc, 50_00),
                LineRow(2, prealloc, -30_00),
                LineRow(2, rent, 30_00),
                LineRow(3, suspense, -50_00),
                LineRow(4, rent, -50_00),
                LineRow(4, suspense, 50_00),
            ),
            listOf(
                entry(1, EntryKind.INCOME, 50_00),
                entry(2, EntryKind.ALLOCATE, 30_00),
                entry(3, EntryKind.EXPENSE, 50_00),
                entry(4, EntryKind.RECONCILE, 50_00),
            ),
        )
        assertEquals(-20_00L, balance(snapshot, rent))
        assertEquals(0L, snapshot.cash)
        assertEquals(0L, snapshot.free)
    }

    /** Borrowing is money in and liability up at once; it is not income and it is not free money. */
    @Test
    fun borrowingLiftsCashAndDebtTogether() {
        val debt = DebtRecord(9, "信用卡", received = 100_00, totalDue = 110_00, nextDueDay = null, note = "", createdAt = 0)
        val snapshot = snap(
            listOf(LineRow(1, prealloc, 100_00)),
            listOf(entry(1, EntryKind.BORROW, 100_00)),
            debts = listOf(debt),
        )
        assertEquals(100_00L, snapshot.cash)
        assertEquals(110_00L, snapshot.totalDebt)
        assertEquals(-10_00L, snapshot.netWorth)
        assertEquals(EntryKind.BORROW, snapshot.entries.first().kind)
    }

    @Test
    fun repaymentSettledAtReconcileReducesRemaining() {
        val debt = DebtRecord(9, "信用卡", received = 10_000_00, totalDue = 11_000_00, nextDueDay = null, note = "", createdAt = 0)
        val snapshot = snap(
            listOf(LineRow(1, prealloc, 50_00)),
            listOf(entry(1, EntryKind.INCOME, 50_00)),
            debts = listOf(debt),
            allocations = listOf(AllocationRow(9, 3_000_00, today.toEpochDay())),
        )
        val view = snapshot.debts.first()
        assertEquals(3_000_00L, view.repaid)
        assertEquals(8_000_00L, view.remaining)
        assertEquals(1_000_00L, view.cost)
        assertEquals(8_000_00L, snapshot.totalDebt)
        assertTrue(!view.settled)
    }

    @Test
    fun internalMovementsMustCloseAndExternalOnesMustNot() {
        assertNull(Ledger.violations(EntryKind.ALLOCATE, listOf(LedgerLine(prealloc, -100), LedgerLine(rent, 100))))
        assertNotNull(Ledger.violations(EntryKind.ALLOCATE, listOf(LedgerLine(prealloc, -100), LedgerLine(rent, 90))))
        assertNotNull(Ledger.violations(EntryKind.TRANSFER, emptyList()))
        assertNull(Ledger.violations(EntryKind.EXPENSE, listOf(LedgerLine(suspense, -100))))
        assertNull(Ledger.violations(EntryKind.INCOME, listOf(LedgerLine(prealloc, 100))))
        assertTrue(Ledger.isInternal(EntryKind.RECONCILE))
        assertTrue(!Ledger.isInternal(EntryKind.BORROW))
    }

    /** Nothing is stored as a balance, so a corrected or deleted line propagates everywhere. */
    @Test
    fun deletingAHistoryLineRecomputesEveryNumber() {
        val lines = listOf(
            LineRow(1, prealloc, 100_00),
            LineRow(2, prealloc, -70_00),
            LineRow(2, rent, 70_00),
        )
        val before = snap(lines, listOf(entry(1, EntryKind.INCOME, 100_00), entry(2, EntryKind.ALLOCATE, 70_00)))
        val after = snap(lines.filterNot { it.entryId == 1L }, listOf(entry(2, EntryKind.ALLOCATE, 70_00)))
        assertEquals(100_00L, before.cash)
        assertEquals(0L, after.cash)
        assertEquals(-70_00L, balance(after, prealloc))
        assertEquals(70_00L, balance(after, rent))
    }

    @Test
    fun netWorthSubtractsWhatIsOwed() {
        val debt = DebtRecord(9, "网贷", received = 100_00, totalDue = 120_00, nextDueDay = null, note = "", createdAt = 0)
        val snapshot = snap(
            listOf(LineRow(1, prealloc, 200_00)),
            listOf(entry(1, EntryKind.INCOME, 200_00)),
            debts = listOf(debt),
            allocations = listOf(AllocationRow(9, 20_00, today.toEpochDay())),
        )
        assertEquals(200_00L, snapshot.cash)
        assertEquals(100_00L, snapshot.totalDebt)
        assertEquals(100_00L, snapshot.netWorth)
    }

    @Test
    fun pendingOutsideTheWindowIsKeptButNotListed() {
        val inWindow = PendingRecord(1, 50_00, today.plusDays(10).toEpochDay(), "水电", false)
        val outWindow = PendingRecord(2, 80_00, today.plusDays(120).toEpochDay(), "保费", false)
        val snapshot = snap(emptyList(), pending = listOf(inWindow, outWindow), windowDays = 30)
        assertEquals(listOf(1L), snapshot.upcoming.map { it.id })
        assertEquals(50_00L, snapshot.upcomingTotal)
        assertEquals(2, snapshot.pendingAll.size)
    }

    /** 还款日 in the window surfaces the debt even without a schedule. */
    @Test
    fun debtWithDueDateJoinsTheUpcomingList() {
        val debt = DebtRecord(
            9, "花呗", 100_00, 120_00, today.plusDays(5).toEpochDay(), "", 0
        )
        val snapshot = snap(emptyList(), debts = listOf(debt), windowDays = 30)
        assertEquals(listOf(9L), snapshot.dueDebts.map { it.id })
    }

    @Test
    fun moneyRoundTripsThroughInputWithoutGrouping() {
        listOf(1L, 99L, 100L, 12_345_678L, 999_999_999_999L).forEach { cents ->
            assertEquals(cents, parseMoney(centsToInput(cents)))
        }
        assertEquals("1,234.50", formatMoney(123_450))
        assertEquals("−1,234.50", formatMoney(-123_450))
        assertNull(parseMoney("1.234"))
        assertNull(parseMoney("abc"))
        assertEquals(10L, parseMoney("0.1"))
        assertEquals(30L, (parseMoney("0.1") ?: 0L) + (parseMoney("0.2") ?: 0L))
    }

    @Test
    fun debtProgressClampsAtSettled() {
        val view = DebtView(1, "信用卡", received = 100_00, totalDue = 110_00, repaid = 110_00, nextDueDay = null, note = "")
        assertTrue(view.settled)
        assertEquals(0L, view.remaining)
        assertEquals(1f, view.progress, 0.0001f)
        assertEquals(10_00L, view.cost)
    }
}
