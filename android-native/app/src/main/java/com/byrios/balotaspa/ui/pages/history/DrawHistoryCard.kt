package com.byrios.balotaspa.ui.pages.history

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.DrawStatus
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.getDrawStatus
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.webText
import com.composables.icons.lucide.R as LR

/** Extra Tailwind colors used by the history screens. */
internal object HistoryColors {
    val red700 = Color(0xFFB91C1C)
    val red800 = Color(0xFF991B1B)
    val red900 = Color(0xFF7F1D1D)
    val red950 = Color(0xFF450A0A)
    val yellow100 = Color(0xFFFEF9C3)
    val yellow200 = Color(0xFFFEF08A)
    val yellow300 = Color(0xFFFDE047)
    val amber100 = Color(0xFFFEF3C7)
    val amber200 = Color(0xFFFDE68A)
    val slate950 = Color(0xFF020617)
}

/** Web DrawHistoryItem: the draw plus the filtered tickets and totals of the viewed user. */
internal data class HistoryDrawItem(
    val draw: Draw,
    val status: DrawStatus,
    val totalSold: Double,
    val totalPrizes: Double,
    val tickets: List<Ticket>,
)

@Composable
internal fun DrawHistoryCard(
    item: HistoryDrawItem,
    isExpanded: Boolean,
    onToggle: () -> Unit,
    onShare: (Ticket) -> Unit,
    readOnly: Boolean,
    modifier: Modifier = Modifier,
) {
    val draw = item.draw
    val hasResults = hasCompleteDrawResults(draw)
    val prizesExceedSales = hasResults && item.totalPrizes > item.totalSold
    val shape = RoundedCornerShape(19.2.dp)
    val borderColor = when {
        prizesExceedSales -> Tw.red400
        isExpanded -> Brand.primary.copy(alpha = 0.30f)
        else -> Brand.buttonDark
    }
    val rotation by animateFloatAsState(if (isExpanded) 180f else 0f, label = "historyChevron")

    Column(
        modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .then(if (prizesExceedSales) Modifier.shadow(10.dp, shape, spotColor = HistoryColors.red950.copy(alpha = 0.4f)) else Modifier)
            .clip(shape)
            .background(if (prizesExceedSales) HistoryColors.red700 else Brand.cardBg)
            .border(1.dp, borderColor, shape),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                LIcon(
                    LR.drawable.lucide_ic_chevron_down,
                    modifier = Modifier.rotate(rotation),
                    size = 16.dp,
                    tint = if (prizesExceedSales) Color.White else Tw.slate500,
                )
                Spacer(Modifier.width(4.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            draw.name,
                            style = webText(13.sp, FontWeight.Black, Color.White, Tracking.tight).copy(lineHeight = 15.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (getDrawStatus(draw) == DrawStatus.CLOSED) {
                            Spacer(Modifier.width(8.dp))
                            LIcon(LR.drawable.lucide_ic_lock, size = 9.dp, tint = Tw.slate600)
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            formatAMPM(draw.drawTime).uppercase(),
                            style = webText(10.sp, FontWeight.Bold, if (prizesExceedSales) Color.White else Tw.slate400, Tracking.wide),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Row(
                        Modifier
                            .padding(top = 4.dp)
                            .heightIn(min = 13.5.dp)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        draw.results.orEmpty().forEach { result ->
                            val long = result.length > 6
                            Box(
                                Modifier
                                    .defaultMinSize(minWidth = if (long) 58.dp else 24.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Color.White)
                                    .border(1.dp, Color.White, RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    result,
                                    style = webText(if (long) 7.sp else 8.sp, FontWeight.Black, Tw.slate900),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }
            }

            Row(
                Modifier
                    .padding(start = 4.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Brand.darkBg)
                    .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("V $${formatCurrency(item.totalSold)}", style = webText(9.sp, FontWeight.Black, Color.White), maxLines = 1, softWrap = false)
                if (hasResults && item.totalPrizes > 0) {
                    Text(
                        "P $${formatCurrency(item.totalPrizes)}",
                        style = webText(9.sp, FontWeight.Black, HistoryColors.slate950).copy(lineHeight = 9.sp),
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(HistoryColors.yellow300)
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(tween(300)) + fadeIn(tween(300)),
            exit = shrinkVertically(tween(300)) + fadeOut(tween(300)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.20f))
                    .padding(start = 10.dp, end = 10.dp, top = 8.dp, bottom = 12.dp),
            ) {
                DrawHistoryDetail(drawId = draw.id, tickets = item.tickets, onShare = onShare, readOnly = readOnly)
            }
        }
    }
}
