package com.byrios.balotaspa.ui.pages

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.calculateTicketSalesForDraw
import com.byrios.balotaspa.core.getCurrentTimeMinutes
import com.byrios.balotaspa.core.getNearestOpenDrawId
import com.byrios.balotaspa.core.rememberMinuteTick
import com.byrios.balotaspa.core.sortDrawsByActivity
import com.byrios.balotaspa.core.toFixed2
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebPullToRefresh
import com.byrios.balotaspa.ui.noRippleClick
import com.byrios.balotaspa.ui.pages.stats.StatsDrawCard
import com.byrios.balotaspa.ui.webText
import com.composables.icons.lucide.R as LR

private data class StatsActiveDraw(val draw: Draw, val tickets: List<Ticket>)

/** Port of StatsDashboard.tsx (Reportes). */
@Composable
fun StatsPage() {
    val store = LocalStore.current
    val allTickets = store.tickets
    val draws = store.draws
    val currentUser = store.currentUser
    val isCEO = currentUser?.role == UserRole.CEO
    var showGlobal by rememberSaveable { mutableStateOf(false) }
    val clockTick = rememberMinuteTick()

    val tickets = remember(allTickets, isCEO, showGlobal, currentUser?.id) {
        if (isCEO && showGlobal) allTickets else allTickets.filter { it.userId == currentUser?.id }
    }

    val nowMinutes = remember(clockTick) { getCurrentTimeMinutes() }
    val drawStats = remember(tickets, draws, nowMinutes) {
        val active = draws.mapNotNull { draw ->
            val drawTickets = tickets.filter { draw.id in it.drawIds }
            val soldAmount = toFixed2(drawTickets.sumOf { calculateTicketSalesForDraw(it, draw.id) })
            if (soldAmount > 0) StatsActiveDraw(draw, drawTickets) else null
        }
        val byDrawId = active.associateBy { it.draw.id }
        val ordered = sortDrawsByActivity(
            active.map { it.draw },
            nowMinutes,
            getNearestOpenDrawId(draws.filter { it.isActive }, nowMinutes),
        ).mapNotNull { byDrawId[it.id] }
        fun lastActivity(item: StatsActiveDraw): Long = item.tickets.maxOfOrNull { it.timestamp }?.coerceAtLeast(0L) ?: 0L
        val byRecent = active.sortedByDescending { lastActivity(it) }
        val latestTicket = byRecent.firstOrNull()?.tickets?.reduce { best, ticket -> if (ticket.timestamp > best.timestamp) ticket else best }
        val latestIds = latestTicket?.drawIds?.toSet() ?: emptySet()
        val pinned = byRecent.filter { it.draw.id in latestIds }.toMutableList()
        byRecent.forEach { item -> if (pinned.size < 2 && item !in pinned) pinned.add(item) }
        val pinnedIds = pinned.map { it.draw.id }.toSet()
        pinned + ordered.filter { it.draw.id !in pinnedIds }
    }
    val reportScope = if (showGlobal) "global" else "local"

    Box(Modifier.fillMaxSize().background(Brand.darkBg)) {
        WebPullToRefresh(onRefresh = { store.softRefresh() }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (drawStats.isNotEmpty()) {
                    items(drawStats, key = { it.draw.id }) { item ->
                        Box(Modifier.animateItem(fadeInSpec = tween(200), fadeOutSpec = tween(200))) {
                            StatsDrawCard(
                                draw = item.draw,
                                tickets = item.tickets,
                                reportScope = reportScope,
                                nowMinutes = nowMinutes,
                            )
                        }
                    }
                } else {
                    item(key = "empty") {
                        Column(
                            Modifier.fillMaxWidth().padding(vertical = 48.dp).alpha(0.4f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Box(
                                Modifier.size(48.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.05f)),
                                contentAlignment = Alignment.Center,
                            ) { LIcon(LR.drawable.lucide_ic_chart_column, size = 24.dp, tint = Color.White) }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                "NO HAY VENTAS REGISTRADAS",
                                style = webText(TwSize.x10, FontWeight.Black, Color.White, Tracking.widest),
                            )
                        }
                    }
                }
            }
        }

        if (isCEO) {
            val shape = RoundedCornerShape(6.dp)
            Row(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 4.dp, end = 12.dp)
                    .zIndex(10f)
                    .clip(shape)
                    .background(Brand.darkBg.copy(alpha = 0.9f))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                    .padding(1.dp),
            ) {
                listOf(false to "Local", true to "Global").forEach { (id, label) ->
                    val active = showGlobal == id
                    Box(
                        Modifier
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (active) Color.White.copy(alpha = 0.15f) else Color.Transparent)
                            .noRippleClick { showGlobal = id }
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            label.uppercase(),
                            style = webText(TwSize.xxs, FontWeight.Black, if (active) Color.White else Tw.slate500, Tracking.widest)
                                .copy(lineHeight = TwSize.xxs),
                        )
                    }
                }
            }
        }
    }
}
