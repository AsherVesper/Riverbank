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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class UiState(
    val snapshot: Snapshot? = null,
    val windowDays: Int = 30,
    val toast: String? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = Repository(getApplication<RiverbankApp>().database)
    private val prefs = getApplication<Application>().getSharedPreferences("riverbank", Context.MODE_PRIVATE)

    private val tick = MutableStateFlow(0)
    private val window = MutableStateFlow(prefs.getInt("window_days", 30))
    private val toast = MutableStateFlow<String?>(null)

    val state: StateFlow<UiState> = window.flatMapLatest { days ->
        tick.flatMapLatest {
            kotlinx.coroutines.flow.flow {
                emit(repo.load(LocalDate.now(), days))
            }
        }
    }.let { snapshotFlow ->
        kotlinx.coroutines.flow.combine(snapshotFlow, window, toast) { snap, days, note ->
            UiState(snap, days, note)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        viewModelScope.launch {
            repo.ensureSeeded()
            bump()
        }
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
}

fun entrySortKey(entry: EntryRecord): String = entry.day.toString()
