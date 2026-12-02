package com.byrios.balotaspa.ui.pages

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.ArchivedResults
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.formatPlayNumberForDisplay
import com.byrios.balotaspa.core.getCustomerDisplayName
import com.byrios.balotaspa.core.jsNumberToString
import com.byrios.balotaspa.core.panamaDay
import com.byrios.balotaspa.core.rememberMinuteTick
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.SelectOption
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebSelect
import com.byrios.balotaspa.ui.dashedBorder
import com.byrios.balotaspa.ui.pages.archives.ArchiveRecord
import com.byrios.balotaspa.ui.pages.archives.ArchiveScope
import com.byrios.balotaspa.ui.pages.archives.archiveCreateTicket
import com.byrios.balotaspa.ui.pages.archives.archiveSafeNumber
import com.byrios.balotaspa.ui.pages.archives.readArchivePeriod
import com.byrios.balotaspa.ui.pages.archives.readArchiveSales
import com.byrios.balotaspa.ui.pages.archives.readLegacyArchiveRecords
import com.byrios.balotaspa.ui.pages.archives.readLegacyArchiveResults
import com.byrios.balotaspa.ui.pages.reports.reportEsShortDate
import com.byrios.balotaspa.ui.pages.reports.reportLocaleDate
import com.byrios.balotaspa.ui.pages.ticket.TicketModal
import com.byrios.balotaspa.ui.webText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.composables.icons.lucide.R as LR

private data class ArchiveTicketToShare(val ticket: Ticket, val drawSnapshots: List<Draw>)

/** `new Date(`${date}T00:00:00Z`).toLocaleDateString('es-ES', { day: '2-digit', month: 'short', year: 'numeric', timeZone: 'UTC' })` */
private fun archiveDateLabel(dateString: String): String {
    if (dateString.isEmpty()) return "--"
    val parsed = runCatching { LocalDate.parse(dateString) }.getOrNull() ?: return dateString
    return reportEsShortDate(parsed)
}

@Composable
fun ArchivePage() {
    val user = LocalStore.current.currentUser
    if (user == null || user.id.isBlank() || user.status != "active") return
    key(user.id, user.role) { ArchivePageContent(user) }
}

private data class ArchiveRead<T>(val data: T? = null, val loading: Boolean = true, val error: String? = null)

