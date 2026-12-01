package com.byrios.balotaspa.ui.pages.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.getWinningPosition
import com.byrios.balotaspa.ui.pages.sales.TicketsForNumberModal

/** Port of StatsNumberGrid.tsx (10x10 grid, max-w-[310px]). */
@Composable
internal fun StatsNumberGrid(
    drawId: String,
    salesByNumber: Map<String, Double>,
    results: List<String>?,
    userId: String? = null,
) {
    var selectedNumber by remember { mutableStateOf<String?>(null) }
    val maxAmount = salesByNumber.values.maxOrNull() ?: 0.0
    val shape = RoundedCornerShape(8.dp)

    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier
                .widthIn(max = 310.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(Color.Black.copy(alpha = 0.20f))
                .border(1.dp, Color.White.copy(alpha = 0.05f), shape)
                .padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (row in 0 until 10) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (column in 0 until 10) {
                        val num = (row * 10 + column).toString().padStart(2, '0')
                        val amount = salesByNumber[num] ?: 0.0
                        val resultIndex = results?.indexOf(num) ?: -1
                        StatsGridCell(
                            number = num,
                            amount = amount,
                            isWinner = resultIndex >= 0,
                            position = if (resultIndex >= 0) getWinningPosition(resultIndex) else null,
                            maxAmount = maxAmount,
                            onClick = { if ((salesByNumber[num] ?: 0.0) > 0) selectedNumber = num },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }

    selectedNumber?.let { number ->
        TicketsForNumberModal(drawId = drawId, number = number, userId = userId, onClose = { selectedNumber = null })
    }
}
