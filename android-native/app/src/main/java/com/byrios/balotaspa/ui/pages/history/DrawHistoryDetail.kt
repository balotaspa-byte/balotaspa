package com.byrios.balotaspa.ui.pages.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.DrawStatus
import com.byrios.balotaspa.core.Entry
import com.byrios.balotaspa.core.Page
import com.byrios.balotaspa.core.PrizeResult
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.calculateEntryPrize
import com.byrios.balotaspa.core.calculateTicketPayoutForDraw
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.formatPlayNumberForDisplay
import com.byrios.balotaspa.core.getCustomerDisplayName
import com.byrios.balotaspa.core.getDrawStatus
import com.byrios.balotaspa.core.isChanceSale
import com.byrios.balotaspa.core.getEntriesForDraw
import com.byrios.balotaspa.core.getTicketSubtotalForDraw
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.core.jsNumberToString
import com.byrios.balotaspa.core.rememberMinuteTick
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.Dialogs
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.PinValidationModal
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebModal
import com.byrios.balotaspa.ui.noRippleClick
import com.byrios.balotaspa.ui.webText
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

private const val HISTORY_ITEMS_PER_PAGE = 5
private val HISTORY_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("hh:mm:ss a", Locale.US)

private fun historyTicketTime(timestamp: Long): String =
    HISTORY_TIME.format(Instant.ofEpochMilli(timestamp).atZone(ZoneId.systemDefault()))

