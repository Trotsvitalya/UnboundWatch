package io.github.trotsvitalya.unboundwatch

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal data class ChartLabel(val title: String, val detail: String)

@Composable
internal fun ChartTooltip(
    label: ChartLabel,
    x: Float,
    y: Float,
    modifier: Modifier = Modifier,
    accent: Color? = null,
) {
    Layout(
        modifier = modifier.fillMaxSize(),
        content = {
            Surface(
                color =
                    if (accent == null) MaterialTheme.colorScheme.inverseSurface
                    else MaterialTheme.colorScheme.secondaryContainer,
                contentColor =
                    if (accent == null) MaterialTheme.colorScheme.inverseOnSurface
                    else MaterialTheme.colorScheme.onSecondaryContainer,
                border = accent?.let { BorderStroke(1.dp, it) },
                shape = RoundedCornerShape(8.dp),
                shadowElevation = 2.dp,
            ) {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text(label.title, style = MaterialTheme.typography.labelMedium)
                    Text(label.detail, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val bubble = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
        val gap = 9.dp.roundToPx()
        val anchorX = (width * x).roundToInt()
        val anchorY = (height * y).roundToInt()
        val left = (anchorX - bubble.width / 2).coerceIn(0, width - bubble.width)
        val above = anchorY - gap - bubble.height
        val top = (if (above >= 0) above else anchorY + gap).coerceIn(0, height - bubble.height)
        layout(width, height) { bubble.place(left, top) }
    }
}
