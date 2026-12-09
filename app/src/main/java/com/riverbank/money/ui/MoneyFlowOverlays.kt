package com.riverbank.money.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.riverbank.money.AppViewModel
import com.riverbank.money.core.PoolView
import com.riverbank.money.core.centsToInput
import com.riverbank.money.core.formatMoney
import com.riverbank.money.core.parseMoney
import com.riverbank.money.ui.components.AmountField
import com.riverbank.money.ui.components.DayField
import com.riverbank.money.ui.components.Hint
import com.riverbank.money.ui.components.NoteField
import com.riverbank.money.ui.components.SectionLabel
import com.riverbank.money.ui.components.tappable
import com.riverbank.money.ui.theme.MoneyStyle
import com.riverbank.money.ui.theme.TightGap
import java.time.LocalDate

@Composable
private fun InlineAmount(label: String, value: String, onChange: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onBackground,
        )
        OutlinedTextField(
            value = value,
            onValueChange = { next -> if (next.all { it.isDigit() || it == '.' }) onChange(next) },
            singleLine = true,
            prefix = { Text("¥", color = MaterialTheme.colorScheme.outline) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = MoneyStyle,
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.width(150.dp),
        )
    }
}

private fun SnapshotStateMap<Long, String>.total(): Long =
    values.mapNotNull { parseMoney(it) }.sumOf { it }

private fun SnapshotStateMap<Long, String>.pairs(): List<Pair<Long, Long>> =
    mapNotNull { (id, text) -> parseMoney(text)?.takeIf { it > 0 }?.let { id to it } }

@Composable
fun AllocateScreen(vm: AppViewModel, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    val snap = state.snapshot
    val available = snap?.prealloc?.balance ?: 0L
    val shares = remember { mutableStateMapOf<Long, String>() }
    var note by remember { mutableStateOf("") }
    var day by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    val allocated = shares.total()

    OverlayPage(
        title = "分配到用途",
        onClose = onClose,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SectionLabel("已分 ${formatMoney(allocated)}")
                SectionLabel("剩下 ${formatMoney(available - allocated)}")
            }
            SubmitButton("分配出去", allocated > 0 && allocated <= available) {
                vm.allocate(shares.pairs(), note, day)
                onClose()
            }
        },
    ) {
        Hint("可分配 ${formatMoney(available)}。分配只是贴标签，不改变你实际有多少钱。")
        snap?.purposes?.forEach { pool ->
            InlineAmount(pool.name, shares[pool.id] ?: "") { shares[pool.id] = it }
        }
        DayField(day) { day = it }
        NoteField(note, { note = it }, "备注（可选）")
    }
}

@Composable
fun ReconcileScreen(vm: AppViewModel, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    val snap = state.snapshot
    val pending = snap?.pendingReconcile ?: 0L
    val shares = remember { mutableStateMapOf<Long, String>() }
    val payments = remember { mutableStateMapOf<Long, String>() }
    var note by remember { mutableStateOf("") }
    var day by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    val remaining = pending - shares.total()

    OverlayPage(
        title = "盘账",
        onClose = onClose,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                SectionLabel("待盘账 ${formatMoney(pending)}")
                SectionLabel(if (remaining == 0L) "已分完" else "还差 ${formatMoney(remaining)}")
            }
            SubmitButton("提交盘账", pending > 0 && remaining == 0L) {
                vm.reconcile(shares.pairs(), payments.pairs(), note, day)
                onClose()
            }
        },
    ) {
        Hint("把已经花掉的钱按真实用途归位。这一步不改变你实际有多少钱，只是让账本追上现实。")

        SectionLabel("各用途花了多少")
        snap?.purposes?.forEach { pool ->
            InlineAmount(pool.name, shares[pool.id] ?: "") { shares[pool.id] = it }
        }

        if (remaining != 0L && snap?.purposes?.isNotEmpty() == true) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel("剩余全归")
                snap.purposes.forEach { pool ->
                    Text(
                        pool.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable {
                                val current = parseMoney(shares[pool.id] ?: "") ?: 0L
                                shares[pool.id] = centsToInput(current + remaining)
                            }
                            .padding(vertical = 4.dp),
                    )
                }
            }
        }

        val unsettled = snap?.debts?.filter { !it.settled }.orEmpty()
        if (unsettled.isNotEmpty()) {
            SectionLabel("这轮还掉了几笔债")
            unsettled.forEach { debt ->
                InlineAmount(debt.name, payments[debt.id] ?: "") { payments[debt.id] = it }
            }
            Hint("这些金额会从「欠多少」里减掉。别忘了给对应的池填上同样的数额。")
        }

        DayField(day) { day = it }
        NoteField(note, { note = it }, "备注（可选）")
    }
}

@Composable
fun TransferScreen(vm: AppViewModel, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    val pools = state.snapshot?.pools.orEmpty()
    var from by remember { mutableStateOf<Long?>(null) }
    var to by remember { mutableStateOf<Long?>(null) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var day by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    val cents = parseMoney(amount)

    OverlayPage(
        title = "调拨",
        onClose = onClose,
        footer = {
            SubmitButton("转过去", cents != null && cents > 0 && from != null && to != null && from != to) {
                vm.transfer(from ?: 0L, to ?: 0L, cents ?: 0, note, day)
                onClose()
            }
        },
    ) {
        Hint("从一个池挪到另一个池。总余额不变，也不会进收支统计。")
        PoolPicker("从", pools, from) { from = it }
        PoolPicker("到", pools, to) { to = it }
        AmountField(amount, { amount = it }, "金额")
        DayField(day) { day = it }
        NoteField(note, { note = it }, "理由（可选）")
    }
}

@Composable
private fun PoolPicker(label: String, pools: List<PoolView>, selected: Long?, onSelect: (Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(TightGap)) {
        SectionLabel(label)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            pools.forEach { pool ->
                val active = pool.id == selected
                Text(
                    pool.name,
                    style = MaterialTheme.typography.labelSmall,
                    color = when {
                        active -> MaterialTheme.colorScheme.primary
                        pool.balance < 0 -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.outline
                    },
                    modifier = Modifier
                        .tappable { onSelect(pool.id) }
                        .padding(vertical = 4.dp),
                )
            }
        }
    }
}
