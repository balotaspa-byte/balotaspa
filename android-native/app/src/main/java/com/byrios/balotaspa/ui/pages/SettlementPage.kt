package com.byrios.balotaspa.ui.pages

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.BackedTicket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.allocateBacking
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.getCustomerDisplayName
import com.byrios.balotaspa.core.getBusinessDate
import com.byrios.balotaspa.core.isRegularDraw
import com.byrios.balotaspa.core.jsNumberToString
import com.byrios.balotaspa.core.panamaDay
import com.byrios.balotaspa.core.rememberMinuteTick
import com.byrios.balotaspa.core.toFixed2
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.Dialogs
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalBacking
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.pages.archives.ArchiveScope
import com.byrios.balotaspa.ui.pages.reports.ReportHiddenCapture
import com.byrios.balotaspa.ui.pages.reports.SettlementPdfData
import com.byrios.balotaspa.ui.pages.reports.SettlementReportTotals
import com.byrios.balotaspa.ui.pages.reports.createSettlementPdf
import com.byrios.balotaspa.ui.pages.reports.reportDefaultCollator
import com.byrios.balotaspa.ui.pages.reports.reportLocaleDate
import com.byrios.balotaspa.ui.pages.reports.reportShareBitmap
import com.byrios.balotaspa.ui.pages.reports.reportShareFile
import com.byrios.balotaspa.ui.pages.settlement.SettlementReceipt
import com.byrios.balotaspa.ui.pages.settlement.SettlementStats
import com.byrios.balotaspa.ui.pages.settlement.SettlementHistory
import com.byrios.balotaspa.ui.pages.settlement.HistoricalResults
import com.byrios.balotaspa.ui.pages.settlement.ArchiveDatePicker
import com.byrios.balotaspa.ui.pages.settlement.ArchiveError
import com.byrios.balotaspa.ui.pages.settlement.rememberArchiveRead
import com.byrios.balotaspa.ui.pages.settlement.readSettlementHistory
import com.byrios.balotaspa.ui.pages.settlement.settlementComputeStats
import com.byrios.balotaspa.ui.pages.ticket.TicketModal
import com.byrios.balotaspa.ui.rememberCaptureController
import com.byrios.balotaspa.ui.webText
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

internal fun settlementOwner(user: AppUser, scope: String): String? = when {
    user.role != UserRole.CEO || scope == "local" -> user.id
    scope == "global" -> null
    else -> scope
}

@Composable
fun SettlementPage() {
    val store = LocalStore.current
    val currentUser = store.currentUser ?: return
    val users = store.users
    val draws = store.draws
    val isCEO = currentUser.role == UserRole.CEO
    var scope by rememberSaveable(currentUser.id, isCEO) { mutableStateOf("local") }
    val minute = rememberMinuteTick(store.resumeTick)
    val today = remember(minute) { LocalDate.ofEpochDay(panamaDay()) }
    val liveDate = store.activeDrawDay?.let(LocalDate::ofEpochDay)
        ?: if (draws.any { isRegularDraw(it) && it.scheduleDays != null }) today else LocalDate.parse(getBusinessDate())
    var pickedDate by rememberSaveable(currentUser.id, isCEO) { mutableStateOf<String?>(null) }
    val date = pickedDate?.let(LocalDate::parse) ?: liveDate
    val live = date == liveDate
    var showPicker by remember { mutableStateOf(false) }

    val otherUsers = remember(users, currentUser.id) {
        users.filter { it.id != currentUser.id }.sortedWith { a, b -> reportDefaultCollator.compare(a.name, b.name) }
    }
    val scopeLabel = when (scope) {
        "global" -> "Global"
        "local" -> currentUser.name.ifEmpty { currentUser.username }
        else -> users.firstOrNull { it.id == scope }?.name?.takeIf { it.isNotEmpty() } ?: "Usuario"
    }
    if (showPicker) ArchiveDatePicker(date, onDismiss = { showPicker = false }) {
        pickedDate = it.takeUnless { selected -> selected == liveDate }?.toString()
        showPicker = false
    }
    Column(Modifier.fillMaxSize().background(Brand.darkBg)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { showPicker = true }, modifier = Modifier.weight(1f)) {
                LIcon(LR.drawable.lucide_ic_calendar, size = 16.dp, tint = Brand.primary)
                Spacer(Modifier.width(6.dp))
                Text(reportLocaleDate(date), style = webText(TwSize.xs, FontWeight.Bold, Color.White))
            }
            if (isCEO) SettlementScopeSelect(
                value = scope,
                options = listOf("local" to "Mi cuenta") + otherUsers.map { it.id to it.name } + listOf("global" to "Todos"),
                onSelect = { scope = it },
            )
        }
        if (!live) TextButton(onClick = { pickedDate = null }) { Text("Volver al sorteo en curso") }
        key(currentUser.id, currentUser.role, date, scope, live) {
            DatedSettlement(currentUser, scope, scopeLabel, date, today, live)
        }
    }
}

