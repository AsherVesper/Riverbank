package com.riverbank.money.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.material3.MaterialTheme

/**
 * Debt over time. No axes, no gridlines, no gradient fill — the only thing worth reading is the
 * direction of the line.
 */
@Composable
fun DebtSparkline(points: List<Long>, modifier: Modifier = Modifier) {
    if (points.size < 2) return
    val stroke = 2.dp
    val lineColor = MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.fillMaxWidth().height(64.dp)) {
        val max = points.maxOrNull()?.takeIf { it > 0 } ?: return@Canvas
        val min = 0L
        val stepX = size.width / (points.size - 1)
        val path = Path()
        points.forEachIndexed { index, value ->
            val x = stepX * index
            val y = size.height - ((value - min).toFloat() / (max - min)) * size.height * 0.92f - size.height * 0.04f
            if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color = lineColor, style = Stroke(width = stroke.toPx()))
        val last = points.last()
        drawCircle(
            color = lineColor,
            radius = 3.dp.toPx(),
            center = Offset(
                size.width,
                size.height - (last.toFloat() / max) * size.height * 0.92f - size.height * 0.04f,
            ),
        )
    }
}

@Composable
fun ThinProgress(fraction: Float, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.outlineVariant
    val fillColor = if (fraction >= 1f) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Canvas(modifier = modifier.fillMaxWidth().height(2.dp)) {
        drawRoundRect(color = track, cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx(), 1.dp.toPx()))
        if (fraction > 0f) {
            drawRoundRect(
                color = fillColor,
                size = androidx.compose.ui.geometry.Size(size.width * fraction, size.height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.dp.toPx(), 1.dp.toPx()),
            )
        }
    }
}