@Composable
private fun <T> rememberArchiveRead(vararg inputs: Any?, failure: String, load: suspend () -> T): ArchiveRead<T> {
    var state by remember(*inputs) { mutableStateOf(ArchiveRead<T>()) }
    LaunchedEffect(*inputs) {
        state = try {
            ArchiveRead(data = withContext(Dispatchers.Default) { load() }, loading = false)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            android.util.Log.e("ArchivePage", failure, error)
            ArchiveRead(loading = false, error = failure)
        }
    }
    return state
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArchivePageContent(currentUser: AppUser) {
    val store = LocalStore.current
    val users = store.users
    val isCEO = currentUser.role == UserRole.CEO
    val tick = rememberMinuteTick(store.resumeTick)
    val today = remember(tick) { panamaDay() }
    var singleDate by rememberSaveable { mutableStateOf(LocalDate.ofEpochDay(today - 1).toString()) }
    val date = remember(singleDate) { LocalDate.parse(singleDate) }
    val expired = date.toEpochDay() < today
    var selectedUserId by rememberSaveable { mutableStateOf(currentUser.id) }
    val scope = remember(selectedUserId) { ArchiveScope(currentUser, selectedUserId) }
    var selectedArchiveId by rememberSaveable(singleDate, scope.owner) { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val retry: () -> Unit = { attempt++ }

    val periodRead = if (expired) rememberArchiveRead(date, attempt, failure = "No se pudo consultar la fecha del sorteo.") {
        readArchivePeriod(date)
    } else null
    val periodResolved = periodRead != null && !periodRead.loading && periodRead.error == null
    val period = periodRead?.data
    val salesRead = if (periodResolved) rememberArchiveRead(date, scope, attempt, failure = "No se pudieron cargar las ventas archivadas.") {
        readArchiveSales(date, scope, period)
    } else null
    val sales = salesRead?.data
    val selectedEntries = sales?.entries.orEmpty()
    val selectedArchive = selectedEntries.firstOrNull { it.id == selectedArchiveId } ?: selectedEntries.firstOrNull()
    var expandedDrawId by rememberSaveable(date.toEpochDay(), scope.owner, selectedArchive?.id) { mutableStateOf<String?>(null) }
    var ticketToShare by remember(date, scope, selectedArchive?.id) { mutableStateOf<ArchiveTicketToShare?>(null) }
    val legacyRecords = if (selectedArchive != null && period == null) {
        rememberArchiveRead(date, scope, selectedArchive.id, attempt, failure = "No se pudieron cargar los tickets archivados.") {
            readLegacyArchiveRecords(selectedArchive, scope)
        }
    } else null
    val archiveRecords = sales?.recordsByOwner?.get(selectedArchive?.userId) ?: legacyRecords?.data.orEmpty()
    val legacyResults = if (periodResolved && period == null && isCEO) {
        rememberArchiveRead(date, attempt, failure = "No se pudieron cargar los resultados archivados.") { readLegacyArchiveResults(date) }
    } else null
    val archivedResults = period?.archivedResults() ?: legacyResults?.data.orEmpty()
    val loadError = periodRead?.error ?: salesRead?.error

    val accumulated = remember(selectedEntries) {
        var sales = 0.0
        var commission = 0.0
        var prizes = 0.0
        var utility = 0.0
        selectedEntries.forEach {
            sales += archiveSafeNumber(it.totals.totalSales)
            commission += archiveSafeNumber(it.totals.totalCommission)
            prizes += archiveSafeNumber(it.totals.totalPrizes)
            utility += archiveSafeNumber(it.totals.totalUtility)
        }
        listOf(sales, commission, prizes, utility)
    }

    Box(Modifier.fillMaxSize().background(Brand.darkBg)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Filters
            ArchiveCard(verticalSpacing = 12.dp) {
                if (isCEO) {
                    Column {
                        ArchiveLabel("Usuario")
                        val options = buildList<SelectOption> {
                            add(SelectOption("all", "Todos los usuarios"))
                            (listOf(currentUser) + users).distinctBy { it.id }.forEach {
                                add(SelectOption(it.id, "${it.name} · ${it.role.label}"))
                            }
                            if (none { it.value == selectedUserId }) add(SelectOption(selectedUserId, "Usuario archivado"))
                        }
                        WebSelect(
                            value = selectedUserId,
                            options = options,
                            onSelect = { selectedUserId = it },
                            modifier = Modifier.fillMaxWidth(),
                            textStyle = webText(TwSize.xs, FontWeight.Bold, Tw.slate200),
                            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
                Column {
                    ArchiveLabel("Fecha del archivo")
                    val shape = RoundedCornerShape(8.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(Brand.darkBg)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                            .clickable { showDatePicker = true }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            runCatching { reportLocaleDate(LocalDate.parse(singleDate)) }.getOrDefault(singleDate),
                            style = webText(TwSize.xs, FontWeight.Bold, Tw.slate200),
                            modifier = Modifier.weight(1f),
                        )
                        LIcon(LR.drawable.lucide_ic_calendar, size = 14.dp, tint = Tw.slate200)
                    }
                }
            }

            if (periodResolved && (period != null || isCEO)) {
                ArchiveCard(verticalSpacing = 8.dp) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "RESULTADOS ARCHIVADOS",
                            style = webText(TwSize.x9, FontWeight.Black, Tw.slate500, Tracking.widest),
                            modifier = Modifier.weight(1f),
                        )
                        Text(archiveDateLabel(singleDate), style = webText(TwSize.x9, FontWeight.Bold, Tw.slate500))
                    }
                    when {
                        legacyResults?.error != null -> ArchiveError(legacyResults.error, retry)
                        legacyResults?.loading == true -> ArchiveCenteredNote("Cargando resultados...")
                        archivedResults.isEmpty() -> ArchiveCenteredNote("Sin resultados archivados para esta fecha")
                        else -> archivedResults.forEach { ArchivedResultsRow(it) }
                    }
                }
            }

            if (sales != null) ArchiveCard {
                Text(
                    "RESUMEN SELECCIONADO",
                    style = webText(TwSize.x9, FontWeight.Black, Tw.slate500, Tracking.widest),
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ArchiveStat("Ventas", accumulated[0], Color.White, Modifier.weight(1f))
                        ArchiveStat("Comision", accumulated[1], Tw.amber400, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ArchiveStat("Premios", accumulated[2], Tw.rose400, Modifier.weight(1f))
                        ArchiveStat("Utilidad", accumulated[3], Tw.emerald400, Modifier.weight(1f))
                    }
                }
            }

            // Per draw detail
            if (selectedArchive != null) {
                ArchiveCard(verticalSpacing = 8.dp) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "DETALLE POR SORTEO",
                            style = webText(TwSize.x9, FontWeight.Black, Tw.slate500, Tracking.widest),
                            modifier = Modifier.weight(1f),
                        )
                        Text(archiveDateLabel(selectedArchive.businessDate), style = webText(TwSize.x9, FontWeight.Bold, Tw.slate500))
                    }
                    if (isCEO && scope.owner == null) {
                        Text(selectedArchive.userName, style = webText(TwSize.xs, FontWeight.Bold, Color.White))
                    }
                    when {
                        legacyRecords?.error != null -> ArchiveError(legacyRecords.error, retry)
                        legacyRecords?.loading == true -> ArchiveCenteredNote("Cargando sorteos...")
                        selectedArchive.draws.isEmpty() -> ArchiveCenteredNote("Sin detalle por sorteo para esta fecha")
                        else -> selectedArchive.draws.forEach { draw ->
                            val isExpanded = expandedDrawId == draw.id
                            val drawRecords = archiveRecords.filter { record -> record.drawEntries.any { it.drawId == draw.id } }
                            val sectionShape = RoundedCornerShape(8.dp)
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(sectionShape)
                                    .background(Brand.darkBg)
                                    .border(1.dp, Color.White.copy(alpha = 0.10f), sectionShape),
                            ) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { expandedDrawId = if (expandedDrawId == draw.id) null else draw.id }
                                        .padding(10.dp),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        LIcon(
                                            LR.drawable.lucide_ic_chevron_down,
                                            modifier = Modifier.rotate(if (isExpanded) 180f else 0f),
                                            size = 14.dp,
                                            tint = Tw.slate500,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            draw.drawName.uppercase(),
                                            style = webText(TwSize.x11, FontWeight.Black, Color.White),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            "${jsNumberToString(draw.totalTickets)} tickets",
                                            style = webText(TwSize.x9, FontWeight.Bold, Tw.slate500),
                                        )
                                    }
                                    if (draw.results.isNotEmpty()) {
                                        FlowRow(
                                            Modifier.padding(start = 20.dp, top = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            draw.results.forEach { result ->
                                                Text(
                                                    result,
                                                    style = webText(TwSize.x9, FontWeight.Black, Tw.slate900),
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(4.dp))
                                                        .background(Color.White)
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    FlowRow(
                                        Modifier.padding(start = 20.dp, top = 4.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        val style = webText(TwSize.x9, FontWeight.Bold, Tw.slate400)
                                        Text("V $${formatCurrency(draw.totalSales)}", style = style)
                                        Text("C $${formatCurrency(draw.totalCommission)}", style = style)
                                        Text("P $${formatCurrency(draw.totalPrizes)}", style = style)
                                    }
                                }
                                if (isExpanded) {
                                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
                                    Column(Modifier.fillMaxWidth().padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        if (drawRecords.isEmpty()) {
                                            Text(
                                                "No hay tickets para este sorteo.",
                                                style = webText(TwSize.x10, FontWeight.Bold, Tw.slate500),
                                                textAlign = TextAlign.Center,
                                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                            )
                                        } else {
                                            drawRecords.forEach { record ->
                                                ArchiveRecordCard(record, draw.id) {
                                                    ticketToShare = ArchiveTicketToShare(archiveCreateTicket(record), record.drawSnapshots)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            when {
                !expired -> ArchiveCard {
                    ArchiveCenteredNote("Disponible el ${archiveDateLabel(date.plusDays(1).toString())} a las 12:00 a. m. (hora de Panamá).")
                }
                loadError != null -> ArchiveCard { ArchiveError(loadError, retry) }
                sales == null -> Box(Modifier.fillMaxWidth().padding(vertical = 80.dp), contentAlignment = Alignment.Center) {
                    ArchiveRingSpinner()
                }
                selectedEntries.isEmpty() -> Column(
                    Modifier
                        .fillMaxWidth()
                        .alpha(0.4f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .dashedBorder(Color.White.copy(alpha = 0.10f), 16.dp, strokeWidth = 1.dp, dash = 4.dp)
                        .padding(48.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LIcon(LR.drawable.lucide_ic_history, size = 32.dp, tint = Tw.slate600)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        "NO HAY ARCHIVOS PARA ESE FILTRO",
                        style = webText(TwSize.x10, FontWeight.Black, Color.White, Tracking.widest),
                        textAlign = TextAlign.Center,
                    )
                }
                else -> selectedEntries.forEach { entry ->
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier
                            .clip(shape)
                            .background(Brand.cardBg)
                            .border(1.dp, if (selectedArchive?.id == entry.id) Brand.primary else Color.White.copy(alpha = 0.05f), shape)
                            .clickable {
                                selectedArchiveId = entry.id
                                singleDate = entry.businessDate
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Tw.orange400.copy(alpha = 0.10f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            LIcon(LR.drawable.lucide_ic_calendar, size = 18.dp, tint = Tw.orange400)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                "${archiveDateLabel(entry.businessDate)} · ${entry.userName}".uppercase(),
                                style = webText(TwSize.x11, FontWeight.Black, Color.White, Tracking.tight),
                            )
                            Text(
                                "Ventas $${formatCurrency(entry.totals.totalSales)} | Comision $${formatCurrency(entry.totals.totalCommission)}".uppercase(),
                                style = webText(8.sp, FontWeight.Bold, Tw.slate500, Tracking.widest),
                            )
                            Text(
                                "Premios $${formatCurrency(entry.totals.totalPrizes)} | Utilidad $${formatCurrency(entry.totals.totalUtility)}".uppercase(),
                                style = webText(8.sp, FontWeight.Bold, Tw.slate500, Tracking.widest),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showDatePicker) {
        ArchiveDatePicker(
            value = singleDate,
            onDismiss = { showDatePicker = false },
            onSelect = {
                singleDate = it
                showDatePicker = false
            },
        )
    }

    ticketToShare?.let { share ->
        TicketModal(
            ticket = share.ticket,
            onClose = { ticketToShare = null },
            drawSnapshots = share.drawSnapshots,
            useStoredPrizes = true,
        )
    }
}

@Composable
private fun ArchiveCard(verticalSpacing: androidx.compose.ui.unit.Dp = 0.dp, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brand.cardBg)
            .border(1.dp, Color.White.copy(alpha = 0.05f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
    ) { content() }
}

@Composable
private fun ArchiveLabel(text: String) {
    Text(
        text.uppercase(),
        style = webText(TwSize.x9, FontWeight.Black, Tw.slate500, Tracking.widest),
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun ArchiveStat(label: String, value: Double, color: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.05f), shape)
            .padding(8.dp),
    ) {
        Text(label.uppercase(), style = webText(8.sp, FontWeight.Black, Tw.slate500, Tracking.widest))
        Text("$${formatCurrency(value)}", style = webText(TwSize.sm, FontWeight.Black, color))
    }
}

@Composable
private fun ArchiveCenteredNote(text: String) {
    Text(
        text,
        style = webText(TwSize.x10, FontWeight.Bold, Tw.slate500),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
    )
}

@Composable
private fun ArchiveError(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, style = webText(TwSize.xs, FontWeight.Bold, Tw.rose400), textAlign = TextAlign.Center)
        TextButton(onClick = onRetry) { Text("Reintentar", style = webText(TwSize.xs, FontWeight.Bold, Brand.primary)) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArchivedResultsRow(item: ArchivedResults) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brand.darkBg)
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.drawName.uppercase(),
                style = webText(TwSize.x11, FontWeight.Black, Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Text(formatAMPM(item.drawTime).uppercase(), style = webText(TwSize.x9, FontWeight.Bold, Tw.slate500))
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            item.results.forEach { result ->
                Text(
                    result,
                    style = webText(TwSize.x9, FontWeight.Black, Tw.slate900),
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArchiveRecordCard(record: ArchiveRecord, drawId: String, onShare: () -> Unit) {
    val group = record.drawEntries.firstOrNull { it.drawId == drawId } ?: return
    val groupPrize = record.ticketSnapshot.totalPrize?.takeIf { record.drawEntries.size == 1 }
        ?: group.entries.sumOf { it.prize ?: 0.0 }
    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.03f))
            .border(1.dp, Color.White.copy(alpha = 0.05f), shape)
            .padding(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(
                    getCustomerDisplayName(record.ticketSnapshot.customerName, record.ticketSnapshot.sequenceNumber, record.ticketId).uppercase(),
                    style = webText(TwSize.x10, FontWeight.Black, Color.White),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val seller = record.ticketSnapshot.sellerId?.takeIf { it.isNotEmpty() }
                    ?: record.sellerId?.takeIf { it.isNotEmpty() }
                    ?: "---"
                Text(
                    "V:$seller · TX:${record.ticketId.take(8).uppercase()}".uppercase(),
                    style = webText(8.sp, FontWeight.Bold, Tw.slate500),
                )
            }
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("V $${formatCurrency(group.subtotal)}", style = webText(TwSize.x9, FontWeight.Black, Color.White))
                    if (groupPrize > 0) {
                        Text("P $${formatCurrency(groupPrize)}", style = webText(TwSize.x9, FontWeight.Black, Tw.amber300))
                        Text(
                            if (record.ticketSnapshot.isPaid == true) "Pagado" else "Por pagar",
                            style = webText(TwSize.x9, FontWeight.Bold, Tw.slate400),
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.10f))
                        .clickable(onClick = onShare),
                    contentAlignment = Alignment.Center,
                ) {
                    LIcon(LR.drawable.lucide_ic_share_2, size = 14.dp, tint = Tw.slate200)
                }
            }
        }
        FlowRow(
            Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            group.entries.forEach { entry ->
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = Color.White)) { append(formatPlayNumberForDisplay(entry.number, entry.type)) }
                        append(" x${jsNumberToString(entry.pieces)} · $${formatCurrency(entry.amount)}")
                        val prize = entry.prize
                        if (prize != null && prize != 0.0 && !prize.isNaN()) {
                            withStyle(SpanStyle(color = Tw.amber300)) { append(" P $${formatCurrency(prize)}") }
                        }
                    },
                    style = webText(TwSize.x9, FontWeight.Bold, Tw.slate300),
                )
            }
        }
    }
}

/** `w-8 h-8 border-4 border-brand-primary border-t-transparent rounded-full animate-spin` */
@Composable
private fun ArchiveRingSpinner() {
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "archiveSpin")
    val angle by transition.animateFloat(
        0f, 360f,
        androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(1000, easing = androidx.compose.animation.core.LinearEasing),
        ),
        label = "archiveSpinAngle",
    )
    androidx.compose.foundation.Canvas(Modifier.size(32.dp).rotate(angle)) {
        val stroke = 4.dp.toPx()
        drawArc(
            color = Brand.primary,
            startAngle = -45f,
            sweepAngle = 270f,
            useCenter = false,
            topLeft = androidx.compose.ui.geometry.Offset(stroke / 2, stroke / 2),
            size = androidx.compose.ui.geometry.Size(size.width - stroke, size.height - stroke),
            style = androidx.compose.ui.graphics.drawscope.Stroke(stroke),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ArchiveDatePicker(value: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    val initialMillis = remember(value) {
        runCatching { LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
    }
    val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
    val colors = DatePickerDefaults.colors(
        containerColor = Brand.cardBg,
        titleContentColor = Tw.slate400,
        headlineContentColor = Color.White,
        weekdayContentColor = Tw.slate400,
        subheadContentColor = Tw.slate300,
        navigationContentColor = Color.White,
        yearContentColor = Color.White,
        currentYearContentColor = Brand.primary,
        selectedYearContentColor = Color.White,
        selectedYearContainerColor = Brand.primary,
        dayContentColor = Color.White,
        selectedDayContentColor = Color.White,
        selectedDayContainerColor = Brand.primary,
        todayContentColor = Brand.primary,
        todayDateBorderColor = Brand.primary,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val millis = state.selectedDateMillis
                if (millis != null) {
                    onSelect(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toString())
                } else {
                    onDismiss()
                }
            }) { Text("Aceptar", style = webText(TwSize.sm, FontWeight.Bold, Brand.primary)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", style = webText(TwSize.sm, FontWeight.Bold, Tw.slate300)) }
        },
        colors = colors,
    ) {
        DatePicker(state = state, colors = colors)
    }
}