private data class HistoryTicketWithPrize(val ticket: Ticket, val calculatedTotalPrize: Double)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DrawHistoryDetail(
    drawId: String,
    tickets: List<Ticket>,
    onShare: (Ticket) -> Unit,
    readOnly: Boolean = false,
) {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    rememberMinuteTick(store.resumeTick)
    var currentPage by remember { mutableIntStateOf(1) }
    var isPinModalOpen by remember { mutableStateOf(false) }
    var ticketToDelete by remember { mutableStateOf<String?>(null) }
    var deleteOptionsTicket by remember { mutableStateOf<Ticket?>(null) }
    var selectedDeleteDrawIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var showDeleteSuccess by remember { mutableStateOf(false) }
    var deleteMessage by remember { mutableStateOf("") }
    var deleteSuccessKey by remember { mutableIntStateOf(0) }

    val draws = store.draws
    val settings = store.settings
    val currentDraw = draws.firstOrNull { it.id == drawId }

    LaunchedEffect(deleteSuccessKey) {
        if (deleteSuccessKey > 0) {
            delay(2500)
            showDeleteSuccess = false
        }
    }

    fun prizeForEntry(entry: Entry): PrizeResult {
        val draw = currentDraw ?: return PrizeResult(0.0, null)
        return calculateEntryPrize(entry, draw, settings)
    }

    val sortedTickets = remember(tickets, drawId, draws, settings) {
        val draw = draws.firstOrNull { it.id == drawId }
        val withPrizes = tickets.map { ticket ->
            HistoryTicketWithPrize(ticket, if (draw != null) calculateTicketPayoutForDraw(ticket, draw, settings) else 0.0)
        }
        val hasDrawResults = draw != null && hasCompleteDrawResults(draw)
        if (hasDrawResults) {
            withPrizes.sortedWith { a, b ->
                val aIsWinner = a.calculatedTotalPrize > 0
                val bIsWinner = b.calculatedTotalPrize > 0
                when {
                    aIsWinner != bIsWinner -> if (aIsWinner) -1 else 1
                    aIsWinner && a.calculatedTotalPrize != b.calculatedTotalPrize -> b.calculatedTotalPrize.compareTo(a.calculatedTotalPrize)
                    else -> b.ticket.timestamp.compareTo(a.ticket.timestamp)
                }
            }
        } else {
            withPrizes.sortedByDescending { it.ticket.timestamp }
        }
    }

    val totalPages = ceil(sortedTickets.size / HISTORY_ITEMS_PER_PAGE.toDouble()).toInt()
    val startIndex = (currentPage - 1) * HISTORY_ITEMS_PER_PAGE
    val currentTickets = sortedTickets.drop(startIndex).take(HISTORY_ITEMS_PER_PAGE)

    fun getEditableDrawIds(ticket: Ticket): List<String> {
        val ids = ticket.drawIds.ifEmpty { listOfNotNull(ticket.drawId) }
        return ids.filter { id ->
            val draw = draws.firstOrNull { it.id == id } ?: return@filter false
            getDrawStatus(draw) == DrawStatus.OPEN
        }
    }

    fun handleReuse(ticket: Ticket) {
        store.editingTicket = null
        store.reusedTicket = ticket.copy(entries = getEntriesForDraw(ticket, drawId))
        store.currentPage = Page.SALES
    }

    fun handleEdit(ticket: Ticket) {
        store.reusedTicket = null
        store.editingDrawIds = listOf(drawId)
        store.editingTicket = ticket
        store.currentPage = Page.SALES
    }

    fun handleDeleteClick(ticket: Ticket) {
        if (ticket.drawIds.size > 1) {
            val editableDrawIds = getEditableDrawIds(ticket)
            if (!editableDrawIds.contains(drawId)) return
            deleteOptionsTicket = ticket
            selectedDeleteDrawIds = listOf(drawId)
            return
        }
        selectedDeleteDrawIds = emptyList()
        ticketToDelete = ticket.id
        isPinModalOpen = true
    }

    fun handleConfirmDelete() {
        val id = ticketToDelete ?: return
        val drawIds = selectedDeleteDrawIds.ifEmpty { null }
        scope.launch {
            try {
                val result = store.deleteTicket(id, drawIds)
                ticketToDelete = null
                selectedDeleteDrawIds = emptyList()
                isPinModalOpen = false
                showDeleteSuccess = true
                deleteMessage = if (result.deleted) {
                    "Ticket eliminado."
                } else {
                    "Se eliminaron las jugadas abiertas; los sorteos cerrados o con resultados se conservaron."
                }
                deleteSuccessKey++
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                isPinModalOpen = false
                Dialogs.alert(error.message?.ifEmpty { null } ?: "No se pudo eliminar el ticket.")
            }
        }
    }

    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (showDeleteSuccess) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Tw.emerald500.copy(alpha = 0.10f))
                    .border(1.dp, Tw.emerald500.copy(alpha = 0.20f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LIcon(LR.drawable.lucide_ic_circle_check, size = 14.dp, tint = Tw.emerald300)
                Spacer(Modifier.width(8.dp))
                Text(deleteMessage, style = webText(10.sp, FontWeight.Bold, Tw.emerald300))
            }
        }

        if (totalPages > 1) {
            HistoryPaginator(currentPage, totalPages) { currentPage = it }
        }

        currentTickets.forEach { item ->
            val ticket = item.ticket
            val hasPrize = item.calculatedTotalPrize > 0
            val editableDrawIds = getEditableDrawIds(ticket)
            val canReuse = !readOnly && currentDraw?.isSpecial == false && isChanceSale(getEntriesForDraw(ticket, drawId))
            val canEditCurrentDraw = canReuse && drawId in editableDrawIds
            val canDeleteCurrentDraw = !readOnly && editableDrawIds.contains(drawId)
            val isMulti = ticket.drawIds.size > 1
            val cardShape = RoundedCornerShape(8.dp)

            Column(
                Modifier
                    .fillMaxWidth()
                    .shadow(8.dp, cardShape)
                    .clip(cardShape)
                    .background(if (hasPrize) HistoryColors.red700 else Brand.cardBg)
                    .border(1.dp, if (hasPrize) Color.Black else Color.White.copy(alpha = 0.10f), cardShape)
                    .padding(8.dp),
            ) {
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            getCustomerDisplayName(ticket.customerName, ticket.sequenceNumber, ticket.id).uppercase(),
                            style = webText(12.sp, FontWeight.Bold, Color.White, Tracking.tight).copy(lineHeight = 15.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "V:${ticket.sellerId ?: "---"}".uppercase(),
                            style = webText(9.sp, FontWeight.Bold, if (hasPrize) HistoryColors.amber200 else Color.White),
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (isMulti) {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                Modifier
                                    .size(16.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Brand.primary.copy(alpha = 0.20f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                LIcon(LR.drawable.lucide_ic_layers, size = 8.dp, tint = Brand.primary)
                            }
                        }
                        if (ticket.isPaid == true) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                "PAGADO",
                                style = webText(6.sp, FontWeight.Black, Color.White, Tracking.widest),
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(Brand.primary.copy(alpha = 0.20f))
                                    .border(1.dp, Brand.primary.copy(alpha = 0.20f), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "V $${formatCurrency(getTicketSubtotalForDraw(ticket, drawId))}",
                            style = webText(11.sp, FontWeight.Bold, Color.White),
                            maxLines = 1,
                            softWrap = false,
                        )
                        if (hasPrize) {
                            Row(
                                Modifier
                                    .shadow(2.dp, CircleShape, spotColor = HistoryColors.yellow300.copy(alpha = 0.3f))
                                    .clip(CircleShape)
                                    .background(HistoryColors.yellow300)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LIcon(LR.drawable.lucide_ic_trophy, size = 11.dp, tint = HistoryColors.slate950)
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    "Premio $${formatCurrency(item.calculatedTotalPrize)}",
                                    style = webText(11.sp, FontWeight.Black, HistoryColors.slate950).copy(lineHeight = 11.sp),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                        if (isMulti) {
                            val lineColor = if (hasPrize) Color.White.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.10f)
                            Text(
                                "Total $${formatCurrency(ticket.total)}",
                                style = webText(8.sp, FontWeight.SemiBold, if (hasPrize) Color.White else Tw.slate400),
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier
                                    .drawBehind {
                                        val stroke = 1.dp.toPx()
                                        drawLine(lineColor, Offset(stroke / 2, 0f), Offset(stroke / 2, size.height), stroke)
                                    }
                                    .padding(start = 6.dp),
                            )
                        }
                    }
                }

                val dividerColor = if (hasPrize) Color.Black.copy(alpha = 0.70f) else Color.White.copy(alpha = 0.05f)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .drawBehind {
                            val stroke = 1.dp.toPx()
                            drawLine(dividerColor, Offset(0f, stroke / 2), Offset(size.width, stroke / 2), stroke)
                        }
                        .padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        LIcon(LR.drawable.lucide_ic_clock, size = 10.dp, tint = if (hasPrize) HistoryColors.yellow200 else Brand.primary)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            historyTicketTime(ticket.timestamp),
                            style = webText(9.sp, FontWeight.SemiBold, if (hasPrize) Color.White else Tw.slate300, Tracking.tight),
                            maxLines = 1,
                            softWrap = false,
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "TX: ${ticket.id.take(10).uppercase(Locale.ROOT)}",
                            style = webText(8.sp, FontWeight.SemiBold, if (hasPrize) Color.White else Tw.slate400, Tracking.tight),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        HistoryActionButton(LR.drawable.lucide_ic_share_2, hasPrize) { onShare(ticket) }
                        if (canReuse) {
                            HistoryActionButton(LR.drawable.lucide_ic_refresh_cw, hasPrize) { handleReuse(ticket) }
                        }
                        if (canEditCurrentDraw) {
                            HistoryActionButton(LR.drawable.lucide_ic_pen, hasPrize) { handleEdit(ticket) }
                        }
                        if (canDeleteCurrentDraw) {
                            HistoryActionButton(
                                LR.drawable.lucide_ic_trash_2,
                                hasPrize,
                                background = if (hasPrize) HistoryColors.red950 else Color.White.copy(alpha = 0.05f),
                            ) { handleDeleteClick(ticket) }
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    getEntriesForDraw(ticket, drawId).forEach { entry ->
                        val entryPrize = prizeForEntry(entry).prize
                        val isWinner = entryPrize > 0
                        Column(
                            Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (isWinner && hasPrize) HistoryColors.red800 else Color.Transparent)
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        ) {
                            Text(
                                "${formatPlayNumberForDisplay(entry.number, entry.type)} x${jsNumberToString(entry.pieces)}",
                                style = webText(13.sp, FontWeight.Bold, if (isWinner) HistoryColors.yellow100 else Color.White, Tracking.tight)
                                    .copy(lineHeight = 16.sp),
                            )
                            Text(
                                buildAnnotatedString {
                                    append("$${formatCurrency(entry.amount)}")
                                    if (isWinner) {
                                        withStyle(SpanStyle(color = Tw.amber300, fontWeight = FontWeight.Bold)) {
                                            append(" +${formatCurrency(entryPrize)}")
                                        }
                                    }
                                },
                                style = webText(10.sp, FontWeight.Medium, if (hasPrize) Color.White else Tw.slate300).copy(lineHeight = 12.sp),
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                }
            }
        }

        if (totalPages > 1) {
            HistoryPaginator(currentPage, totalPages) { currentPage = it }
        }

        if (tickets.isEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .alpha(0.10f)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.05f)),
                    contentAlignment = Alignment.Center,
                ) {
                    LIcon(LR.drawable.lucide_ic_file_text, size = 24.dp, tint = Color.White)
                }
                Spacer(Modifier.size(12.dp))
                Text(
                    "NO HAY REGISTROS",
                    style = webText(9.sp, FontWeight.Black, Tw.slate700, 0.15.em),
                    textAlign = TextAlign.Center,
                )
            }
        }
    }

    deleteOptionsTicket?.let { optionsTicket ->
        val ticketDrawIds = optionsTicket.drawIds.ifEmpty { listOfNotNull(optionsTicket.drawId) }
        val editableIds = getEditableDrawIds(optionsTicket)
        val protectedDraws = ticketDrawIds
            .filter { !editableIds.contains(it) }
            .mapNotNull { id -> draws.firstOrNull { it.id == id } }
        fun cancel() {
            deleteOptionsTicket = null
            selectedDeleteDrawIds = emptyList()
        }
        val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.42f).dp
        WebModal(
            onDismiss = { cancel() },
            bottom = false,
            panelColor = Brand.cardBg,
            shape = RoundedCornerShape(16.dp),
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                HistoryModalHeader(
                    title = "Borrar ticket múltiple",
                    description = "Selecciona los sorteos abiertos que deseas borrar.",
                    descriptionColor = Tw.slate300,
                    onClose = { cancel() },
                )
                Text(
                    "Los sorteos cerrados o con resultados están protegidos y no se borrarán.",
                    style = webText(11.sp, FontWeight.Bold, HistoryColors.amber100).copy(lineHeight = 11.sp * 1.625f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Tw.amber400.copy(alpha = 0.10f))
                        .border(1.dp, Tw.amber400.copy(alpha = 0.20f), RoundedCornerShape(12.dp))
                        .padding(10.dp),
                )
                val allChecked = editableIds.isNotEmpty() && editableIds.all { selectedDeleteDrawIds.contains(it) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brand.primary.copy(alpha = 0.05f))
                        .border(1.dp, Brand.primary.copy(alpha = 0.20f), RoundedCornerShape(12.dp))
                        .noRippleClick { selectedDeleteDrawIds = if (!allChecked) editableIds else emptyList() }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HistoryCheckbox(allChecked)
                    Spacer(Modifier.width(12.dp))
                    Text("TODOS", style = webText(12.sp, FontWeight.Black, Color.White, Tracking.widest))
                }
                Column(
                    Modifier
                        .heightIn(max = maxListHeight)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    editableIds.forEach { id ->
                        val draw: Draw = draws.firstOrNull { it.id == id } ?: return@forEach
                        val checked = selectedDeleteDrawIds.contains(id)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(12.dp))
                                .noRippleClick {
                                    selectedDeleteDrawIds = if (checked) selectedDeleteDrawIds - id else selectedDeleteDrawIds + id
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HistoryCheckbox(checked)
                            Spacer(Modifier.width(12.dp))
                            Text(
                                draw.name,
                                style = webText(12.sp, FontWeight.Bold, Color.White),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(formatAMPM(draw.drawTime), style = webText(10.sp, FontWeight.SemiBold, Tw.slate400), maxLines = 1)
                        }
                    }
                }
                if (protectedDraws.isNotEmpty()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.20f))
                            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                            .padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text("SE CONSERVARÁN", style = webText(9.sp, FontWeight.Black, Tw.slate500, Tracking.widest))
                        protectedDraws.forEach { draw ->
                            Text(
                                "${draw.name} · ${formatAMPM(draw.drawTime)}",
                                style = webText(10.sp, FontWeight.SemiBold, Tw.slate400),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HistoryModalButton(
                        text = "Cancelar",
                        background = Color.White.copy(alpha = 0.10f),
                        modifier = Modifier.weight(1f),
                        onClick = { cancel() },
                    )
                    HistoryModalButton(
                        text = "Continuar (${selectedDeleteDrawIds.size})",
                        background = Tw.rose500,
                        enabled = selectedDeleteDrawIds.isNotEmpty(),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            ticketToDelete = optionsTicket.id
                            deleteOptionsTicket = null
                            isPinModalOpen = true
                        },
                    )
                }
            }
        }
    }

    if (isPinModalOpen) {
        PinValidationModal(
            expectedPin = store.currentUser?.pin,
            onClose = {
                isPinModalOpen = false
                ticketToDelete = null
                selectedDeleteDrawIds = emptyList()
            },
            onSuccess = { handleConfirmDelete() },
            title = "Eliminar Ticket",
            description = "Se borrarán solo las jugadas de sorteos abiertos y sin resultados. Los sorteos cerrados o con resultados se conservarán.",
        )
    }
}

