package com.riverbank.money

import com.riverbank.money.core.AllocationRow
import com.riverbank.money.core.BackupRead
import com.riverbank.money.core.DebtRecord
import com.riverbank.money.core.EntryKind
import com.riverbank.money.core.EntryRecord
import com.riverbank.money.core.LedgerDump
import com.riverbank.money.core.LineRow
import com.riverbank.money.core.PendingRecord
import com.riverbank.money.core.PoolKind
import com.riverbank.money.core.PoolRow
import com.riverbank.money.core.decodeBackup
import com.riverbank.money.core.deriveSnapshot
import com.riverbank.money.core.encodeBackup
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * From v0.2 the backup file is a public interface: a build written years from now must still read
 * what this one writes. So the tests below assert the file's promises rather than JSON mechanics —
 * the four numbers survive a round trip, and a damaged, partial, or future file is refused loudly
 * instead of half-imported over a good ledger.
 */
class BackupTest {

    private val today: LocalDate = LocalDate.of(2026, 12, 9)
    private val prealloc = 1L
    private val suspense = 2L
    private val rent = 3L
    private val life = 4L
    private val repay = 5L

    private val pools = listOf(
        PoolRow(prealloc, "预分配", PoolKind.PREALLOC, 0, false),
        PoolRow(suspense, "开支池", PoolKind.SUSPENSE, 1, false),
        PoolRow(rent, "房租", PoolKind.PURPOSE, 2, false),
        PoolRow(life, "维生", PoolKind.PURPOSE, 3, false),
        PoolRow(repay, "还债", PoolKind.PURPOSE, 4, false),
    )

    /** One realistic fortnight: 工资 → 分配 → 支出 → 借入 → 盘账（归位 + 还一笔债）。 */
    private fun fixture() = LedgerDump(
        pools = pools,
        entries = listOf(
            EntryRecord(1, today.toEpochDay() - 14, 1, EntryKind.INCOME, "12月工资", 1200_00),
            EntryRecord(2, today.toEpochDay() - 13, 2, EntryKind.ALLOCATE, "月初分配", 1200_00),
            EntryRecord(3, today.toEpochDay() - 6, 3, EntryKind.EXPENSE, "买菜", 180_00),
            EntryRecord(4, today.toEpochDay() - 4, 4, EntryKind.EXPENSE, "地铁充值", 100_00),
            EntryRecord(5, today.toEpochDay() - 3, 5, EntryKind.BORROW, "借朋友", 500_00),
            EntryRecord(6, today.toEpochDay() - 1, 6, EntryKind.EXPENSE, "还朋友一期", 100_00),
            EntryRecord(7, today.toEpochDay(), 7, EntryKind.RECONCILE, "第一次盘账", 380_00),
        ),
        lines = listOf(
            LineRow(1, prealloc, 1200_00),
            LineRow(2, prealloc, -1200_00),
            LineRow(2, rent, 700_00),
            LineRow(2, life, 500_00),
            LineRow(3, suspense, -180_00),
            LineRow(4, suspense, -100_00),
            LineRow(5, prealloc, 500_00),
            LineRow(6, suspense, -100_00),
            LineRow(7, life, -280_00),
            LineRow(7, repay, -100_00),
            LineRow(7, suspense, 380_00),
        ),
        debts = listOf(DebtRecord(11, "朋友", 500_00, 560_00, today.toEpochDay() + 20, "", 1)),
        allocations = listOf(AllocationRow(11, 100_00, today.toEpochDay(), 7)),
        pendings = listOf(PendingRecord(21, 300_00, today.toEpochDay() + 5, "话费", false)),
    )

    private fun numbers(dump: LedgerDump) = with(
        deriveSnapshot(dump.pools, dump.lines, dump.entries, dump.debts, dump.allocations, dump.pendings, today, 30)
    ) {
        listOf(cash, free, pendingReconcile, totalDebt, netWorth)
    }

    private fun valid(text: String): LedgerDump = when (val read = decodeBackup(text)) {
        is BackupRead.Broken -> throw AssertionError("应当通过校验，实际被拒：${read.problems}")
        is BackupRead.Valid -> read.dump
    }

    private fun rejected(text: String): List<String> = when (val read = decodeBackup(text)) {
        is BackupRead.Valid -> throw AssertionError("这样的文件不该被接受")
        is BackupRead.Broken -> read.problems
    }

    @Test
    fun everyNumberSurvivesExportThenImport() {
        val original = fixture()
        val revived = valid(encodeBackup(original, today, System.currentTimeMillis()))
        assertEquals(listOf(1320_00L, 400_00L, 0L, 460_00L, 860_00L), numbers(original))
        assertEquals(numbers(original), numbers(revived))
        assertEquals(original, revived)
    }

    @Test
    fun fileStoresRowsInsteadOfBalances() {
        val text = encodeBackup(fixture(), today, 0L)
        assertTrue(text.contains("\"lines\""))
        assertTrue(text.contains("\"delta\""))
        // A per-pool balance in the file would fight whatever formula the next version uses.
        assertTrue(text.contains("\"balance\"").not())
    }

