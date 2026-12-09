package com.riverbank.money

import android.app.Application
import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.riverbank.money.core.EntryRecord
import com.riverbank.money.core.Snapshot
import com.riverbank.money.data.Outcome
import com.riverbank.money.data.Repository
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Immutable
data class UiState(
    val snapshot: Snapshot? = null,
    val windowDays: Int = 30,
    val toast: String? = null,
    val pendingImport: StagedImport? = null,
)

/**
 * A parsed backup file waiting for the user to agree to overwrite. Shown with the numbers this file
 * would produce, because "导入会覆盖全部数据" is only a real warning if you can see what you are
 * replacing it with.
 */
@Immutable
data class StagedImport(
    val dump: com.riverbank.money.core.LedgerDump,
    val cash: Long,
    val free: Long,
    val totalDebt: Long,
    val pendingReconcile: Long,
    val exportedAtMillis: Long?,
    val warnings: List<String>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = Repository(getApplication<RiverbankApp>().database)
    private val prefs = getApplication<Application>().getSharedPreferences("riverbank", Context.MODE_PRIVATE)

    private val tick = MutableStateFlow(0)
    private val window = MutableStateFlow(prefs.getInt("window_days", 30))
    private val toast = MutableStateFlow<String?>(null)
    private val staged = MutableStateFlow<StagedImport?>(null)

    val state: StateFlow<UiState> = window.flatMapLatest { days ->
        tick.flatMapLatest {
            kotlinx.coroutines.flow.flow {
                emit(repo.load(LocalDate.now(), days))
            }
        }
    }.let { snapshotFlow ->
        kotlinx.coroutines.flow.combine(snapshotFlow, window, toast, staged) { snap, days, note, pending ->
            UiState(snap, days, note, pending)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        viewModelScope.launch {
            repo.ensureSeeded()
            bump()
        }
    }

    /** Surface a message in the same toast channel the record flows use. */
    fun showNotice(message: String) {
        toast.value = message
    }

    private fun bump() {
        tick.value += 1
    }

    private fun act(op: suspend () -> Outcome) {
        viewModelScope.launch {
            when (val result = op()) {
                is Outcome.Rejected -> toast.value = result.reason
                Outcome.Saved -> bump()
            }
        }
    }

    fun consumeToast() {
        toast.value = null
    }

    fun setWindow(days: Int) {
        prefs.edit().putInt("window_days", days).apply()
        window.value = days
    }

    fun recordIncome(amount: Long, note: String, day: Long) = act { repo.recordIncome(amount, note, day) }

    fun recordBorrow(amount: Long, creditor: String, totalDue: Long, note: String, day: Long) =
        act { repo.recordBorrow(amount, creditor, totalDue, note, day) }

    fun recordExpense(amount: Long, note: String, day: Long) = act { repo.recordExpense(amount, note, day) }

    fun allocate(shares: List<Pair<Long, Long>>, note: String, day: Long) = act { repo.allocate(shares, note, day) }

    fun transfer(from: Long, to: Long, amount: Long, note: String, day: Long) =
        act { repo.transfer(from, to, amount, note, day) }

    fun reconcile(shares: List<Pair<Long, Long>>, debtPayments: List<Pair<Long, Long>>, note: String, day: Long) =
        act { repo.reconcile(shares, debtPayments, note, day) }

    fun editEntry(id: Long, amount: Long, note: String, day: Long) = act { repo.editEntry(id, amount, note, day) }

    fun deleteEntry(id: Long) = act { repo.deleteEntry(id) }

    fun addPool(name: String) = act { repo.addPool(name).let { Outcome.Saved } }

    fun renamePool(id: Long, name: String) = act { repo.renamePool(id, name).let { Outcome.Saved } }

    fun movePool(id: Long, up: Boolean) = act { repo.movePool(id, up).let { Outcome.Saved } }

    fun deletePool(id: Long) = act { repo.deletePool(id) }

    fun saveDebt(id: Long?, name: String, received: Long, totalDue: Long, nextDueDay: Long?, note: String) =
        act { repo.saveDebt(id, name, received, totalDue, nextDueDay, note) }

    fun deleteDebt(id: Long) = act { repo.deleteDebt(id).let { Outcome.Saved } }

    fun addPending(amount: Long, expectedDay: Long, note: String) = act { repo.addPending(amount, expectedDay, note) }

    fun togglePending(id: Long, done: Boolean) = act { repo.togglePending(id, done).let { Outcome.Saved } }

    fun deletePending(id: Long) = act { repo.deletePending(id).let { Outcome.Saved } }

    fun settlePending(id: Long) = act { repo.settlePending(id, LocalDate.now().toEpochDay()) }

    suspend fun poolHistory(id: Long) = repo.poolHistory(id)

    /** Backup in, backup out. Both touch the file system off the main thread and never throw. */
    fun exportBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            val app = getApplication<RiverbankApp>()
            val dump = repo.dump()
            val text = com.riverbank.money.core.encodeBackup(dump, LocalDate.now(), System.currentTimeMillis())
            val failure = kotlin.runCatching {
                withContext(Dispatchers.IO) {
                    app.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                        ?: error("无法写入所选位置")
                }
            }.exceptionOrNull()
            showNotice(
                if (failure != null) "导出失败：${failure.message}"
                else "已导出 ${dump.entries.size} 条记录、${dump.lines.size} 条记账行"
            )
        }
    }

    /** Read and validate a backup file. Nothing is written to the database until `commitImport`. */
    fun importBackup(uri: android.net.Uri) {
        viewModelScope.launch {
            val app = getApplication<RiverbankApp>()
            val text = kotlin.runCatching {
                withContext(Dispatchers.IO) {
                    app.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: error("读不到所选文件")
                }
            }
            if (text.isFailure) {
                showNotice("导入失败：${text.exceptionOrNull()?.message}")
                return@launch
            }
            when (val parsed = com.riverbank.money.core.decodeBackup(text.getOrThrow())) {
                is com.riverbank.money.core.BackupRead.Broken -> {
                    staged.value = null
                    showNotice("文件不完整，没有导入：" + parsed.problems.take(3).joinToString("；"))
                }

                is com.riverbank.money.core.BackupRead.Valid -> {
                    val preview = com.riverbank.money.core.deriveSnapshot(
                        pools = parsed.dump.pools,
                        lines = parsed.dump.lines,
                        entries = parsed.dump.entries,
                        debts = parsed.dump.debts,
                        allocations = parsed.dump.allocations,
                        pending = parsed.dump.pendings,
                        today = LocalDate.now(),
                        windowDays = 30,
                    )
                    val meta = parsed.checks.exportedAt
                    staged.value = StagedImport(
                        dump = parsed.dump,
                        cash = preview.cash,
                        free = preview.free,
                        totalDebt = preview.totalDebt,
                        pendingReconcile = preview.pendingReconcile,
                        exportedAtMillis = meta,
                        warnings = parsed.warnings,
                    )
                }
            }
        }
    }

    fun cancelImport() {
        staged.value = null
    }

    /** The overwrite itself, deliberately behind a button that shows what the file contains. */
    fun commitImport() {
        val pending = staged.value ?: return
        staged.value = null
        viewModelScope.launch {
            when (val outcome = repo.restore(pending.dump)) {
                is Outcome.Rejected -> showNotice("导入失败：${outcome.reason}")
                Outcome.Saved -> {
                    bump()
                    val warn = pending.warnings.firstOrNull()?.let { "（$it）" } ?: ""
                    showNotice(
                        "已导入 ${pending.dump.entries.size} 条记录、${pending.dump.lines.size} 条记账行" +
                            "，现金 ${com.riverbank.money.core.formatMoney(pending.cash)}$warn"
                    )
                }
            }
        }
    }
}

fun entrySortKey(entry: EntryRecord): String = entry.day.toString()
