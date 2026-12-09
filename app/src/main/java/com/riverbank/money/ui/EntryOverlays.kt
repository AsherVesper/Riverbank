package com.riverbank.money.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.riverbank.money.AppViewModel
import com.riverbank.money.core.formatMoney
import com.riverbank.money.core.parseMoney
import com.riverbank.money.ui.components.AmountField
import com.riverbank.money.ui.components.DayField
import com.riverbank.money.ui.components.Hint
import com.riverbank.money.ui.components.NoteField
import com.riverbank.money.ui.components.SectionLabel
import com.riverbank.money.ui.components.SheetHeader
import com.riverbank.money.ui.theme.MoneyStyle
import com.riverbank.money.ui.theme.RowGap
import com.riverbank.money.ui.theme.ScreenMargin
import com.riverbank.money.ui.theme.TightGap
import java.time.LocalDate

@Composable
fun OverlayPage(
    title: String,
    onClose: () -> Unit,
    footer: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize()) {
        SheetHeader(title, onClose)
        // Lift-on-scroll: the line is only there once content has actually gone under the header,
        // and it fades in over the first 24dp instead of snapping.
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .graphicsLayer { alpha = (scroll.value / 24f).coerceIn(0f, 1f) }
                .background(MaterialTheme.colorScheme.outlineVariant)
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(horizontal = ScreenMargin, vertical = RowGap),
            verticalArrangement = Arrangement.spacedBy(RowGap),
        ) {
            content()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = ScreenMargin)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(TightGap),
        ) { footer() }
    }
}

@Composable
fun SubmitButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = MaterialTheme.shapes.small,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            disabledContainerColor = MaterialTheme.colorScheme.outlineVariant,
            disabledContentColor = MaterialTheme.colorScheme.outline,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(label, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
fun TypeSelector(options: List<Pair<QuickKind, String>>, selected: QuickKind, onSelect: (QuickKind) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (kind, label) ->
            val active = kind == selected
            Surface(
                color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                contentColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = MaterialTheme.shapes.small,
                border = if (!active) androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .clickable { onSelect(kind) }
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                )
            }
        }
    }
}

@Composable
fun QuickAddScreen(vm: AppViewModel, initial: QuickKind, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    var kind by remember { mutableStateOf(initial) }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var creditor by remember { mutableStateOf("") }
    var totalDue by remember { mutableStateOf("") }
    var day by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }

    val cents = parseMoney(amount)
    val dueCents = parseMoney(totalDue)
    val ready = cents != null && cents > 0 && (kind != QuickKind.BORROW || dueCents != null && dueCents > 0)

    OverlayPage(
        title = when (kind) {
            QuickKind.EXPENSE -> "记一笔支出"
            QuickKind.INCOME -> "记一笔收入"
            QuickKind.BORROW -> "记一笔借入"
        },
        onClose = onClose,
        footer = {
            SubmitButton("保存", ready) {
                when (kind) {
                    QuickKind.EXPENSE -> vm.recordExpense(cents ?: 0, note, day)
                    QuickKind.INCOME -> vm.recordIncome(cents ?: 0, note, day)
                    QuickKind.BORROW -> vm.recordBorrow(cents ?: 0, creditor, dueCents ?: 0, note, day)
                }
                onClose()
            }
        },
    ) {
        TypeSelector(
            listOf(QuickKind.EXPENSE to "支出", QuickKind.INCOME to "收入", QuickKind.BORROW to "借入"),
            kind,
        ) { kind = it }

        AmountField(amount, { amount = it }, "金额")
        DayField(day) { day = it }

        when (kind) {
            QuickKind.EXPENSE -> {
                NoteField(note, { note = it }, "备注（可选）")
                Hint("支出先进开支池，等盘账时再归到具体用途。")
            }
            QuickKind.INCOME -> {
                NoteField(note, { note = it }, "备注，比如 12月工资")
                Hint("收入 ${formatMoney(state.snapshot?.prealloc?.balance ?: 0L)} 现可用于分配。")
            }
            QuickKind.BORROW -> {
                NoteField(creditor, { creditor = it }, "债主 / 平台")
                AmountField(totalDue, { totalDue = it }, "含息总应还")
                NoteField(note, { note = it }, "备注（可选）")
                Hint("借入不算收入，但它会让你欠得更多。")
            }
        }
    }
}

@Composable
fun PendingScreen(vm: AppViewModel, onClose: () -> Unit) {
    val state by vm.state.collectAsState()
    val snap = state.snapshot
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var day by remember { mutableLongStateOf(LocalDate.now().toEpochDay() + 7) }
    val cents = parseMoney(amount)

    OverlayPage(
        title = "待付",
        onClose = onClose,
        footer = {
            SubmitButton("记为待付", cents != null && cents > 0) {
                vm.addPending(cents ?: 0, day, note)
                amount = ""
                note = ""
            }
        },
    ) {
        Hint("待付是便签，不动任何余额。它只用来回答：最近有哪些钱是必须付的。")
        AmountField(amount, { amount = it }, "预计金额")
        NoteField(note, { note = it }, "是什么钱")
        DayField(day) { day = it }

        SectionLabel("已记的待付")
        val items = snap?.pendingAll.orEmpty()
        if (items.isEmpty()) {
            Hint("还没有待付。")
        }
        items.forEach { item ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        item.note.ifBlank { "待付" },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (item.done) MaterialTheme.colorScheme.outline else MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        "${dayText(item.expectedDay)}${if (item.done) " · 已处理" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(formatMoney(item.amount), style = MoneyStyle.merge(MaterialTheme.typography.bodyMedium))
                    if (!item.done) {
                        Text(
                            "付了",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { vm.settlePending(item.id) },
                        )
                    }
                    Text(
                        "删",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.clickable { vm.deletePending(item.id) },
                    )
                }
            }
        }
    }
}