@Composable
private fun DatedSettlement(currentUser: AppUser, scope: String, scopeLabel: String, date: LocalDate, today: LocalDate, live: Boolean) {
    val store = LocalStore.current
    val isCEO = currentUser.role == UserRole.CEO
    val users = store.users
    val draws = store.draws
    val settings = store.settings
    val noteStyle = webText(TwSize.sm, FontWeight.Bold, Tw.slate300)
    if ((live && !store.ticketsLoaded) || (isCEO && scope != "local" && users.isEmpty())) {
        Text("Faltan datos de ventas o vendedores para calcular la liquidación. Verifica la conexión.",
            modifier = Modifier.padding(16.dp), style = noteStyle)
        return
    }
    if (!live && date >= today) {
        Text("No hay liquidación disponible para esa fecha.", modifier = Modifier.padding(16.dp), style = noteStyle)
        return
    }
    val owner = settlementOwner(currentUser, scope)
    val history = if (live) null else {
        var attempt by remember { mutableIntStateOf(0) }
        val read = rememberArchiveRead(attempt, failure = "No se pudo obtener el detalle completo de la liquidación.") {
            readSettlementHistory(date, ArchiveScope(currentUser, owner ?: "all"))
        }
        if (read.error != null) {
            ArchiveError(read.error) { attempt++ }
            return
        }
        if (read.data == null) {
            Text("Cargando liquidación…", modifier = Modifier.padding(16.dp), style = noteStyle)
            return
        }
        read.data
    }
    val backing = if (history != null) remember(history, draws, settings, users, currentUser, date) {
        allocateBacking(history.tickets, history.drawsForCoverage(draws), users + currentUser, settings,
            date.toEpochDay(), useStoredPrizes = true)
    } else LocalBacking.current
    if (backing == null) return com.byrios.balotaspa.ui.BackingPending()
    val scoped = remember(backing, owner) { if (owner == null) backing else backing.filter { it.ticket.userId == owner } }
    SettlementDetails(remember(scoped) { settlementComputeStats(scoped) }, date.toString(), scopeLabel, isCEO,
        archiveRows = if (live) null else scoped, history = history)
}

