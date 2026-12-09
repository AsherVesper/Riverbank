package com.riverbank.money.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.riverbank.money.AppViewModel
import com.riverbank.money.BuildConfig
import com.riverbank.money.core.EntryKind
import com.riverbank.money.core.EntryRecord
import com.riverbank.money.core.PoolKind
import com.riverbank.money.core.PoolLineView
import com.riverbank.money.core.centsToInput
import com.riverbank.money.core.formatMoney
import com.riverbank.money.core.parseMoney
import com.riverbank.money.ui.components.AmountField
import com.riverbank.money.ui.components.AnimatedMoney
import com.riverbank.money.ui.components.DayField
import com.riverbank.money.ui.components.EmptyBlock
import com.riverbank.money.ui.components.GhostButton
import com.riverbank.money.ui.components.Hint
import com.riverbank.money.ui.components.NoteField
import com.riverbank.money.ui.components.SectionLabel
import com.riverbank.money.ui.components.tappable
import com.riverbank.money.ui.theme.MoneyStyle
import com.riverbank.money.ui.theme.TightGap
import java.time.LocalDate
import kotlinx.coroutines.launch

@Composable
private fun smallMoneyStyle(): TextStyle = MaterialTheme.typography.bodyMedium.merge(MoneyStyle)

@Composable
fun DebtEditorScreen(vm: AppViewModel, id: Long?, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    val existing = if (id == null) null else state.snapshot?.debts?.firstOrNull { it.id == id }
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var received by remember { mutableStateOf(existing?.let { centsToInput(it.received) } ?: "") }
    var totalDue by remember { mutableStateOf(existing?.let { centsToInput(it.totalDue) } ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var hasDue by remember { mutableStateOf(existing?.nextDueDay != null) }
    var dueDay by remember { mutableLongStateOf(existing?.nextDueDay ?: LocalDate.now().plusDays(30).toEpochDay()) }

    val receivedCents = parseMoney(received)
    val dueCents = parseMoney(totalDue)
    val ready = name.isNotBlank() && receivedCents != null && receivedCents > 0 &&
        dueCents != null && dueCents >= receivedCents

    OverlayPage(
        title = if (id == null) "新增债务" else "编辑债务",
        onClose = onClose,
        footer = {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (id != null) {
                    IconButton(onClick = { vm.deleteDebt(id); onClose() }, modifier = Modifier.size(44.dp)) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "删除这笔债务",
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
                SubmitButton("保存", ready) {
                    vm.saveDebt(id, name, receivedCents ?: 0, dueCents ?: 0, if (hasDue) dueDay else null, note)
                    onClose()
                }
            }
        },
    ) {
        Hint("记下你实际到手的钱，和你最终要还的钱。差额就是这笔债的成本。")
        NoteField(name, { name = it }, "债主 / 平台")
        AmountField(received, { received = it }, "到手金额")
        AmountField(totalDue, { totalDue = it }, "含息总应还")

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SectionLabel("下次还款日")
            Text(
                if (hasDue) "已设置" else "不设",
                style = MaterialTheme.typography.labelSmall,
                color = if (hasDue) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .clickable { hasDue = !hasDue }
                    .padding(vertical = TightGap),
            )
        }
        if (hasDue) {
            DayField(dueDay) { dueDay = it }
            Hint("只用来提醒，不会自动排期，也不会替你算利息。")
        }

        NoteField(note, { note = it }, "备注（可选）")

        val cost = (dueCents ?: 0L) - (receivedCents ?: 0L)
        if (cost > 0L) {
            SectionLabel("这笔债的成本 ${formatMoney(cost)}")
        }
        if (existing != null) {
            SectionLabel(
                "已还 ${formatMoney(existing.repaid)} · 还欠 ${formatMoney(existing.remaining)}",
            )
            Hint("还款在盘账时扣减，所以这里的数字跟上一次盘账。")
        }
    }
}

@Composable
fun PoolDetailScreen(vm: AppViewModel, poolId: Long, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    val pool = state.snapshot?.pools?.firstOrNull { it.id == poolId }
    var history by remember { mutableStateOf<List<PoolLineView>>(emptyList()) }
    var editing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(pool?.name ?: "") }

    LaunchedEffect(poolId, state) { history = vm.poolHistory(poolId) }

    OverlayPage(
        title = pool?.name ?: "资金池",
        onClose = onClose,
        footer = {
            if (pool?.kind == PoolKind.PURPOSE) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    IconButton(onClick = { vm.movePool(pool.id, true) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "上移", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = { vm.movePool(pool.id, false) }, modifier = Modifier.size(40.dp)) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "下移", modifier = Modifier.size(20.dp))
                    }
                    IconButton(
                        onClick = { vm.deletePool(pool.id); onClose() },
                        modifier = Modifier.size(40.dp),
                    ) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "删除资金池",
                            tint = MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }
        },
    ) {
        if (pool == null) {
            Hint("这个池已经不在了。")
            return@OverlayPage
        }
        AnimatedMoney(pool.balance, MaterialTheme.typography.headlineMedium)
        if (pool.balance < 0L) {
            Hint("超支 ${formatMoney(-pool.balance)}。这个负数就是还没平掉的账。")
        }
        if (editing) {
            NoteField(name, { name = it }, "池名")
            SubmitButton("改名", name.isNotBlank()) {
                vm.renamePool(pool.id, name.trim())
                editing = false
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SectionLabel(
                    when (pool.kind) {
                        PoolKind.PREALLOC -> "预分配池 · 还没指定用途的钱"
                        PoolKind.SUSPENSE -> "开支池 · 花出去了但还没归位"
                        PoolKind.PURPOSE -> "用途池"
                    }
                )
                if (pool.kind == PoolKind.PURPOSE) {
                    Text(
                        "改名",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .clickable { editing = true; name = pool.name }
                            .padding(vertical = TightGap),
                    )
                }
            }
        }

        SectionLabel("流水")
        if (history.isEmpty()) {
            Hint("还没有记录。")
        }
        history.take(30).forEach { line ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        line.note.ifBlank { kindLabel(line.kind) },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        "${dayText(line.day)} · ${kindLabel(line.kind)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                Text(
                    formatMoney(line.delta),
                    style = smallMoneyStyle(),
                    color = if (line.delta < 0L) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onBackground,
                )
            }
        }
    }
}

