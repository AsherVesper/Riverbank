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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.riverbank.money.AppViewModel
import com.riverbank.money.core.PoolKind
import com.riverbank.money.core.PoolView
import com.riverbank.money.core.formatMoney
import com.riverbank.money.ui.components.AmountField
import com.riverbank.money.ui.components.EmptyBlock
import com.riverbank.money.ui.components.Hint
import com.riverbank.money.ui.components.NoteField
import com.riverbank.money.ui.components.SectionLabel
import com.riverbank.money.ui.theme.BlockGap
import com.riverbank.money.ui.theme.MoneyStyle
import com.riverbank.money.ui.theme.RowGap
import com.riverbank.money.ui.theme.ScreenMargin
import com.riverbank.money.ui.theme.TightGap

@Composable
fun FundsScreen(vm: AppViewModel, onOpen: (Overlay) -> Unit) {
    val state by vm.state.collectAsState()
    val snap = state.snapshot ?: return Box(Modifier.fillMaxSize())
    var adding by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    val channels = snap.pools.filter { it.kind != PoolKind.PURPOSE }
    val purposes = snap.purposes

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = ScreenMargin, end = ScreenMargin, top = 28.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(BlockGap),
    ) {
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SectionLabel("资金池")
                TextButton(onClick = { adding = !adding }) {
                    Text(if (adding) "收起" else "新增池", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (adding) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TightGap)) {
                    NoteField(newName, { newName = it }, "用途名称", Modifier.weight(1f))
                    Button(
                        onClick = {
                            if (newName.isNotBlank()) {
                                vm.addPool(newName)
                                newName = ""
                                adding = false
                            }
                        },
                        shape = MaterialTheme.shapes.small,
                    ) { Text("加", style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(RowGap)) {
                channels.forEach { pool -> ChannelRow(pool, snap.pendingReconcile) { onOpen(Overlay.PoolDetail(it)) } }
            }
        }

        if (purposes.isEmpty()) {
            item { EmptyBlock("还没有用途池", "建几个池，比如房租、还债、维生，收入进来就往里分配。") }
        }

        items(purposes, key = { it.id }) { pool ->
            PurposeRow(pool) { onOpen(Overlay.PoolDetail(it)) }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(TightGap), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = { onOpen(Overlay.Allocate) },
                    enabled = (snap.prealloc?.balance ?: 0L) > 0,
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        disabledContainerColor = MaterialTheme.colorScheme.background,
                        disabledContentColor = MaterialTheme.colorScheme.outline,
                    ),
                    modifier = Modifier.weight(1f),
                ) { Text("分配", style = MaterialTheme.typography.bodyMedium) }

                Button(
                    onClick = { onOpen(Overlay.Reconcile) },
                    enabled = snap.pendingReconcile > 0,
                    shape = MaterialTheme.shapes.small,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (snap.pendingReconcile > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.background,
                        disabledContainerColor = MaterialTheme.colorScheme.background,
                        disabledContentColor = MaterialTheme.colorScheme.outline,
                    ),
                    modifier = Modifier.weight(1f),
                ) { Text("盘账", style = MaterialTheme.typography.bodyMedium) }

                OutlinedButton(
                    onClick = { onOpen(Overlay.Transfer) },
                    shape = MaterialTheme.shapes.small,
                    modifier = Modifier.weight(1f),
                ) { Text("调拨", style = MaterialTheme.typography.bodyMedium) }
            }
        }

        if (snap.pendingReconcile > 0) {
            item { Hint("待盘账 ${formatMoney(snap.pendingReconcile)} 还没归到用途上，这部分钱已经花出去了。") }
        }
    }
}

@Composable
private fun ChannelRow(pool: PoolView, pending: Long, onOpen: (Long) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(pool.id) },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                pool.name + if (pool.kind == PoolKind.PREALLOC) " · 待分配" else " · 待归位",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline,
            )
            Text(
                if (pool.kind == PoolKind.SUSPENSE) formatMoney(-pool.balance) else formatMoney(pool.balance),
                style = MoneyStyle.merge(MaterialTheme.typography.bodyMedium),
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun PurposeRow(pool: PoolView, onOpen: (Long) -> Unit) {
    val negative = pool.balance < 0
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onOpen(pool.id) }
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            pool.name,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(TightGap)) {
            if (negative) {
                Text("超支", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            Text(
                formatMoney(pool.balance),
                style = MoneyStyle.merge(MaterialTheme.typography.titleMedium),
                color = if (negative) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onBackground,
            )
        }
    }
}
