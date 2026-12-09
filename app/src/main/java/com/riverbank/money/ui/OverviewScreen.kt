package com.riverbank.money.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.riverbank.money.AppViewModel
import com.riverbank.money.core.EntryRecord
import com.riverbank.money.core.formatMoney
import com.riverbank.money.ui.components.AnimatedMoney
import com.riverbank.money.ui.components.EmptyBlock
import com.riverbank.money.ui.components.Hint
import com.riverbank.money.ui.components.SectionLabel
import com.riverbank.money.ui.theme.BlockGap
import com.riverbank.money.ui.theme.MoneyStyle
import com.riverbank.money.ui.theme.RowGap
import com.riverbank.money.ui.theme.ScreenMargin
import com.riverbank.money.ui.theme.TightGap

@Composable
fun OverviewScreen(vm: AppViewModel, onOpen: (Overlay) -> Unit) {
    val state by vm.state.collectAsState()
    val snap = state.snapshot ?: return Box(Modifier.fillMaxSize())

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, top = 28.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(BlockGap),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SectionLabel("河湾")
                TextButton(onClick = { onOpen(Overlay.Settings) }) {
                    Text("设置", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(TightGap)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel("我现在有多少钱")
                    WindowChips(listOf(7, 30, 90, 180), state.windowDays) { vm.setWindow(it) }
                }
                AnimatedMoney(snap.cash, MaterialTheme.typography.displaySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp), modifier = Modifier.fillMaxWidth()) {
                    MiniStat("欠", snap.totalDebt, MaterialTheme.colorScheme.onSurfaceVariant)
                    MiniStat("净资产", snap.netWorth, MaterialTheme.colorScheme.outline)
                    MiniStat("可自由调配", snap.free, MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (snap.pendingReconcile > 0) {
            item {
                Surface(
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    shape = MaterialTheme.shapes.small,
                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .clickable { onOpen(Overlay.Reconcile) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text("待盘账", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                            Text(formatMoney(snap.pendingReconcile), style = MoneyStyle.merge(MaterialTheme.typography.titleMedium))
                        }
                        Text("去盘账", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(RowGap)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    SectionLabel("未来 ${snap.windowDays} 天要付")
                    Text(formatMoney(snap.upcomingTotal), style = MoneyStyle.merge(MaterialTheme.typography.bodyMedium))
                }

                if (snap.upcoming.isEmpty() && snap.dueDebts.isEmpty()) {
                    Hint("还没有记待付。记下来，才知道这笔钱能不能动。")
                }
                snap.upcoming.forEach { pending ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                pending.note.ifBlank { "待付" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(dayText(pending.expectedDay), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
                        }
                        Text(formatMoney(pending.amount), style = MoneyStyle.merge(MaterialTheme.typography.bodyMedium))
                    }
                }
                snap.dueDebts.forEach { debt ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(debt.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "还款日 ${debt.nextDueDay?.let(::dayText) ?: "—"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
                GhostAction("添加待付") { onOpen(Overlay.Pending) }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(RowGap)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionLabel("最近流水")
                    TextButton(onClick = { onOpen(Overlay.Log) }) {
                        Text("全部", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                if (snap.entries.isEmpty()) {
                    EmptyBlock("账本还是空的", "先记一笔收入，再把它分配到各个用途。")
                }
                snap.entries.take(5).forEach { entry -> EntryRow(entry) }
            }
        }
    }
}

@Composable
private fun MiniStat(label: String, cents: Long, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline)
        Text(formatMoney(cents), style = MoneyStyle.merge(MaterialTheme.typography.bodyMedium), color = color)
    }
}

@Composable
fun EntryRow(entry: EntryRecord) {
    val effect = cashEffect(entry.kind, entry.amount)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                entry.note.ifBlank { kindLabel(entry.kind) },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                "${dayText(entry.day)} · ${kindLabel(entry.kind)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline,
            )
        }
        Text(
            if (effect == 0L) formatMoney(entry.amount) else formatMoney(effect),
            style = MoneyStyle.merge(MaterialTheme.typography.bodyMedium),
            color = if (effect == 0L) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onBackground,
        )
    }
}

@Composable
fun GhostAction(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(0.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
    }
}