private val logFilters = listOf(
    null to "全部",
    EntryKind.INCOME to "收入",
    EntryKind.EXPENSE to "支出",
    EntryKind.BORROW to "借入",
    EntryKind.ALLOCATE to "分配",
    EntryKind.RECONCILE to "盘账",
)

@Composable
fun LogScreen(vm: AppViewModel, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    var filter by remember { mutableStateOf<EntryKind?>(null) }
    var editingId by remember { mutableStateOf<Long?>(null) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var day by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }

    val entries = state.snapshot?.entries.orEmpty().filter { filter == null || it.kind == filter }

    OverlayPage(
        title = "收支记录",
        onClose = onClose,
        footer = {
            if (editingId != null) {
                SubmitButton("保存修改", parseMoney(amount) != null) {
                    vm.editEntry(editingId ?: 0L, parseMoney(amount) ?: 0L, note, day)
                    editingId = null
                }
            }
        },
    ) {
        Hint("这是一份流入流出日志。真正的答案在总览那四个数里。")
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            logFilters.forEach { (kind, label) ->
                val active = kind == filter
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    modifier = Modifier
                        .clickable { filter = kind; editingId = null }
                        .padding(vertical = TightGap),
                )
            }
        }

        if (entries.isEmpty()) {
            EmptyBlock("还没有记录", "记一笔收支，这里就会长出来。")
        }

        entries.forEach { entry ->
            if (editingId == entry.id) {
                Column(verticalArrangement = Arrangement.spacedBy(TightGap)) {
                    AmountField(amount, { amount = it }, "金额")
                    NoteField(note, { note = it }, "备注")
                    DayField(day) { day = it }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .tappable {
                            if (entry.kind == EntryKind.INCOME || entry.kind == EntryKind.BORROW ||
                                entry.kind == EntryKind.EXPENSE
                            ) {
                                editingId = entry.id
                                amount = centsToInput(entry.amount)
                                note = entry.note
                                day = entry.day
                            }
                        }
                        .padding(vertical = 5.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    EntryRow(entry)
                    if (entry.kind == EntryKind.ALLOCATE || entry.kind == EntryKind.RECONCILE ||
                        entry.kind == EntryKind.TRANSFER
                    ) {
                        SectionLabel("内部动作 · 不改变总余额")
                    }
                }
            }
        }
    }
}

