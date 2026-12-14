package com.byrios.balotaspa.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.ScannedTicket
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.calculateTicketPayoutForDraw
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.getCustomerDisplayName
import com.byrios.balotaspa.core.getEntriesForDraw
import com.byrios.balotaspa.core.getTicketSubtotalForDraw
import com.byrios.balotaspa.core.getWinningEntriesForDraw
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.core.normalizeTicketDrawEntries
import com.byrios.balotaspa.core.principalTotals
import com.byrios.balotaspa.core.sortDrawsByTime
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.LocalBacking
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebInput
import com.byrios.balotaspa.ui.pages.ticket.TicketModal
import com.byrios.balotaspa.ui.pages.winners.WinnersTicketQrScanner
import com.byrios.balotaspa.ui.webText
import com.composables.icons.lucide.R as LR

private class WinnersDrawGroup(
    val draw: Draw,
    val drawName: String,
    val tickets: List<Ticket>,
)

@Composable
fun WinnersPage() {
    val store = LocalStore.current
    val tickets = store.tickets
    val draws = store.draws
    val settings = store.settings
    val backing = LocalBacking.current

    var searchTerm by remember { mutableStateOf("") }
    var selectedTicket by remember { mutableStateOf<ScannedTicket?>(null) }
    var isQrScannerOpen by remember { mutableStateOf(false) }

    val winnersByDraw = remember(tickets, draws, settings, searchTerm) {
        val term = searchTerm.lowercase()
        val filtered = tickets
            .filter { (it.totalPrize ?: 0.0) > 0 }
            .filter {
                getCustomerDisplayName(it.customerName, it.sequenceNumber, it.id).lowercase().contains(term) ||
                    it.id.lowercase().contains(term)
            }
        val names = LinkedHashMap<String, String>()
        val grouped = LinkedHashMap<String, MutableList<Ticket>>()
        filtered.forEach { ticket ->
            ticket.drawIds.forEachIndexed { idx, drawId ->
                val draw = draws.find { it.id == drawId } ?: return@forEachIndexed
                if (!hasCompleteDrawResults(draw)) return@forEachIndexed
                val drawPrize = calculateTicketPayoutForDraw(ticket, draw, settings)
                if (drawPrize <= 0) return@forEachIndexed
                val name = ticket.drawNames.getOrNull(idx)?.takeIf { it.isNotEmpty() } ?: draw.name
                if (!grouped.containsKey(drawId)) {
                    names[drawId] = name
                    grouped[drawId] = mutableListOf()
                }
                val matchingGroup = normalizeTicketDrawEntries(ticket).filter { it.drawId == drawId }
                val winningEntries = getWinningEntriesForDraw(ticket, draw, settings)
                val ticketForDraw = ticket.copy(
                    drawIds = listOf(drawId),
                    drawNames = listOf(name),
                    drawEntries = matchingGroup,
                    entries = winningEntries.ifEmpty { getEntriesForDraw(ticket, drawId) },
                    total = getTicketSubtotalForDraw(ticket, drawId),
                    totalPrize = drawPrize,
                )
                grouped.getValue(drawId).add(ticketForDraw)
            }
        }
        val orderedDraws = sortDrawsByTime(grouped.keys.mapNotNull { id -> draws.find { it.id == id } })
        orderedDraws.map { draw ->
            WinnersDrawGroup(draw, names.getValue(draw.id), grouped.getValue(draw.id))
        }
    }

    val totalWinnersCount = remember(tickets) { tickets.count { (it.totalPrize ?: 0.0) > 0 } }
    val totalPrizesAmount = remember(backing) { backing?.principalTotals()?.prizes }
    val prizesByDraw = remember(backing, winnersByDraw) {
        val byDraw = backing?.groupBy { it.draw.id }
        winnersByDraw.associate { group ->
            val visibleIds = group.tickets.mapTo(hashSetOf()) { it.id }
            group.draw.id to byDraw?.get(group.draw.id)?.filter { it.ticket.id in visibleIds }?.principalTotals()?.prizes
        }
    }

    Box(Modifier.fillMaxSize().background(Brand.darkBg)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 96.dp),
        ) {
            // Summary header
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WinnersSummaryCard(
                    label = "GANADORES",
                    value = totalWinnersCount.toString(),
                    accent = Brand.primary,
                    labelColor = Color.White,
                    background = Brand.primary.copy(alpha = 0.10f),
                    border = Brand.primary.copy(alpha = 0.20f),
                    modifier = Modifier.weight(1f),
                )
                WinnersSummaryCard(
                    label = "PREMIOS RESPALDADOS",
                    value = totalPrizesAmount?.let { "$${formatCurrency(it)}" } ?: "—",
                    accent = Tw.emerald400,
                    labelColor = Tw.emerald400,
                    background = Tw.emerald500.copy(alpha = 0.10f),
                    border = Tw.emerald500.copy(alpha = 0.20f),
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(16.dp))

            // Search and ticket scan
            Row(
                Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WebInput(
                    value = searchTerm,
                    onValueChange = { searchTerm = it },
                    modifier = Modifier.weight(1f),
                    placeholder = "Buscar cliente o ticket...",
                    textStyle = webText(12.sp, FontWeight.Bold, Color.White),
                    background = Color.White.copy(alpha = 0.05f),
                    borderColor = Color.White.copy(alpha = 0.10f),
                    focusColor = Brand.primary.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(
                        start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp,
                    ),
                    placeholderColor = Tw.slate600,
                    leading = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            LIcon(LR.drawable.lucide_ic_search, size = 16.dp, tint = Tw.slate500)
                            Spacer(Modifier.width(4.dp))
                        }
                    },
                )
                val scanShape = RoundedCornerShape(12.dp)
                WebClickable(
                    modifier = Modifier
                        .fillMaxHeight()
                        .clip(scanShape)
                        .background(Brand.primary.copy(alpha = 0.10f))
                        .border(1.dp, Brand.primary.copy(alpha = 0.30f), scanShape),
                    onClick = { isQrScannerOpen = true },
                ) {
                    Row(
                        Modifier.align(Alignment.Center).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LIcon(LR.drawable.lucide_ic_scan_line, size = 16.dp, tint = Color.White)
                        Text("ESCANEAR", style = webText(12.sp, FontWeight.Black, Color.White))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))

            // Winners list
            if (winnersByDraw.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(32.dp)) {
                    winnersByDraw.forEach { group ->
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            Row(
                                Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    Modifier.weight(1f, fill = false),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Box(Modifier.size(8.dp).background(Brand.primary, CircleShape))
                                    Text(
                                        group.drawName.uppercase(),
                                        style = webText(10.sp, FontWeight.Black, Tw.slate400, 0.2.em),
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    (prizesByDraw[group.draw.id]?.let { "$${formatCurrency(it)}" } ?: "—") + " RESPALDADOS",
                                    style = webText(10.sp, FontWeight.Black, Tw.emerald400, Tracking.widest),
                                )
                            }
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                group.tickets.forEach { ticket ->
                                    WinnersTicketRow(ticket) { selectedTicket = ScannedTicket(ticket) }
                                }
                            }
                        }
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 80.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.size(80.dp).background(Color.White.copy(alpha = 0.05f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        LIcon(LR.drawable.lucide_ic_trophy, size = 40.dp, tint = Tw.slate700)
                    }
                    Spacer(Modifier.height(24.dp))
                    Text(
                        "NO HAY GANADORES",
                        style = webText(18.sp, FontWeight.Black, Color.White, Tracking.widest),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (searchTerm.isNotEmpty()) "No se encontraron ganadores que coincidan con tu búsqueda."
                        else "Aún no se han registrado tickets premiados para los sorteos actuales.",
                        style = webText(12.sp, FontWeight.Normal, Tw.slate500).copy(lineHeight = 12.sp * 1.625f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 200.dp),
                    )
                }
            }
        }

        selectedTicket?.let { sel ->
            TicketModal(
                ticket = sel.ticket,
                onClose = { selectedTicket = null },
                drawSnapshots = sel.drawSnapshots,
                useStoredPrizes = sel.useStoredPrizes ?: false,
            )
        }
        if (isQrScannerOpen) {
            WinnersTicketQrScanner(
                onClose = { isQrScannerOpen = false },
                onDecode = { raw -> selectedTicket = store.lookupScannedTicket(raw) },
            )
        }
    }
}

