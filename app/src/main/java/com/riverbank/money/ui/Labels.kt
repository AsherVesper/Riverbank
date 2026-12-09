package com.riverbank.money.ui

import androidx.compose.runtime.Composable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.riverbank.money.core.EntryKind
import java.time.LocalDate
import java.time.format.DateTimeFormatter

fun kindLabel(kind: EntryKind): String = when (kind) {
    EntryKind.INCOME -> "收入"
    EntryKind.BORROW -> "借入"
    EntryKind.EXPENSE -> "支出"
    EntryKind.ALLOCATE -> "分配"
    EntryKind.TRANSFER -> "调拨"
    EntryKind.RECONCILE -> "盘账"
}

/** How an entry reads against cash: internal movements are deliberately unsigned. */
fun cashEffect(kind: EntryKind, amount: Long): Long = when (kind) {
    EntryKind.INCOME, EntryKind.BORROW -> amount
    EntryKind.EXPENSE -> -amount
    else -> 0L
}

private val dayLabel = DateTimeFormatter.ofPattern("M月d日")

fun dayText(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dayLabel)

@Composable
fun WindowChips(options: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        options.forEach { days ->
            val label = if (days >= 180) "半年" else "${days}天"
            val active = days == selected
            Surface(
                color = if (active) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                contentColor = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                shape = MaterialTheme.shapes.small,
                border = if (active) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier
                        .clickable { onSelect(days) }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

enum class QuickKind { EXPENSE, INCOME, BORROW }