@Composable
private fun SettlementDetails(stats: SettlementStats, businessDate: String, scopeLabel: String, isCEO: Boolean,
                              archiveRows: List<BackedTicket>?, history: SettlementHistory?) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var isExporting by remember { mutableStateOf(false) }
    var isSharingImage by remember { mutableStateOf(false) }
    val captureController = rememberCaptureController()
    val isLiquidationPositive = stats.netProfit >= 0

    fun handleShareSettlementImage() {
        if (!isCEO) return
        isExporting = true
        isSharingImage = true
        coroutineScope.launch {
            try {
                val bitmap = captureController.capture()
                reportShareBitmap(
                    context,
                    bitmap,
                    "liquidacion-final-$businessDate.png",
                    "Liquidacion final - $businessDate",
                    "Liquidacion final - $businessDate\nOperador: $scopeLabel",
                    "Compartir liquidacion como imagen",
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                android.util.Log.e("SettlementPage", "Error al generar o compartir la imagen de liquidación", error)
                Dialogs.alert("No se pudo generar o compartir la imagen de liquidación.")
            } finally {
                isSharingImage = false
                isExporting = false
            }
        }
    }

    fun handleShareSettlementPdf() {
        if (!isCEO) return
        isExporting = true
        coroutineScope.launch {
            try {
                val file = createSettlementPdf(
                    context,
                    SettlementPdfData(
                        operatorName = scopeLabel,
                        date = businessDate,
                        totals = SettlementReportTotals(
                            sales = stats.sales,
                            prizes = stats.prizes,
                            commission = stats.commission,
                            utility = stats.netProfit,
                        ),
                        draws = stats.draws,
                    ),
                    "liquidacion-final-$businessDate.pdf",
                )
                reportShareFile(
                    context,
                    file,
                    "application/pdf",
                    "Liquidacion final - $businessDate",
                    "Liquidacion final - $businessDate\nOperador: $scopeLabel",
                    "Compartir liquidacion final",
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                android.util.Log.e("SettlementPage", "Error al generar o compartir la liquidación PDF", error)
                Dialogs.alert("No se pudo generar o compartir el documento de liquidación.")
            } finally {
                isExporting = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Brand.darkBg)) {
        ReportHiddenCapture(captureController, 600.dp) {
            SettlementReceipt(
                operatorName = scopeLabel,
                date = businessDate,
                draws = stats.draws,
                coveredSales = stats.sales,
                prizes = stats.prizes,
                commission = stats.commission,
                netProfit = stats.netProfit,
            )
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("LIQUIDACIÓN FINAL", style = webText(TwSize.sm, FontWeight.Black, Color.White))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            scopeLabel,
                            style = webText(TwSize.x10, FontWeight.Bold, Tw.slate400),
                        )
                    }
                    if (isCEO) {
                        Spacer(Modifier.width(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            val iconShape = RoundedCornerShape(8.dp)
                            Box(
                                Modifier
                                    .size(36.dp)
                                    .alpha(if (!isExporting) 1f else 0.5f)
                                    .clip(iconShape)
                                    .background(Color.White.copy(alpha = 0.05f))
                                    .border(1.dp, Color.White.copy(alpha = 0.10f), iconShape)
                                    .clickable(enabled = !isExporting) { handleShareSettlementImage() },
                                contentAlignment = Alignment.Center,
                            ) {
                                LIcon(LR.drawable.lucide_ic_share_2, size = 16.dp, tint = Color.White)
                            }
                            SettlementPdfButton(enabled = !isExporting, onClick = { handleShareSettlementPdf() })
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
                if (archiveRows != null) {
                    Text("Se aplica el respaldo vigente para la fecha del sorteo.",
                        modifier = Modifier.padding(top = 8.dp), style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400))
                }
                if (!isCEO) {
                    Text("Consulta Principal y Excedentes en Reportes.",
                        modifier = Modifier.padding(top = 8.dp), style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400))
                }
            }

            // Totals
            Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        LIcon(LR.drawable.lucide_ic_receipt, size = 14.dp, tint = Brand.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("Ventas cubiertas", style = webText(TwSize.xs, FontWeight.Bold, Tw.slate300))
                    }
                    Text("$${formatCurrency(stats.sales)}", style = webText(TwSize.sm, FontWeight.Black, Color.White))
                }
                SettlementTotalRow("Premios", "\u2212$${formatCurrency(stats.prizes)}", Tw.rose300)
                SettlementTotalRow(
                    "Comisión (${if (stats.sales > 0) "${jsNumberToString(toFixed2(stats.commissionRate))}%" else "0%"})",
                    "\u2212$${formatCurrency(stats.commission)}",
                    Tw.blue300,
                )
            }

            // Utility
            val utilityShape = RoundedCornerShape(12.dp)
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(utilityShape)
                    .background(if (isLiquidationPositive) Tw.emerald500.copy(alpha = 0.10f) else Tw.rose500.copy(alpha = 0.10f))
                    .border(
                        1.dp,
                        if (isLiquidationPositive) Tw.emerald400.copy(alpha = 0.20f) else Tw.rose400.copy(alpha = 0.20f),
                        utilityShape,
                    )
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("UTILIDAD", style = webText(TwSize.x9, FontWeight.Black, Tw.slate300, Tracking.widest))
                    Spacer(Modifier.height(4.dp))
                    Text("Ventas − premios − comisión", style = webText(TwSize.x9, FontWeight.Bold, Tw.slate400))
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    "${if (isLiquidationPositive) "+" else "\u2212"}$${formatCurrency(kotlin.math.abs(stats.netProfit))}",
                    style = webText(TwSize.xl, FontWeight.Black, if (isLiquidationPositive) Tw.emerald300 else Tw.rose300),
                )
            }

            // Per draw summary
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "RESUMEN POR SORTEO",
                    style = webText(TwSize.x10, FontWeight.Black, Tw.slate400, Tracking.widest),
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
                if (stats.draws.isNotEmpty()) {
                    Column(Modifier.fillMaxWidth()) {
                        val headerStyle = webText(8.sp, FontWeight.Black, Tw.slate500)
                        SettlementGridRow(
                            Modifier.padding(bottom = 4.dp),
                            listOf("SORTEO", "VENTA", "PREMIO", "COM.", "UTIL."),
                            List(5) { headerStyle },
                        )
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))
                        stats.draws.forEach { draw ->
                            SettlementGridRow(
                                Modifier.padding(vertical = 8.dp),
                                listOf(
                                    "${draw.drawName}${if (draw.drawTime.isNotEmpty()) " ${draw.drawTime}" else ""}".uppercase(),
                                    settlementMetric(draw.sales),
                                    settlementMetric(draw.prizes),
                                    settlementMetric(draw.commission),
                                    settlementMetric(draw.utility),
                                ),
                                listOf(
                                    webText(TwSize.x9, FontWeight.Black, Color.White),
                                    webText(TwSize.x9, FontWeight.Black, Color.White),
                                    webText(TwSize.x9, FontWeight.Black, Tw.rose300),
                                    webText(TwSize.x9, FontWeight.Black, Tw.blue300),
                                    webText(TwSize.x9, FontWeight.Black, if (draw.utility >= 0) Tw.emerald300 else Tw.rose300),
                                ),
                            )
                            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
                        }
                    }
                } else {
                    Text(
                        "No hay ventas cubiertas para esta fecha.",
                        style = webText(TwSize.xs, FontWeight.Bold, Tw.slate500),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
                    )
                }
            }
            if (!archiveRows.isNullOrEmpty()) ArchivedSettlementTickets(archiveRows, isCEO)
            if (history != null && (isCEO || history.scheduledResults != null)) {
                HistoricalResults(LocalDate.parse(businessDate), history.scheduledResults)
            }
        }

        if (isExporting) {
            Dialog(
                onDismissRequest = {},
                properties = DialogProperties(
                    dismissOnBackPress = false,
                    dismissOnClickOutside = false,
                    usePlatformDefaultWidth = false,
                    decorFitsSystemWindows = false,
                ),
            ) {
                SettlementExportOverlay(if (isSharingImage) "Generando imagen..." else "Generando documento PDF...")
            }
        }
    }
}

