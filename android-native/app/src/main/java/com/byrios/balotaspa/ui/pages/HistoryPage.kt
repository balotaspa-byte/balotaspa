package com.byrios.balotaspa.ui.pages

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.DrawStatus
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.calculateTicketPayoutForDraw
import com.byrios.balotaspa.core.calculateTicketSalesForDraw
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.getCustomerDisplayName
import com.byrios.balotaspa.core.getDrawStatus
import com.byrios.balotaspa.core.getNearestOpenDrawId
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.core.rememberMinuteTick
import com.byrios.balotaspa.core.sortDrawsByActivity
import com.byrios.balotaspa.core.toFixed2
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.SelectOption
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.WebPullToRefresh
import com.byrios.balotaspa.ui.WebSelect
import com.byrios.balotaspa.ui.pages.history.DrawHistoryCard
import com.byrios.balotaspa.ui.pages.history.HistoryDrawItem
import com.byrios.balotaspa.ui.pages.history.ShareOptionsModal
import com.byrios.balotaspa.ui.pages.ticket.TicketModal
import com.byrios.balotaspa.ui.webText
import java.text.Collator
import java.util.Locale
import com.composables.icons.lucide.R as LR

private data class HistoryTotalCard(val label: String, val value: Double, val color: Color)

/** Port of src/components/History/HistoryPage.tsx. */
@Composable
fun HistoryPage() {
    val store = LocalStore.current
    val clockTick = rememberMinuteTick(store.resumeTick)
    val allTickets = store.tickets
    val draws = store.draws
    val settings = store.settings
    val currentUser = store.currentUser
    val users = store.users
    val isTicketsRefreshing = store.isTicketsRefreshing
    val isCEO = currentUser?.role == UserRole.CEO

    var viewUserId by remember { mutableStateOf<String?>(null) }
    val isReadOnly = viewUserId != null && viewUserId != currentUser?.id
    val viewedUserId = if (isReadOnly) viewUserId else currentUser?.id
    val tickets = remember(allTickets, viewedUserId) { allTickets.filter { it.userId == viewedUserId } }
    val viewedTotals = remember(tickets) {
        val sales = tickets.sumOf { it.total }
        val commission = toFixed2(tickets.sumOf { it.commission })
        val prizes = tickets.sumOf { it.totalPrize ?: 0.0 }
        listOf(sales, commission, prizes, toFixed2(sales - commission - prizes))
    }
    var expandedDrawId by remember { mutableStateOf<String?>(null) }
    var previewTicket by remember { mutableStateOf<Ticket?>(null) }
    var shareOptionsTicket by remember { mutableStateOf<Ticket?>(null) }
    var cachedDrawHistory by remember { mutableStateOf<List<HistoryDrawItem>>(emptyList()) }

    fun handleShareClick(ticket: Ticket) {
        if (ticket.drawIds.size > 1) shareOptionsTicket = ticket else previewTicket = ticket
    }

    val sortedTicketsByDraw = remember(tickets) {
        val grouped = LinkedHashMap<String, MutableList<Ticket>>()
        tickets.forEach { ticket ->
            ticket.drawIds.forEach { drawId -> grouped.getOrPut(drawId) { mutableListOf() }.add(ticket) }
        }
        val collator = Collator.getInstance(Locale.forLanguageTag("es")).apply { strength = Collator.PRIMARY }
        grouped.mapValues { (_, drawTickets) ->
            val names = drawTickets.associateWith { getCustomerDisplayName(it.customerName, it.sequenceNumber, it.id) }
            drawTickets.sortedWith { a, b ->
                val customerA = names.getValue(a)
                val customerB = names.getValue(b)
                if (customerA != customerB) {
                    val compared = collator.compare(customerA, customerB)
                    if (compared != 0) return@sortedWith compared
                }
                b.timestamp.compareTo(a.timestamp)
            }
        }
    }

    val drawHistoryFresh = remember(draws, sortedTicketsByDraw, clockTick, settings) {
        val grouped = draws.mapNotNull { draw ->
            val drawTickets = sortedTicketsByDraw[draw.id].orEmpty()
            if (drawTickets.isEmpty()) return@mapNotNull null
            val totalSold = drawTickets.sumOf { calculateTicketSalesForDraw(it, draw.id) }
            val totalPrizes = if (hasCompleteDrawResults(draw)) {
                drawTickets.sumOf { calculateTicketPayoutForDraw(it, draw, settings) }
            } else {
                0.0
            }
            if (totalSold <= 0) return@mapNotNull null
            HistoryDrawItem(
                draw = draw,
                status = if (getDrawStatus(draw) == DrawStatus.CLOSED) DrawStatus.CLOSED else DrawStatus.OPEN,
                totalSold = totalSold,
                totalPrizes = totalPrizes,
                tickets = drawTickets,
            )
        }

        val itemsById = grouped.associateBy { it.draw.id }
        val ordered = sortDrawsByActivity(
            grouped.map { it.draw },
            nearestOpenId = getNearestOpenDrawId(draws.filter { it.isActive }),
        ).mapNotNull { itemsById[it.id] }

        val lastActivity = grouped.associate { item -> item.draw.id to (item.tickets.maxOfOrNull { it.timestamp } ?: 0L).coerceAtLeast(0L) }
        val byRecent = grouped.sortedByDescending { lastActivity[it.draw.id] ?: 0L }
        val latestTicket = byRecent.firstOrNull()?.tickets?.fold<Ticket, Ticket?>(null) { best, ticket ->
            if (best == null || ticket.timestamp > best.timestamp) ticket else best
        }
        val latestIds = latestTicket?.drawIds.orEmpty().toSet()
        val pinned = byRecent.filter { latestIds.contains(it.draw.id) }.toMutableList()
        byRecent.forEach { item -> if (pinned.size < 2 && !pinned.contains(item)) pinned.add(item) }
        val pinnedIds = pinned.map { it.draw.id }.toSet()
        pinned + ordered.filter { !pinnedIds.contains(it.draw.id) }
    }

    LaunchedEffect(drawHistoryFresh) {
        if (drawHistoryFresh.isNotEmpty()) cachedDrawHistory = drawHistoryFresh
    }

    val drawHistoryStable = when {
        drawHistoryFresh.isNotEmpty() -> drawHistoryFresh
        isTicketsRefreshing && cachedDrawHistory.isNotEmpty() -> cachedDrawHistory
        else -> drawHistoryFresh
    }

    LaunchedEffect(expandedDrawId, drawHistoryStable) {
        val expanded = expandedDrawId
        if (expanded != null && drawHistoryStable.none { it.draw.id == expanded }) expandedDrawId = null
    }

    Box(Modifier.fillMaxSize().background(Brand.darkBg)) {
        WebPullToRefresh(onRefresh = { store.refresh() }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 96.dp),
            ) {
                if (isCEO) {
                    item(key = "history-user-select") {
                        Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val options = buildList {
                                add(SelectOption("", "Mis ventas"))
                                users.filter { it.id != currentUser?.id }
                                    .forEach { add(SelectOption(it.id, "${it.name} (@${it.username})")) }
                            }
                            WebSelect(
                                value = if (isReadOnly) viewUserId.orEmpty() else "",
                                options = options,
                                onSelect = { value -> viewUserId = value.ifEmpty { null } },
                                modifier = Modifier.fillMaxWidth(),
                                textStyle = webText(12.sp, FontWeight.Bold, Color.White),
                                background = Brand.cardBg,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                            )
                            if (isReadOnly) {
                                val (sales, commission, prizes, utility) = viewedTotals
                                val cards = listOf(
                                    HistoryTotalCard("Ventas", sales, Color.White),
                                    HistoryTotalCard("Comisión", commission, Tw.orange400),
                                    HistoryTotalCard("Premios", prizes, Tw.red500),
                                    HistoryTotalCard("Utilidad", utility, if (utility < 0) Tw.red500 else Brand.profit),
                                )
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    cards.forEach { card ->
                                        Column(
                                            Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Brand.cardBg)
                                                .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                                                .padding(8.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                card.label.uppercase(),
                                                style = webText(8.sp, FontWeight.Bold, Tw.slate500, Tracking.widest),
                                                maxLines = 1,
                                                textAlign = TextAlign.Center,
                                            )
                                            Text(
                                                "$${formatCurrency(card.value)}",
                                                style = webText(12.sp, FontWeight.Black, card.color).copy(lineHeight = 15.sp),
                                                textAlign = TextAlign.Center,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "history-spacer") { Spacer(Modifier.height(8.dp)) }

                if (drawHistoryStable.isNotEmpty()) {
                    items(drawHistoryStable, key = { it.draw.id }) { item ->
                        DrawHistoryCard(
                            item = item,
                            isExpanded = expandedDrawId == item.draw.id,
                            onToggle = { expandedDrawId = if (expandedDrawId == item.draw.id) null else item.draw.id },
                            onShare = { handleShareClick(it) },
                            readOnly = isReadOnly,
                            modifier = Modifier.animateItem().padding(bottom = 2.dp),
                        )
                    }
                } else {
                    item(key = "history-empty") {
                        if (isTicketsRefreshing) {
                            HistoryLoadingState()
                        } else {
                            HistoryEmptyState()
                        }
                    }
                }
            }
        }

        shareOptionsTicket?.let { ticket ->
            ShareOptionsModal(
                ticket = ticket,
                onClose = { shareOptionsTicket = null },
                onSelect = { selected ->
                    previewTicket = selected
                    shareOptionsTicket = null
                },
            )
        }

        previewTicket?.let { ticket ->
            TicketModal(ticket = ticket, onClose = { previewTicket = null })
        }
    }
}

@Composable
private fun HistoryLoadingState() {
    val transition = rememberInfiniteTransition(label = "historyLoader")
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing), RepeatMode.Restart),
        label = "historyLoaderRotation",
    )
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp).alpha(0.6f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LIcon(LR.drawable.lucide_ic_loader_circle, modifier = Modifier.rotate(rotation), size = 24.dp, tint = Brand.primary)
        Spacer(Modifier.height(12.dp))
        Text("CARGANDO HISTORIAL...", style = webText(10.sp, FontWeight.Black, Color.White, Tracking.widest))
    }
}

@Composable
private fun HistoryEmptyState() {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp).alpha(0.4f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.05f)),
            contentAlignment = Alignment.Center,
        ) {
            LIcon(LR.drawable.lucide_ic_chart_column, size = 24.dp, tint = Color.White)
        }
        Spacer(Modifier.height(12.dp))
        Text("NO HAY VENTAS REGISTRADAS", style = webText(10.sp, FontWeight.Black, Color.White, Tracking.widest))
    }
}
