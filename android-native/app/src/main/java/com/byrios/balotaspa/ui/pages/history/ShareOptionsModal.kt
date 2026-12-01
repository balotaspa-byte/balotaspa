package com.byrios.balotaspa.ui.pages.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.calculateEntryPrize
import com.byrios.balotaspa.core.getEntriesForDraw
import com.byrios.balotaspa.core.getTicketSubtotalForDraw
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.core.normalizeTicketDrawEntries
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebModal
import com.byrios.balotaspa.ui.noRippleClick
import com.byrios.balotaspa.ui.webText
import com.composables.icons.lucide.R as LR

/** Port of the ShareOptionsModal declared in HistoryPage.tsx. */
@Composable
internal fun ShareOptionsModal(ticket: Ticket, onClose: () -> Unit, onSelect: (Ticket) -> Unit) {
    val store = LocalStore.current
    var selectDraw by remember { mutableStateOf(false) }

    fun handleShareIndividual(index: Int) {
        val drawId = ticket.drawIds[index]
        val drawName = ticket.drawNames.getOrElse(index) { "" }
        val draw = store.draws.firstOrNull { it.id == drawId }
        val settings = store.settings
        val drawEntries = normalizeTicketDrawEntries(ticket).filter { it.drawId == drawId }
        val totalPrize = drawEntries.sumOf { group ->
            group.entries.sumOf { entry ->
                if (draw != null && hasCompleteDrawResults(draw)) {
                    calculateEntryPrize(entry, draw, settings).prize
                } else {
                    entry.prize ?: 0.0
                }
            }
        }
        onSelect(
            ticket.copy(
                drawIds = listOf(drawId),
                drawNames = listOf(drawName),
                drawEntries = drawEntries,
                entries = getEntriesForDraw(ticket, drawId),
                total = getTicketSubtotalForDraw(ticket, drawId),
                totalPrize = totalPrize,
            ),
        )
    }

    WebModal(
        onDismiss = onClose,
        dismissOnScrim = false,
        bottom = false,
        maxWidth = 320.dp,
        panelColor = Brand.cardBg,
        shape = RoundedCornerShape(32.dp),
        scrim = Color.Black.copy(alpha = 0.90f),
    ) {
        Column(Modifier.padding(24.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "OPCIONES DE COMPARTIDO",
                    style = webText(14.sp, FontWeight.Black, Color.White, Tracking.widest),
                    modifier = Modifier.weight(1f),
                )
                Box(Modifier.noRippleClick(onClick = onClose)) {
                    LIcon(LR.drawable.lucide_ic_x, size = 20.dp, tint = Tw.slate500)
                }
            }

            if (!selectDraw) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShareOptionButton(
                        text = "Compartir Ticket Completo",
                        icon = LR.drawable.lucide_ic_layers,
                        background = Color.White,
                        contentColor = Tw.violet950,
                        shadow = 10.dp,
                        onClick = { onSelect(ticket) },
                    )
                    ShareOptionButton(
                        text = "Compartir por Sorteo",
                        icon = LR.drawable.lucide_ic_share_2,
                        background = Color.White.copy(alpha = 0.05f),
                        contentColor = Tw.slate300,
                        onClick = { selectDraw = true },
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "SELECCIONE UN SORTEO:",
                        style = webText(10.sp, FontWeight.Bold, Tw.slate500, Tracking.widest),
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    Column(
                        Modifier
                            .heightIn(max = 200.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(end = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ticket.drawNames.forEachIndexed { index, name ->
                            WebClickable(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                                    .padding(16.dp),
                                enabled = index < ticket.drawIds.size,
                                pressedScale = 1f,
                                onClick = { handleShareIndividual(index) },
                            ) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text(name, style = webText(12.sp, FontWeight.Bold, Color.White), modifier = Modifier.weight(1f))
                                    Box(
                                        Modifier
                                            .size(20.dp)
                                            .border(1.dp, Color.White.copy(alpha = 0.10f), CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        LIcon(LR.drawable.lucide_ic_check, size = 10.dp, tint = Color.White)
                                    }
                                }
                            }
                        }
                    }
                    Text(
                        "VOLVER",
                        style = webText(10.sp, FontWeight.Black, Tw.slate500, Tracking.widest),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp)
                            .noRippleClick { selectDraw = false }
                            .padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareOptionButton(
    text: String,
    icon: Int,
    background: Color,
    contentColor: Color,
    shadow: Dp = 0.dp,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    WebClickable(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(shadow, shape, spotColor = Brand.primary.copy(alpha = 0.2f))
            .clip(shape)
            .background(background)
            .padding(vertical = 16.dp),
        onClick = onClick,
    ) {
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            LIcon(icon, size = 16.dp, tint = contentColor)
            Spacer(Modifier.width(8.dp))
            Text(text.uppercase(), style = webText(11.sp, FontWeight.Black, contentColor, Tracking.widest), maxLines = 1)
        }
    }
}
