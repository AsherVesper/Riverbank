package com.riverbank.money.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riverbank.money.AppViewModel
import com.riverbank.money.core.DebtView
import com.riverbank.money.core.formatMoney
import com.riverbank.money.ui.components.AnimatedMoney
import com.riverbank.money.ui.components.EmptyBlock
import com.riverbank.money.ui.components.Hint
import com.riverbank.money.ui.components.SectionLabel
import com.riverbank.money.ui.theme.BlockGap
import com.riverbank.money.ui.theme.MoneyStyle
import com.riverbank.money.ui.theme.ScreenMargin
import com.riverbank.money.ui.theme.TightGap

@Composable
fun DebtsScreen(vm: AppViewModel, onOpen: (Overlay) -> Unit) {
    val state by vm.state.collectAsState()
    val snap = state.snapshot ?: return Box(Modifier.fillMaxSize())
    val open = snap.debts.filterNot { it.settled }
    val closed = snap.debts.filter { it.settled }
    val first = snap.debtSeries.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, top = 28.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(BlockGap),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SectionLabel("我现在欠多少钱")
                TextButton(onClick = { onOpen(Overlay.Debt(null)) }) {
                    Text("添加债务", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(RowGap2)) {
                AnimatedMoney(snap.totalDebt, MaterialTheme.typography.displaySmall)
                if (snap.debtSeries.size >= 2 && first != null) {
                    DebtSparkline(snap.debtSeries)
                    Hint("最早记录 ${formatMoney(first)} · 净资产 ${formatMoney(snap.netWorth)}")
                }
            }
        }

        if (snap.debts.isEmpty()) {
            item { EmptyBlock("还没有记债务", "记一笔欠款，才知道还剩多少要走完。") }
        }

        open.forEach { debt ->
            item { DebtCard(debt) { onOpen(Overlay.Debt(it)) } }
        }

        if (closed.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(RowGap2)) {
                    SectionLabel("已结清 ${closed.size} 笔")
                    closed.forEach { debt ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpen(Overlay.Debt(debt.id)) },
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(debt.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.outline)
                            Text("已结清", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.tertiary)
                        }
                    }
                }
            }
        }
    }
}

private val RowGap2 = 14.dp

@Composable
private fun DebtCard(debt: DebtView, onOpen: (Long) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(debt.id) }
            .padding(vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(TightGap),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(debt.name, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
            Text(
                formatMoney(debt.remaining),
                style = MoneyStyle.merge(MaterialTheme.typography.titleMedium),
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        ThinProgress(debt.progress)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            val due = debt.nextDueDay?.let { dayText(it) } ?: "未设还款日"
            val overdue = debt.nextDueDay != null && debt.nextDueDay!! < java.time.LocalDate.now().toEpochDay()
            Text(
                due,
                style = MaterialTheme.typography.labelSmall,
                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
            )
            Text(
                "总应还 ${formatMoney(debt.totalDue)} · 成本 ${formatMoney(debt.cost)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}
