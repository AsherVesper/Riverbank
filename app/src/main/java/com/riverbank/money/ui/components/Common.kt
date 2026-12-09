package com.riverbank.money.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.TweenSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.riverbank.money.core.formatMoney
import com.riverbank.money.ui.theme.MoneyStyle
import com.riverbank.money.ui.theme.ScreenMargin
import com.riverbank.money.ui.theme.TightGap
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.outline,
        modifier = modifier,
    )
}

@Composable
fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

/**
 * Amounts tween when they change. This is the app's confirmation language: you watch the number
 * move, so you believe the entry landed. Interpolation happens in Double so cent-level precision
 * survives figures as large as a mortgage.
 */
@Composable
fun AnimatedMoney(
    cents: Long,
    style: TextStyle,
    color: Color = MaterialTheme.colorScheme.onBackground,
    prefix: String = "",
    modifier: Modifier = Modifier,
) {
    var from by remember { mutableLongStateOf(cents) }
    val fraction = remember { Animatable(1f) }
    LaunchedEffect(cents) {
        if (cents != from) {
            fraction.snapTo(0f)
            fraction.animateTo(1f, TweenSpec(420, easing = FastOutSlowInEasing))
            from = cents
        }
    }
    val shown = if (fraction.value >= 1f) cents else from + ((cents - from) * fraction.value).toLong()
    Text(
        text = prefix + formatMoney(shown),
        style = style.merge(MoneyStyle),
        color = color,
        modifier = modifier,
    )
}

@Composable
fun EmptyBlock(title: String, body: String? = null, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        body?.let { Hint(it) }
    }
}

@Composable
fun AmountField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { next -> if (next.all { it.isDigit() || it == '.' }) onValueChange(next) },
        label = { Text(label) },
        singleLine = true,
        prefix = { Text("¥", color = MaterialTheme.colorScheme.outline) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = MoneyStyle,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
fun NoteField(value: String, onValueChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        shape = MaterialTheme.shapes.small,
        modifier = modifier.fillMaxWidth(),
    )
}

private val dayFormatter = DateTimeFormatter.ofPattern("M月d日")

/** Not a calendar dialog: nudging one day left or right covers nearly every correction. */
@Composable
fun DayField(day: Long, modifier: Modifier = Modifier, onChange: (Long) -> Unit) {
    val date = LocalDate.ofEpochDay(day)
    val today = LocalDate.now()
    val label = when (day) {
        today.toEpochDay() -> "今天 ${date.format(dayFormatter)}"
        today.minusDays(1).toEpochDay() -> "昨天 ${date.format(dayFormatter)}"
        else -> date.format(dayFormatter)
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        SectionLabel("日期")
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onChange(day - 1) }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.KeyboardArrowLeft, contentDescription = "前一天")
            }
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onBackground)
            IconButton(onClick = { onChange(day + 1) }, modifier = Modifier.size(34.dp)) {
                Icon(Icons.Default.KeyboardArrowRight, contentDescription = "后一天")
            }
        }
    }
}

@Composable
fun SheetHeader(title: String, onClose: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenMargin, vertical = TightGap),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        IconButton(onClick = onClose) {
            Icon(Icons.Default.Close, contentDescription = "关闭")
        }
    }
}

@Composable
fun GhostButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}