    @Test
    fun emptyLibraryIsStillAValidFile() {
        val blank = LedgerDump(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        val read = decodeBackup(encodeBackup(blank, today, 0L))
        assertTrue(read is BackupRead.Valid)
        val dump = (read as BackupRead.Valid).dump
        assertTrue(dump.isEmpty())
        assertEquals(listOf(0L, 0L, 0L, 0L, 0L), numbers(dump))
    }

    @Test
    fun refusesAFileFromANewerVersion() {
        assertTrue(rejected(doc(format = 7)).any { it.contains("更新版河湾") })
    }

    @Test
    fun refusesSomethingThatIsNotABackup() {
        assertTrue(rejected("""{"pools":[]}""").any { it.contains("format") })
        assertTrue(rejected("这不是 JSON").any { it.contains("JSON") })
    }

    @Test
    fun refusesRowsThisVersionCannotInterpret() {
        assertTrue(rejected(doc(pools = listOf(pool(1, "VAULT")))).any { it.contains("无法识别") })
        assertTrue(rejected(doc(entries = listOf(entry(1, "FEE")))).any { it.contains("请先升级") })
    }

    @Test
    fun refusesDanglingAndDuplicatedRows() {
        val rows = listOf(entry(1, "INCOME", 100))
        assertTrue(rejected(doc(entries = rows, lines = listOf(line(1, 99, 100)))).any { it.contains("不存在的资金池") })
        assertTrue(rejected(doc(entries = rows, lines = listOf(line(8, 1, 100)))).any { it.contains("不存在的记录") })
        assertTrue(rejected(doc(entries = rows + entry(1, "INCOME", 100))).any { it.contains("id 有重复") })
        assertTrue(
            rejected(doc(entries = rows, debts = emptyList(), allocations = listOf(allocation(9, 7)))).any {
                it.contains("不存在的债务")
            }
        )
    }

    @Test
    fun refusesAnInternalMovementThatDoesNotClose() {
        val problems = rejected(
            doc(
                pools = listOf(pool(1), pool(rent, "PURPOSE")),
                entries = listOf(entry(1, "ALLOCATE", 100)),
                lines = listOf(line(1, 1, -100), line(1, rent, 60)),
            )
        )
        assertTrue(problems.any { it.contains("没有闭合") })
    }

    @Test
    fun toleratesFieldsThisVersionDoesNotKnowAbout() {
        val text = doc(
            pools = listOf("""{"id":1,"name":"预分配","kind":"PREALLOC","sort":0,"archived":false,"color":"teal"}"""),
            entries = listOf("""{"id":1,"day":0,"createdAt":1,"kind":"INCOME","note":"","amount":100,"fx":"USD"}"""),
            lines = listOf(line(1, 1, 100)),
            extra = "\"generator\":\"riverbank 0.3.0\"",
        )
        val dump = valid(text)
        assertEquals(100L, deriveSnapshot(dump.pools, dump.lines, dump.entries, dump.debts, dump.allocations, dump.pendings, today, 30).cash)
    }

    @Test
    fun warnsWhenTheExportedChecksumDisagrees() {
        val text = encodeBackup(fixture(), today, 0L).replace(Regex("\"cash\"\\s*:\\s*-?[0-9]+"), "\"cash\": 1")
        val read = decodeBackup(text)
        assertTrue(read is BackupRead.Valid)
        assertTrue((read as BackupRead.Valid).warnings.any { it.contains("不一致") })
    }

    @Test
    fun acceptsAFileWithNothingButPendingsAndOneAllocation() {
        // The shape a real first week exports as: 一笔收入 + 一次分配 + 一叠待付便签，没有债务。
        val dump = LedgerDump(
            pools = pools.take(4),
            entries = listOf(
                entryOf(1, EntryKind.INCOME, 13_00),
                entryOf(2, EntryKind.ALLOCATE, 13_00),
            ),
            lines = listOf(
                LineRow(1, prealloc, 13_00),
                LineRow(2, prealloc, -13_00),
                LineRow(2, life, 13_00),
            ),
            debts = emptyList(),
            allocations = emptyList(),
            pendings = (1L..7L).map { PendingRecord(it, it * 10_00, today.toEpochDay() + it, "便签$it", false) },
        )
        val read = decodeBackup(encodeBackup(dump, today, System.currentTimeMillis()))
        assertTrue(read is BackupRead.Valid)
        assertEquals(numbers(dump), numbers((read as BackupRead.Valid).dump))
        assertTrue(read.warnings.isEmpty())
    }

    private fun entryOf(id: Long, kind: EntryKind, amount: Long) =
        EntryRecord(id, today.toEpochDay(), id, kind, "", amount)

    // ---- hand-written JSON, because these cases cannot be expressed by editing a good dump ----

    private fun doc(
        format: Int = 1,
        pools: List<String> = listOf(pool(1), pool(2, "SUSPENSE")),
        entries: List<String> = emptyList(),
        lines: List<String> = emptyList(),
        debts: List<String> = emptyList(),
        allocations: List<String> = emptyList(),
        pendings: List<String> = emptyList(),
        extra: String? = null,
    ): String = buildString {
        append('{')
        if (extra != null) append(extra).append(',')
        append("\"format\":").append(format)
        for ((key, rows) in listOf(
            "pools" to pools, "entries" to entries, "lines" to lines,
            "debts" to debts, "allocations" to allocations, "pendings" to pendings,
        )) {
            append(",\"").append(key).append("\":[")
            rows.joinTo(this, ",")
            append(']')
        }
        append('}')
    }

    private fun pool(id: Long, kind: String = "PREALLOC") =
        """{"id":$id,"name":"池$id","kind":"$kind","sort":$id,"archived":false}"""

    private fun entry(id: Long, kind: String, amount: Long = 100L) =
        """{"id":$id,"day":0,"createdAt":$id,"kind":"$kind","note":"","amount":$amount}"""

    private fun line(entryId: Long, poolId: Long, delta: Long) =
        """{"entryId":$entryId,"poolId":$poolId,"delta":$delta}"""

    private fun allocation(debtId: Long, entryId: Long, cents: Long = 100L) =
        """{"debtId":$debtId,"entryId":$entryId,"cents":$cents,"day":0}"""
}