@Composable
fun SettingsScreen(vm: AppViewModel, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    val snap = state.snapshot
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }

    val exporter = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) {
            busy = false
            vm.showNotice("没有选择位置，导出取消了")
        } else {
            vm.exportBackup(uri)
            busy = false
        }
    }
    val importer = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        busy = false
        if (uri != null) vm.importBackup(uri)
    }
    val suggestedName = "riverbank-" + LocalDate.now().toString() + ".json"
    val pending = state.pendingImport

    OverlayPage(title = "设置", onClose = { vm.cancelImport(); onClose() }) {
        SectionLabel("数据")
        Hint("导出是一份纯文本 JSON，里面只有原始流水，没有任何算出来的余额。这样即使以后表结构改了，旧文件也还能读回来。")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SubmitButton(if (busy) "准备中…" else "导出数据", enabled = !busy && pending == null) {
                busy = true
                scope.launch {
                    runCatching { exporter.launch(suggestedName) }.onFailure {
                        busy = false
                        vm.showNotice("这台机器上打不开文件选择器，改用「手动拷贝 riverbank.db」")
                    }
                }
            }
            SubmitButton("选择备份文件", enabled = !busy && pending == null) {
                busy = true
                scope.launch {
                    runCatching { importer.launch(arrayOf("application/json", "text/plain", "*/*")) }
                        .onFailure {
                            busy = false
                            vm.showNotice("这台机器上打不开文件选择器")
                        }
                }
            }
        }
        if (pending == null) {
            Hint("导入是整库替换，不做合并。选完文件先把它算出来的四个数给你看，你点头才写库；不点头就什么都不动。")
        } else {
            SectionLabel("这个文件")
            Hint(
                "导出时间 " + (pending.exportedAtMillis?.let { millis ->
                    java.time.Instant.ofEpochMilli(millis)
                        .atZone(java.time.ZoneId.systemDefault())
                        .format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
                } ?: "未记录") +
                    " · ${pending.dump.pools.size} 个池 · ${pending.dump.entries.size} 条记录 · ${pending.dump.lines.size} 条记账行" +
                    " · ${pending.dump.debts.size} 笔债务 · ${pending.dump.pendings.size} 条待付"
            )
            Hint(
                "导入后：现金 ${formatMoney(pending.cash)} · 可自由调配 ${formatMoney(pending.free)}" +
                    " · 待盘账 ${formatMoney(pending.pendingReconcile)} · 欠 ${formatMoney(pending.totalDebt)}"
            )
            Hint(
                "现在：现金 ${formatMoney(snap?.cash ?: 0L)} · 可自由调配 ${formatMoney(snap?.free ?: 0L)}" +
                    " · 待盘账 ${formatMoney(snap?.pendingReconcile ?: 0L)} · 欠 ${formatMoney(snap?.totalDebt ?: 0L)}"
            )
            pending.warnings.forEach { Hint("注意：$it") }
            SubmitButton("确认：用这个文件覆盖全部数据", enabled = !busy) { vm.commitImport() }
            GhostButton(text = "取消，现在的账不动", onClick = { vm.cancelImport() })
        }

        SectionLabel("统计窗口")
        WindowChips(listOf(7, 15, 30, 90, 180), state.windowDays) { vm.setWindow(it) }
        Hint("「未来要付」只看窗口内的待付和还款日。")

        SectionLabel("账本")
        Hint("现金 ${formatMoney(snap?.cash ?: 0L)} · 欠 ${formatMoney(snap?.totalDebt ?: 0L)} · 净资产 ${formatMoney(snap?.netWorth ?: 0L)}")
        Hint("四个数都由流水推导，没有单独存放的余额。改任何一笔历史，其他数字会自动跟上。")

        SectionLabel("规则")
        Hint("收入进预分配池 → 分配到用途 → 支出先进开支池 → 盘账时归位并还债。")

        SectionLabel("版本 ${BuildConfig.VERSION_NAME}")
        Hint("桌面小组件、盘账趋势图、还款提醒在下一版。")
    }
}