@Composable
private fun HistoryPaginator(currentPage: Int, totalPages: Int, onPageChange: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Brand.darkBg.copy(alpha = 0.5f))
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        val prevEnabled = currentPage != 1
        WebClickable(
            modifier = Modifier
                .alpha(if (prevEnabled) 1f else 0.2f)
                .clip(RoundedCornerShape(8.dp))
                .background(Brand.buttonDark)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            enabled = prevEnabled,
            onClick = { onPageChange(maxOf(1, currentPage - 1)) },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LIcon(LR.drawable.lucide_ic_chevron_left, size = 10.dp, tint = Color.White)
                Spacer(Modifier.width(4.dp))
                Text("PREV", style = webText(9.sp, FontWeight.Black, Color.White, Tracking.tighter))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(20.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(6.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text("$currentPage", style = webText(9.sp, FontWeight.Black, Color.White))
            }
            Spacer(Modifier.width(6.dp))
            Text("/ $totalPages", style = webText(8.sp, FontWeight.Bold, Tw.slate500))
        }
        val nextEnabled = currentPage != totalPages
        WebClickable(
            modifier = Modifier
                .alpha(if (nextEnabled) 1f else 0.2f)
                .shadow(8.dp, RoundedCornerShape(8.dp), spotColor = Brand.primary.copy(alpha = 0.2f))
                .clip(RoundedCornerShape(8.dp))
                .background(Color.White)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            enabled = nextEnabled,
            onClick = { onPageChange(minOf(totalPages, currentPage + 1)) },
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("NEXT", style = webText(9.sp, FontWeight.Black, Tw.violet950, Tracking.tighter))
                Spacer(Modifier.width(4.dp))
                LIcon(LR.drawable.lucide_ic_chevron_right, size = 10.dp, tint = Tw.violet950)
            }
        }
    }
}

