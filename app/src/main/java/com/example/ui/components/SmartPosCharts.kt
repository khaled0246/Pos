package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.i18n.LocalStrings
import com.example.core.i18n.formatEgp
import com.example.ui.theme.AmberSecondary
import com.example.ui.theme.EmeraldPrimary
import kotlin.math.max

data class ChartPoint(
    val label: String,
    val sales: Double,
    val profit: Double
)

@Composable
fun SalesProfitBarChart(
    points: List<ChartPoint>,
    modifier: Modifier = Modifier
) {
    val strings = LocalStrings.current
    var selectedIndex by remember(points) { mutableStateOf(points.lastIndex.coerceAtLeast(0)) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val profitColor = AmberSecondary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (points.isEmpty() || points.all { it.sales == 0.0 && it.profit == 0.0 }) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = strings.noDataYet,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return
        }

        val active = points.getOrNull(selectedIndex)
        if (active != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = active.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LegendDotText(primaryColor, "${strings.todaySales}: ${formatEgp(active.sales, strings.isArabic)}")
                    LegendDotText(profitColor, "${strings.netProfit}: ${formatEgp(active.profit, strings.isArabic)}")
                }
            }
        }

        val maxVal = max(1.0, points.maxOf { max(it.sales, it.profit) })

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .pointerInput(points) {
                    detectTapGestures { offset ->
                        if (points.isNotEmpty()) {
                            val slotW = size.width.toFloat() / points.size
                            selectedIndex = (offset.x / slotW).toInt().coerceIn(0, points.lastIndex)
                        }
                    }
                }
        ) {
            val h = size.height
            val w = size.width
            // Horizontal gridlines
            for (i in 0..3) {
                val y = h * (i / 3f)
                drawLine(
                    color = gridColor,
                    start = Offset(0f, y),
                    end = Offset(w, y),
                    strokeWidth = 1.5f
                )
            }

            val slotWidth = w / points.size
            val barWidth = (slotWidth * 0.28f).coerceAtLeast(8f)

            points.forEachIndexed { idx, pt ->
                val centerX = slotWidth * idx + slotWidth / 2f
                val isSelected = idx == selectedIndex

                val salesH = ((pt.sales / maxVal).toFloat() * (h - 14f)).coerceAtLeast(4f)
                val profitH = ((pt.profit.coerceAtLeast(0.0) / maxVal).toFloat() * (h - 14f)).coerceAtLeast(4f)

                drawRoundRect(
                    color = if (isSelected) primaryColor else primaryColor.copy(alpha = 0.65f),
                    topLeft = Offset(centerX - barWidth - 2f, h - salesH),
                    size = Size(barWidth, salesH),
                    cornerRadius = CornerRadius(6f, 6f)
                )
                drawRoundRect(
                    color = if (isSelected) profitColor else profitColor.copy(alpha = 0.65f),
                    topLeft = Offset(centerX + 2f, h - profitH),
                    size = Size(barWidth, profitH),
                    cornerRadius = CornerRadius(6f, 6f)
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            points.forEachIndexed { idx, pt ->
                Text(
                    text = pt.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (idx == selectedIndex) FontWeight.Bold else FontWeight.Normal,
                    color = if (idx == selectedIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LegendDotText(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(modifier = Modifier.size(8.dp)) {
            drawCircle(color = color)
        }
        Text(text, style = MaterialTheme.typography.labelSmall)
    }
}
