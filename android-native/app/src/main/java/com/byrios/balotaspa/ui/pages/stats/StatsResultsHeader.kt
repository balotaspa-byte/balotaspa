package com.byrios.balotaspa.ui.pages.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.getPrizePositionLabel
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.webText

/** Port of StatsResultsHeader.tsx (grid-cols-3, max-w-[360px]). */
@Composable
internal fun StatsResultsHeader(results: List<String>?) {
    if (results.isNullOrEmpty()) return
    Box(Modifier.fillMaxWidth().padding(bottom = 8.dp), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 360.dp).fillMaxWidth().padding(horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            results.withIndex().chunked(3).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.forEach { (index, result) ->
                        val (bg, border, text) = when (index) {
                            0 -> Triple(Tw.yellow400.copy(alpha = 0.10f), Tw.yellow400.copy(alpha = 0.30f), Color(0xFFFDE047))
                            1 -> Triple(Tw.blue500.copy(alpha = 0.10f), Tw.blue400.copy(alpha = 0.30f), Tw.blue300)
                            2 -> Triple(Tw.orange500.copy(alpha = 0.10f), Tw.orange400.copy(alpha = 0.30f), Tw.orange300)
                            else -> Triple(Tw.emerald500.copy(alpha = 0.10f), Tw.emerald400.copy(alpha = 0.30f), Tw.emerald300)
                        }
                        val shape = RoundedCornerShape(6.dp)
                        Column(
                            Modifier
                                .weight(1f)
                                .clip(shape)
                                .background(bg)
                                .border(1.dp, border, shape)
                                .padding(6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                getPrizePositionLabel(index).uppercase(),
                                style = webText(7.sp, FontWeight.Black, text, Tracking.wide),
                            )
                            val size = if (result.length > 6) TwSize.x9 else TwSize.sm
                            Text(
                                result.ifEmpty { "--" },
                                style = webText(size, FontWeight.Black, Color.White, Tracking.tight).copy(lineHeight = size),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}