@Composable
private fun HistoryActionButton(
    icon: Int,
    hasPrize: Boolean,
    background: Color = if (hasPrize) Color.White.copy(alpha = 0.15f) else Color.White.copy(alpha = 0.05f),
    onClick: () -> Unit,
) {
    WebClickable(
        modifier = Modifier
            .size(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(background),
        pressedScale = 1f,
        onClick = onClick,
    ) {
        LIcon(
            icon,
            modifier = Modifier.align(Alignment.Center),
            size = 13.dp,
            tint = if (hasPrize) Color.White else Tw.slate300,
        )
    }
}

@Composable
private fun HistoryCheckbox(checked: Boolean) {
    val shape = RoundedCornerShape(3.dp)
    Box(
        Modifier
            .size(16.dp)
            .clip(shape)
            .background(if (checked) Tw.emerald500 else Color.White)
            .border(1.dp, if (checked) Tw.emerald500 else Tw.slate500, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) LIcon(LR.drawable.lucide_ic_check, size = 12.dp, tint = Color.White)
    }
}

@Composable
private fun HistoryModalHeader(title: String, description: String, descriptionColor: Color, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Text(title.uppercase(), style = webText(14.sp, FontWeight.Black, Color.White, Tracking.widest))
            Text(description, style = webText(12.sp, FontWeight.Normal, descriptionColor), modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.width(12.dp))
        Box(
            Modifier
                .clip(RoundedCornerShape(8.dp))
                .noRippleClick(onClick = onClose)
                .padding(4.dp),
        ) {
            LIcon(LR.drawable.lucide_ic_x, size = 16.dp, tint = Tw.slate500)
        }
    }
}

@Composable
private fun HistoryModalButton(
    text: String,
    background: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    WebClickable(
        modifier = modifier
            .heightIn(min = 40.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(RoundedCornerShape(12.dp))
            .background(background),
        enabled = enabled,
        pressedScale = 1f,
        onClick = onClick,
    ) {
        Text(
            text.uppercase(),
            style = webText(12.sp, FontWeight.Black, Color.White, Tracking.wider),
            modifier = Modifier.align(Alignment.Center),
            maxLines = 1,
        )
    }
}