@Composable
private fun ArchivedSettlementTickets(rows: List<BackedTicket>, isAdmin: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(20) }
    var selected by remember { mutableStateOf<String?>(null) }
    val visible = remember(rows, isAdmin) {
        if (isAdmin) rows.filter { it.sales != 0.0 || it.prize != 0.0 } else rows
    }
    if (visible.isEmpty()) return
    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Ocultar historial de tickets" else "Consultar historial de tickets") }
    if (!expanded) return
    val tickets = remember(visible) { visible.sortedByDescending { it.ticket.timestamp }.groupBy { it.ticket.id } }
    for ((id, groups) in tickets.entries.take(count)) {
        val ticket = groups.first().ticket
        val name = getCustomerDisplayName(ticket.customerName, ticket.sequenceNumber, id)
        val prize = toFixed2(groups.sumOf { if (isAdmin) it.prize else it.customerPrize })
        Column(Modifier.fillMaxWidth().clickable { selected = id }.padding(8.dp)) {
            Text("$name · ${ticket.sellerName}", style = webText(TwSize.xs, FontWeight.Bold, Color.White))
            if (prize > 0) Text("${if (isAdmin) "Premio respaldado" else "Premio del cliente"}: $${formatCurrency(prize)}",
                style = webText(TwSize.xs, FontWeight.Bold, Tw.amber300))
            if (!isAdmin && prize > 0) Text("Principal: $${formatCurrency(groups.sumOf { it.prize })} · Excedente: $${formatCurrency(groups.sumOf { it.excessPrize })}",
                style = webText(TwSize.xs, FontWeight.Bold, Tw.slate300))
        }
    }
    if (tickets.size > count) TextButton(onClick = { count += 20 }) { Text("Ver más tickets") }
    tickets[selected]?.let { groups ->
        TicketModal(ticket = groups.first().ticket, onClose = { selected = null },
            drawSnapshots = rows.filter { it.ticket.id == selected }.map { it.draw }, useStoredPrizes = true)
    }
}

