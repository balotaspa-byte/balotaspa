package com.byrios.balotaspa.ui.pages.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.formatPlayNumberForDisplay
import com.byrios.balotaspa.core.getPlayTypeAbbreviation
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.pages.reports.RptColor
import com.byrios.balotaspa.ui.pages.reports.reportPieces
import com.byrios.balotaspa.ui.webText
import com.composables.icons.lucide.R as LR

/** Port of StatsCombinationsSection.tsx (grid-cols-3). */
@Composable
internal fun StatsCombinationsSection(
    combinations: List<StatsCombination>,
    onSelect: (StatsCombination) -> Unit,
) {
    if (combinations.isEmpty()) return
    Column(Modifier.fillMaxWidth().padding(top = 24.dp).padding(horizontal = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LIcon(LR.drawable.lucide_ic_layers, size = 12.dp, tint = Brand.primary)
            Spacer(Modifier.width(8.dp))
            Text(
                "COMBINACIONES VENDIDAS",
                style = webText(TwSize.x10, FontWeight.Black, Tw.slate500, 0.15.em),
            )
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            combinations.chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { combo ->
                        StatsCombinationButton(combo, Modifier.weight(1f)) { onSelect(combo) }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun StatsCombinationButton(combo: StatsCombination, modifier: Modifier, onClick: () -> Unit) {
    val isWinningPale = combo.type == GameType.PALE && (combo.prize ?: 0.0) > 0
    val shape = RoundedCornerShape(8.dp)
    Box(modifier.then(if (isWinningPale) Modifier.zIndex(1f) else Modifier)) {
        WebClickable(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (isWinningPale) {
                        Modifier.drawBehind {
                            val ring = 2.dp.toPx()
                            drawRoundRect(
                                color = RptColor.yellow300.copy(alpha = 0.8f),
                                topLeft = Offset(-ring / 2, -ring / 2),
                                size = Size(size.width + ring, size.height + ring),
                                cornerRadius = CornerRadius(8.dp.toPx() + ring / 2),
                                style = Stroke(ring),
                            )
                        }
                    } else Modifier,
                )
                .clip(shape)
                .background(if (isWinningPale) RptColor.emerald600.copy(alpha = 0.95f) else Color.White.copy(alpha = 0.05f))
                .border(
                    if (isWinningPale) 2.dp else 1.dp,
                    if (isWinningPale) Color.White else Color.White.copy(alpha = 0.05f),
                    shape,
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            pressedScale = 1f,
            onClick = onClick,
        ) {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "${formatPlayNumberForDisplay(combo.number, combo.type)} ${getPlayTypeAbbreviation(combo.type)}",
                    style = webText(TwSize.x10, FontWeight.Black, Color.White).copy(lineHeight = 12.5.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (combo.type == GameType.PALE) {
                        "$${formatCurrency(combo.amount)}"
                    } else {
                        "${reportPieces(combo.quantity)} pz · $${formatCurrency(combo.amount)}"
                    },
                    style = webText(TwSize.x9, FontWeight.Black, Color.White).copy(lineHeight = 11.25.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (isWinningPale) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 4.dp, y = (-4).dp)
                    .clip(RoundedCornerShape(50))
                    .background(RptColor.yellow300)
                    .border(1.dp, Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                Text("PREMIO", style = webText(7.sp, FontWeight.Black, Color.Black).copy(lineHeight = 7.sp))
            }
        }
    }
}