@Composable
private fun WinnersSummaryCard(
    label: String,
    value: String,
    accent: Color,
    labelColor: Color,
    background: Color,
    border: Color,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .clip(shape)
            .background(background)
            .border(1.dp, border, shape)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LIcon(LR.drawable.lucide_ic_trophy, size = 12.dp, tint = accent)
            Text(label, style = webText(7.sp, FontWeight.Black, labelColor, Tracking.widest))
        }
        Spacer(Modifier.height(4.dp))
        Text(
            value,
            style = webText(20.sp, FontWeight.Black, Color.White, Tracking.tight),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun WinnersTicketRow(ticket: Ticket, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    WebClickable(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brand.cardBg)
            .border(1.dp, Color.White.copy(alpha = 0.05f), shape),
        pressedScale = 0.98f,
        onClick = onClick,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                Modifier.weight(1f, fill = false),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.size(40.dp).background(Brand.primary.copy(alpha = 0.10f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    LIcon(LR.drawable.lucide_ic_ticket, size = 20.dp, tint = Brand.primary)
                }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "#" + (ticket.sequenceNumber?.toString() ?: ""),
                            style = webText(11.sp, FontWeight.Black, Color.White, Tracking.tight),
                        )
                        Text("ID: " + ticket.id.take(8), style = webText(9.sp, FontWeight.Bold, Tw.slate500))
                        Text(
                            ("V: " + (ticket.sellerId ?: "---")).uppercase(),
                            style = webText(9.sp, FontWeight.Bold, Color.White),
                        )
                    }
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        LIcon(LR.drawable.lucide_ic_user, size = 8.dp, tint = Tw.slate500)
                        Text(
                            getCustomerDisplayName(ticket.customerName, ticket.sequenceNumber, ticket.id).uppercase(),
                            style = webText(10.sp, FontWeight.Bold, Tw.slate300),
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("PREMIO", style = webText(7.sp, FontWeight.Black, Tw.slate500, Tracking.widest))
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "$" + formatCurrency(ticket.totalPrize ?: 0.0),
                        style = webText(12.sp, FontWeight.Black, Tw.emerald400),
                    )
                }
                LIcon(LR.drawable.lucide_ic_chevron_right, size = 14.dp, tint = Tw.slate600)
            }
        }
    }
}