private fun settlementMetric(value: Double): String =
    "${if (value < 0) "\u2212" else ""}$${formatCurrency(kotlin.math.abs(value))}"

@Composable
private fun SettlementTotalRow(label: String, value: String, valueColor: Color) {
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = webText(TwSize.xs, FontWeight.Bold, Tw.slate300), modifier = Modifier.weight(1f))
            Text(value, style = webText(TwSize.sm, FontWeight.Black, valueColor))
        }
    }
}

/** grid-cols-[1.2fr_repeat(4,minmax(0,1fr))] gap-1 */
@Composable
private fun SettlementGridRow(modifier: Modifier, cells: List<String>, styles: List<TextStyle>) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        cells.forEachIndexed { index, cell ->
            Text(
                cell,
                style = styles[index],
                textAlign = if (index == 0) TextAlign.Start else TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(if (index == 0) 1.2f else 1f),
            )
        }
    }
}

/** `<select className="h-7 rounded-lg border border-white/20 bg-[#170d2c] px-2 text-[10px] font-black uppercase tracking-widest">` */
@Composable
private fun SettlementScopeSelect(value: String, options: List<Pair<String, String>>, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(8.dp)
    Box {
        Row(
            Modifier
                .height(28.dp)
                .clip(shape)
                .background(Brand.darkBg)
                .border(1.dp, Color.White.copy(alpha = if (open) 0f else 0.20f), shape)
                .then(if (open) Modifier.border(1.dp, Brand.primary.copy(alpha = 0.80f), shape) else Modifier)
                .clickable { open = true }
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                (options.firstOrNull { it.first == value }?.second ?: "").uppercase(),
                style = webText(TwSize.x10, FontWeight.Black, Tw.slate200, Tracking.widest),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 120.dp),
            )
            Spacer(Modifier.width(4.dp))
            LIcon(LR.drawable.lucide_ic_chevron_down, size = 12.dp, tint = Tw.slate200)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = Brand.cardBg) {
            options.forEach { (id, label) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            label,
                            style = webText(
                                TwSize.sm,
                                if (id == value) FontWeight.Bold else FontWeight.Normal,
                                if (id == value) Brand.strong else Color.White,
                            ),
                        )
                    },
                    onClick = {
                        open = false
                        onSelect(id)
                    },
                )
            }
        }
    }
}

@Composable
private fun SettlementPdfButton(enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        Modifier
            .height(36.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LIcon(LR.drawable.lucide_ic_file_text, size = 13.dp, tint = Color.White)
        Spacer(Modifier.width(4.dp))
        Text("PDF", style = webText(TwSize.x10, FontWeight.Black, Color.White))
    }
}

@Composable
private fun SettlementExportOverlay(message: String) {
    val transition = rememberInfiniteTransition(label = "settlementExport")
    val angle by transition.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(1000, easing = androidx.compose.animation.core.LinearEasing)),
        label = "settlementSpin",
    )
    val pulse by transition.animateFloat(
        1f, 0.5f,
        infiniteRepeatable(tween(1000), RepeatMode.Reverse),
        label = "settlementPulse",
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.80f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Canvas(Modifier.size(64.dp).rotate(angle)) {
                val stroke = 4.dp.toPx()
                drawArc(
                    color = Brand.primary,
                    startAngle = -45f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    style = Stroke(stroke),
                )
            }
            Spacer(Modifier.height(24.dp))
            Text(
                message.uppercase(),
                style = webText(TwSize.sm, FontWeight.Black, Color.White, Tracking.widest),
                modifier = Modifier.alpha(pulse),
            )
        }
    }
}
