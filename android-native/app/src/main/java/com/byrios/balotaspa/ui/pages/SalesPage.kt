package com.byrios.balotaspa.ui.pages

import android.util.Log
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.byrios.balotaspa.core.ChancePrice
import com.byrios.balotaspa.core.DrawEntryGroup
import com.byrios.balotaspa.core.DrawStatus
import com.byrios.balotaspa.core.Entry
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.ServerTime
import com.byrios.balotaspa.core.StoreException
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.buildDrawEntries
import com.byrios.balotaspa.core.getEntriesForDraw
import com.byrios.balotaspa.core.isChanceSale
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.formatPlayNumberForDisplay
import com.byrios.balotaspa.core.fromCents
import com.byrios.balotaspa.core.generateId
import com.byrios.balotaspa.core.getCurrentTimeMinutes
import com.byrios.balotaspa.core.getCustomerDisplayName
import com.byrios.balotaspa.core.getDrawStatus
import com.byrios.balotaspa.core.currentDrawDay
import com.byrios.balotaspa.core.isRegularDraw
import com.byrios.balotaspa.core.jsNumberToString
import com.byrios.balotaspa.core.jsParseInt
import com.byrios.balotaspa.core.rememberMinuteTick
import com.byrios.balotaspa.core.sortDrawsByTime
import com.byrios.balotaspa.core.toCents
import com.byrios.balotaspa.core.toFixed2
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.Dialogs
import com.byrios.balotaspa.ui.KeypadButton
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebButton
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebPullToRefresh
import com.byrios.balotaspa.ui.noRippleClick
import com.byrios.balotaspa.ui.pages.sales.QuickPasteModal
import com.byrios.balotaspa.ui.pages.sales.SaleCustomerModal
import com.byrios.balotaspa.ui.pages.ticket.TicketModal
import com.byrios.balotaspa.ui.webText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

private enum class SalesInputTarget { NUMBER, AMOUNT }

private const val SALES_TAG = "SalesPage"

private val SalesYellow500 = Color(0xFFEAB308)

private fun salesText(
    size: TextUnit,
    weight: FontWeight,
    color: Color = Color.White,
    tracking: TextUnit = Tracking.normal,
    leadingNone: Boolean = false,
): TextStyle {
    val base = webText(size, weight, color, tracking)
    return if (leadingNone) base.copy(lineHeight = size) else base
}

private fun salesSanitizeEntry(entry: Entry): Entry = Entry(
    id = generateId(),
    number = entry.number,
    amount = entry.amount,
    pieces = entry.pieces,
    type = entry.type,
    status = "pending",
    priceId = entry.priceId?.takeIf { it.isNotEmpty() },
)

private fun salesResolvePrice(prices: List<ChancePrice>, selectedId: String?): ChancePrice? =
    prices.firstOrNull { it.id == selectedId } ?: prices.firstOrNull { it.isDefault == true } ?: prices.firstOrNull()

/** Port of src/components/SalesPanel.tsx. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SalesPage() {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    val draws = store.draws
    val settings = store.settings
    val chancePrices = settings.chancePrices
    val editingTicket = store.editingTicket
    val clockTick = rememberMinuteTick(store.resumeTick)

    val activeDraws = remember(draws, clockTick) {
        val now = getCurrentTimeMinutes()
        sortDrawsByTime(draws.filter { (it.scheduleDays != null || now >= 5) && it.isActive && isRegularDraw(it) && getDrawStatus(it) == DrawStatus.OPEN })
    }

    val editingDrawId = store.editingDrawIds?.singleOrNull()
    val mainDraw = if (editingTicket == null) activeDraws.singleOrNull() else activeDraws.find { it.id == editingDrawId }
    var isCustomerModalOpen by remember { mutableStateOf(false) }
    var isQuickPasteOpen by remember { mutableStateOf(false) }
    var isInverted by remember { mutableStateOf(false) }

    var activeInput by remember { mutableStateOf(SalesInputTarget.NUMBER) }
    var numberInput by remember { mutableStateOf("") }
    var amountInput by remember { mutableStateOf("1") }

    var drawEntryMap by remember { mutableStateOf<Map<String, List<Entry>>>(emptyMap()) }
    var editingEntryId by remember { mutableStateOf<String?>(null) }
    var showTicket by remember { mutableStateOf(false) }
    var lastTicket by remember { mutableStateOf<Ticket?>(null) }
    var prefilledCustomerName by remember { mutableStateOf("") }
    var isProcessingSale by remember { mutableStateOf(false) }
    val saleSubmissionLock = remember { booleanArrayOf(false) }

    var selectedPriceId by remember { mutableStateOf<String?>(null) }
    var isPriceSelectorOpen by remember { mutableStateOf(false) }

    LaunchedEffect(chancePrices, selectedPriceId) {
        if (selectedPriceId == null && chancePrices.isNotEmpty()) {
            selectedPriceId = (chancePrices.firstOrNull { it.isDefault == true } ?: chancePrices[0]).id
        }
    }

    val price = salesResolvePrice(chancePrices, selectedPriceId)
    val currentPricePerUnit = price?.value ?: settings.pricePerTime

    LaunchedEffect(mainDraw?.id, mainDraw?.currentDrawDay(), settings.saleLimits.shared, store.resumeTick) {
        mainDraw?.id?.let { store.refreshSharedSaleCounter(it) }
    }

    fun handleQuickPaste(entries: List<Entry>) {
        val draw = mainDraw
        if (draw == null || !isChanceSale(entries)) {
            Dialogs.alert("Se requiere un sorteo abierto y chances de dos cifras.")
            return
        }
        val next = drawEntryMap[draw.id].orEmpty().toMutableList()
        for (entry in entries) {
            val index = next.indexOfFirst { it.number == entry.number && it.priceId == entry.priceId }
            if (index < 0) next.add(salesSanitizeEntry(entry))
            else next[index] = next[index].copy(pieces = next[index].pieces + entry.pieces, amount = toFixed2(next[index].amount + entry.amount))
        }
        val limitCheck = store.checkDraftSaleLimits(draw.id, next)
        if (!limitCheck.success) {
            Dialogs.alert(limitCheck.message ?: "Se alcanzó el límite de ventas de este sorteo.")
            return
        }
        drawEntryMap = mapOf(draw.id to next)
        isQuickPasteOpen = false
    }

    val reused = store.reusedTicket
    LaunchedEffect(reused) {
        if (reused == null) return@LaunchedEffect
        store.reusedTicket = null
        when {
            mainDraw == null -> Dialogs.alert("Se requiere un único sorteo abierto para reutilizar la jugada.")
            !isChanceSale(reused.entries) -> Dialogs.alert("Solo se pueden reutilizar jugadas de chance de dos cifras.")
            else -> drawEntryMap = mapOf(mainDraw.id to reused.entries.map(::salesSanitizeEntry))
        }
    }

    LaunchedEffect(editingTicket, editingDrawId) {
        if (editingTicket != null && editingDrawId != null) {
            prefilledCustomerName = editingTicket.customerName
            drawEntryMap = mapOf(editingDrawId to getEntriesForDraw(editingTicket, editingDrawId))
        }
    }

    LaunchedEffect(activeDraws) {
        if (store.editingTicket != null) return@LaunchedEffect
        val openIds = activeDraws.map { it.id }.toSet()
        val current = drawEntryMap
        val closedWithPlays = current.keys.filter { it !in openIds && (current[it] ?: emptyList()).isNotEmpty() }
        if (closedWithPlays.isEmpty()) return@LaunchedEffect
        val names = closedWithPlays.joinToString(", ") { drawId ->
            store.draws.firstOrNull { it.id == drawId }?.name?.takeIf { it.isNotEmpty() } ?: "Sorteo"
        }
        drawEntryMap = drawEntryMap.filterKeys { it !in closedWithPlays }
        Dialogs.alert("El sorteo $names cerró. Sus jugadas se quitaron de la venta.")
    }

    fun handleKeypadPress(value: String) {
        if (mainDraw == null || value == ".") return
        val maxDigits = 2
        if (activeInput == SalesInputTarget.NUMBER) {
            if (numberInput.length < maxDigits) {
                val nextValue = numberInput + value
                numberInput = nextValue
                if (nextValue.length == maxDigits) {
                    val amountAtPress = amountInput
                    scope.launch {
                        delay(100)
                        activeInput = SalesInputTarget.AMOUNT
                        if (amountAtPress == "1") amountInput = ""
                    }
                }
            }
        } else {
            val prev = amountInput
            amountInput = if (prev == "0" || prev.isEmpty()) value else prev + value
        }
    }

    fun handleBackspace() {
        if (activeInput == SalesInputTarget.NUMBER) numberInput = numberInput.dropLast(1)
        else amountInput = amountInput.dropLast(1)
    }

    fun handleReset() {
        numberInput = ""
        amountInput = "1"
        activeInput = SalesInputTarget.NUMBER
        editingEntryId = null
    }

    fun handleEditEntry(entry: Entry) {
        editingEntryId = entry.id
        numberInput = entry.number
        amountInput = jsNumberToString(entry.pieces)
        if (!entry.priceId.isNullOrEmpty()) selectedPriceId = entry.priceId
        activeInput = SalesInputTarget.AMOUNT
    }

    fun handleRemoveEntryForDraw(drawId: String, entryId: String?) {
        drawEntryMap = drawEntryMap + (drawId to (drawEntryMap[drawId] ?: emptyList()).filter { it.id != entryId })
        if (editingEntryId == entryId) handleReset()
    }

    fun handleAddEntry() {
        val draw = mainDraw ?: return
        if (numberInput.length != 2) return
        val pieces = amountInput.toLongOrNull()?.takeIf { it > 0 }?.toDouble() ?: return
        if (price == null) {
            Dialogs.alert("Configura un precio de chance antes de vender.")
            return
        }
        val entry = Entry(id = editingEntryId ?: generateId(), number = numberInput, type = GameType.CHANCE,
            pieces = pieces, amount = toFixed2(pieces * price.value), priceId = price.id, status = "pending")
        val entries = drawEntryMap[draw.id].orEmpty().toMutableList()
        val index = if (editingEntryId != null) entries.indexOfFirst { it.id == editingEntryId }
            else entries.indexOfFirst { it.number == entry.number && it.priceId == entry.priceId }
        if (index < 0) entries.add(entry)
        else if (editingEntryId != null) entries[index] = entry
        else entries[index] = entries[index].copy(pieces = entries[index].pieces + pieces, amount = toFixed2(entries[index].amount + entry.amount))
        val limitCheck = store.checkDraftSaleLimits(draw.id, entries)
        if (!limitCheck.success) {
            Dialogs.alert(limitCheck.message ?: "Se alcanzó el límite de ventas de este sorteo.")
            return
        }
        drawEntryMap = mapOf(draw.id to entries)
        handleReset()
    }

    val previewGroups = remember(draws, drawEntryMap) {
        sortDrawsByTime(draws.filter { (drawEntryMap[it.id] ?: emptyList()).isNotEmpty() }).map { draw ->
            val groupEntries = drawEntryMap[draw.id] ?: emptyList()
            DrawEntryGroup(
                drawId = draw.id,
                drawName = draw.name,
                entries = groupEntries,
                subtotal = fromCents(groupEntries.sumOf { toCents(it.amount) }),
            )
        }
    }
    val totalAmount = fromCents(previewGroups.sumOf { toCents(it.subtotal) })
    val hasEntries = previewGroups.isNotEmpty()
    val totalLinesInCart = previewGroups.sumOf { it.entries.size }

    fun handleOpenCustomerModal() {
        if (!hasEntries) return
        isCustomerModalOpen = true
    }

    fun handleCancelPlay() {
        drawEntryMap = emptyMap()
        handleReset()
        editingEntryId = null
        store.editingTicket = null
        prefilledCustomerName = ""
    }

    suspend fun handleGenerateTicket(customerName: String) {
        if (isProcessingSale || saleSubmissionLock[0]) return
        saleSubmissionLock[0] = true
        isProcessingSale = true
        try {
            val currentMap = drawEntryMap
            if (mainDraw == null || getDrawStatus(mainDraw) != DrawStatus.OPEN || !isChanceSale(currentMap[mainDraw.id].orEmpty())) {
                Dialogs.alert("Se requiere un sorteo abierto con jugadas de chance.")
                return
            }
            val validDrawIds = listOf(mainDraw.id)
            val allDrawNames = validDrawIds.map { id -> store.draws.firstOrNull { it.id == id }?.name ?: "" }
            val entryMap = validDrawIds.associateWith { drawId -> (currentMap[drawId] ?: emptyList()).map(::salesSanitizeEntry) }
            val drawEntries = buildDrawEntries(validDrawIds, allDrawNames, entryMap)
            val total = toFixed2(drawEntries.sumOf { it.subtotal })
            val rate = store.currentUser?.commission ?: settings.commissionRate
            val flatEntries = drawEntries.flatMap { group -> group.entries.map { it.copy() } }
            val editing = store.editingTicket

            if (editing != null) {
                val updatedTicket = editing.copy(
                    drawIds = validDrawIds,
                    drawNames = allDrawNames,
                    drawEntries = drawEntries,
                    entries = flatEntries,
                    total = total,
                    commission = toFixed2(total * rate),
                    commissionRateApplied = rate,
                    customerName = customerName.trim().ifEmpty { editing.customerName },
                )
                lastTicket = store.updateTicket(editing.id, updatedTicket)
            } else {
                val sequence = store.nextTicketSequence
                val newTicket = Ticket(
                    id = generateId(),
                    drawIds = validDrawIds,
                    drawNames = allDrawNames,
                    drawEntries = drawEntries,
                    entries = flatEntries,
                    total = total,
                    commission = toFixed2(total * rate),
                    commissionRateApplied = rate,
                    timestamp = ServerTime.now(),
                    customerName = customerName.trim().ifEmpty { getCustomerDisplayName("", sequence) },
                    sequenceNumber = sequence,
                    sellerName = store.currentUser?.name?.takeIf { it.isNotEmpty() } ?: "Vendedor",
                )
                lastTicket = store.addTicket(newTicket)
                store.incrementSequence()
            }

            showTicket = true
            store.editingTicket = null
            drawEntryMap = emptyMap()
            prefilledCustomerName = ""
            isCustomerModalOpen = false
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Log.e(SALES_TAG, "Error al registrar la venta", error)
            Dialogs.alert(
                (error as? StoreException)?.message?.takeIf { it.isNotBlank() }
                    ?: "La venta no pudo ser registrada. Por favor, intente de nuevo.",
            )
        } finally {
            saleSubmissionLock[0] = false
            isProcessingSale = false
        }
    }

    val selectedPriceName = chancePrices.firstOrNull { it.id == selectedPriceId }?.name ?: "Precio"

    // ------------------------------------------------------------------ UI

    Box(Modifier.fillMaxSize()) {
        WebPullToRefresh(onRefresh = { store.refresh() }, modifier = Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 16.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().height(40.dp).background(Brand.cardBg, RoundedCornerShape(12.dp)).padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LIcon(LR.drawable.lucide_ic_calendar, size = 16.dp, tint = Brand.strong)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("SORTEO ACTIVO · CHANCE", style = salesText(TwSize.x9, FontWeight.Bold, tracking = Tracking.wider))
                        Text(mainDraw?.let { "${it.name} ${formatAMPM(it.drawTime)}" } ?:
                            if (activeDraws.size > 1) "Deja un solo sorteo activo en Configuración" else "Sin sorteo abierto",
                            style = salesText(13.sp, FontWeight.Bold))
                    }
                }
                Spacer(Modifier.height(8.dp))

                // Inputs
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val numberActive = activeInput == SalesInputTarget.NUMBER
                    val cardShape = RoundedCornerShape(16.dp)
                    Column(
                        Modifier
                            .weight(1f)
                            .height(80.dp)
                            .clip(cardShape)
                            .background(if (numberActive) Brand.primary.copy(alpha = 0.10f) else Brand.cardBg)
                            .border(2.dp, if (numberActive) Brand.primary else Color.Transparent, cardShape)
                            .noRippleClick { activeInput = SalesInputTarget.NUMBER },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("NÚMERO", style = salesText(TwSize.xs, FontWeight.Bold, tracking = Tracking.wider))
                        Spacer(Modifier.height(4.dp))
                        Text(numberInput.ifEmpty { "--" }, style = salesText(TwSize.x3l, FontWeight.Black, tracking = Tracking.widest, leadingNone = true))
                        val remaining = if (mainDraw != null && numberInput.length == 2) {
                            store.remainingSalePieces(
                                mainDraw.id,
                                numberInput,
                                drawEntryMap[mainDraw.id].orEmpty().filter { it.id != editingEntryId },
                            )
                        } else {
                            null
                        }
                        if (remaining != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                if (remaining <= 0.0) "BLOQUEADO" else "Disponible: ${jsNumberToString(remaining)}",
                                style = salesText(TwSize.x10, FontWeight.Bold, if (remaining <= 0.0) Tw.rose400 else Tw.emerald400, Tracking.tight),
                            )
                        }
                    }

                    val amountActive = activeInput == SalesInputTarget.AMOUNT
                    Column(
                        Modifier
                            .weight(1f)
                            .height(80.dp)
                            .clip(cardShape)
                            .background(if (amountActive) Brand.primary.copy(alpha = 0.10f) else Brand.cardBg)
                            .border(2.dp, if (amountActive) Brand.primary else Color.Transparent, cardShape)
                            .noRippleClick {
                                activeInput = SalesInputTarget.AMOUNT
                                if (amountInput == "1") amountInput = ""
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "PIEZAS",
                                style = salesText(TwSize.xs, FontWeight.Bold, tracking = Tracking.wider),
                            )
                            if (chancePrices.size > 1) {
                                Spacer(Modifier.width(6.dp))
                                SalesPriceSelector(
                                    prices = chancePrices,
                                    selectedPriceId = selectedPriceId,
                                    selectedName = selectedPriceName,
                                    isOpen = isPriceSelectorOpen,
                                    onToggle = { isPriceSelectorOpen = !isPriceSelectorOpen },
                                    onSelect = {
                                        selectedPriceId = it
                                        isPriceSelectorOpen = false
                                    },
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(amountInput, style = salesText(TwSize.x3l, FontWeight.Black, leadingNone = true))
                        Spacer(Modifier.height(4.dp))
                        Text("Total: $" + formatCurrency((jsParseInt(amountInput) ?: 0L) * currentPricePerUnit),
                            style = salesText(TwSize.x10, FontWeight.Bold, tracking = Tracking.tight))
                    }
                }

                // Keypad
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, start = 4.dp, end = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9")).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.forEach { digit ->
                                KeypadButton(Modifier.weight(1f), onClick = { handleKeypadPress(digit) }) {
                                    Text(digit, style = salesText(TwSize.lg, FontWeight.Bold))
                                }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        KeypadButton(Modifier.weight(1f), onClick = { handleKeypadPress(".") }) {
                            Text(".", style = salesText(TwSize.lg, FontWeight.Bold))
                        }
                        KeypadButton(Modifier.weight(1f), onClick = { handleKeypadPress("0") }) {
                            Text("0", style = salesText(TwSize.lg, FontWeight.Bold))
                        }
                        KeypadButton(Modifier.weight(1f), onClick = { handleBackspace() }) {
                            LIcon(LR.drawable.lucide_ic_delete, size = 24.dp, tint = Brand.primary)
                        }
                    }
                }

                // Reset
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 4.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val resetInteraction = remember { MutableInteractionSource() }
                    val resetPressed by resetInteraction.collectIsPressedAsState()
                    val resetRotation by animateFloatAsState(if (resetPressed) -180f else 0f, tween(300), label = "reset")
                    Box(
                        Modifier
                            .rotate(resetRotation)
                            .clickable(interactionSource = resetInteraction, indication = null) { handleReset() },
                    ) {
                        LIcon(LR.drawable.lucide_ic_rotate_ccw, size = 20.dp, tint = Tw.red500)
                    }
                }

                Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                    WebButton(
                        text = if (editingEntryId != null) "Guardar Cambios" else "Agregar al Ticket",
                        onClick = ::handleAddEntry,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = numberInput.isNotEmpty() && mainDraw != null,
                        height = 56.dp,
                        shape = RoundedCornerShape(16.dp),
                        background = SalesYellow500,
                        contentColor = Color.Black,
                        textSize = TwSize.sm,
                        icon = if (editingEntryId != null) LR.drawable.lucide_ic_check else LR.drawable.lucide_ic_plus,
                        weight = FontWeight.Black,
                        tracking = Tracking.normal,
                        uppercase = false,
                        iconSize = 18.dp,
                    )

                    if (hasEntries) {
                        Spacer(Modifier.height(16.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "JUGADAS DEL TICKET",
                                style = salesText(TwSize.xs, FontWeight.Black, tracking = Tracking.widest),
                            )
                            Text(
                                "$totalLinesInCart LÍNEAS",
                                style = salesText(TwSize.xs, FontWeight.Black, tracking = Tracking.widest),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 280.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(bottom = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            previewGroups.forEach { group ->
                                key(group.drawId) {
                                    val groupShape = RoundedCornerShape(12.dp)
                                    Column(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(groupShape)
                                            .background(Brand.cardBg)
                                            .border(1.dp, Color.White.copy(alpha = 0.05f), groupShape)
                                            .padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                group.drawName.uppercase(),
                                                style = salesText(TwSize.sm, FontWeight.Bold, Tw.slate200, Tracking.wide),
                                                modifier = Modifier.weight(1f, fill = false),
                                            )
                                            Text("\$${formatCurrency(group.subtotal)}", style = salesText(TwSize.sm, FontWeight.Bold))
                                        }
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            group.entries.forEachIndexed { index, entry ->
                                                key(entry.id ?: "idx-$index") {
                                                    SalesCartEntry(
                                                        entry = entry,
                                                        isEditing = entry.id != null && editingEntryId == entry.id,
                                                        priceName = if (entry.type == GameType.CHANCE) {
                                                            chancePrices.firstOrNull { it.id == entry.priceId }?.name
                                                        } else {
                                                            null
                                                        },
                                                        onEdit = { handleEditEntry(entry) },
                                                        onRemove = { handleRemoveEntryForDraw(group.drawId, entry.id) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        WebButton(
                            text = "Pegado Rápido",
                            onClick = { isQuickPasteOpen = true },
                            enabled = mainDraw != null,
                            modifier = Modifier.weight(1f),
                            height = 48.dp,
                            shape = RoundedCornerShape(12.dp),
                            background = Brand.cardBg,
                            contentColor = Color.White,
                            textSize = TwSize.xs,
                            icon = LR.drawable.lucide_ic_zap,
                            iconSize = 14.dp,
                            border = Color.White.copy(alpha = 0.05f),
                            tracking = Tracking.wider,
                        )
                        if (hasEntries) {
                            WebButton(
                                text = "Cancelar Venta",
                                onClick = { handleCancelPlay() },
                                modifier = Modifier.weight(1f),
                                height = 48.dp,
                                shape = RoundedCornerShape(12.dp),
                                background = Tw.red500.copy(alpha = 0.10f),
                                contentColor = Tw.red300,
                                textSize = TwSize.xs,
                                border = Tw.red400.copy(alpha = 0.25f),
                                tracking = Tracking.widest,
                            )
                        }
                    }

                    if (hasEntries) {
                        Spacer(Modifier.height(12.dp))
                        SalesTotalBar(
                            totalAmount = totalAmount,
                            isEditing = editingTicket != null,
                            isProcessing = isProcessingSale,
                            sellEnabled = mainDraw != null && !isProcessingSale,
                            onCancel = { handleCancelPlay() },
                            onSell = { handleOpenCustomerModal() },
                        )
                    }
                }
            }
        }
    }

    QuickPasteModal(
        isOpen = isQuickPasteOpen,
        onClose = { isQuickPasteOpen = false },
        onConfirm = ::handleQuickPaste,
        gameMode = GameType.CHANCE,
        requiredDigits = 2,
        unitPrice = null,
        chancePrice = price,
        isInverted = isInverted,
        setIsInverted = { isInverted = it },
    )
    SaleCustomerModal(
        isOpen = isCustomerModalOpen,
        onClose = { isCustomerModalOpen = false },
        onConfirm = { name -> handleGenerateTicket(name) },
        isSubmitting = isProcessingSale,
        initialName = prefilledCustomerName,
        previewGroups = previewGroups,
        totalAmount = totalAmount,
        isEditing = editingTicket != null,
        isDrawOpen = mainDraw != null,
    )
    val ticketToShow = lastTicket
    if (showTicket && ticketToShow != null) {
        TicketModal(ticket = ticketToShow, onClose = { showTicket = false }, saleConfirmation = true)
    }

}

@Composable
private fun SalesPriceSelector(
    prices: List<ChancePrice>,
    selectedPriceId: String?,
    selectedName: String,
    isOpen: Boolean,
    onToggle: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val density = LocalDensity.current
    var heightPx by remember { mutableIntStateOf(0) }
    Box(Modifier.onSizeChanged { heightPx = it.height }) {
        Row(
            Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(Tw.slate700.copy(alpha = 0.5f))
                .noRippleClick(onClick = onToggle)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(selectedName, style = salesText(TwSize.x10, FontWeight.Bold, Tw.slate300), maxLines = 1)
            Spacer(Modifier.width(4.dp))
            LIcon(LR.drawable.lucide_ic_chevron_down, size = 12.dp, tint = Tw.slate300)
        }
        if (isOpen) {
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(0, heightPx + with(density) { 4.dp.roundToPx() }),
                properties = PopupProperties(focusable = false),
            ) {
                val shape = RoundedCornerShape(8.dp)
                Column(
                    Modifier
                        .width(96.dp)
                        .clip(shape)
                        .background(Tw.slate900)
                        .border(1.dp, Tw.slate700, shape)
                        .padding(4.dp),
                ) {
                    prices.forEach { price ->
                        val selected = selectedPriceId == price.id
                        Text(
                            price.name,
                            style = salesText(TwSize.xs, FontWeight.Bold, if (selected) Tw.violet950 else Tw.slate300),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (selected) Color.White else Color.Transparent)
                                .clickable { onSelect(price.id) }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SalesCartEntry(
    entry: Entry,
    isEditing: Boolean,
    priceName: String?,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
) {
    WebClickable(
        modifier = Modifier
            .widthIn(min = 80.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (isEditing) SalesYellow500.copy(alpha = 0.10f) else Color.Transparent)
            .padding(horizontal = if (isEditing) 8.dp else 0.dp, vertical = 2.dp),
        pressedScale = 0.98f,
        onClick = onEdit,
    ) {
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    formatPlayNumberForDisplay(entry.number, entry.type),
                    style = salesText(
                        TwSize.base,
                        FontWeight.Bold,
                        if (isEditing) Tw.yellow400 else Color.White,
                        Tracking.wider,
                        leadingNone = true,
                    ),
                )
                Spacer(Modifier.width(6.dp))
                Box(Modifier.noRippleClick(onClick = onRemove)) {
                    LIcon(LR.drawable.lucide_ic_delete, size = 10.dp, tint = Tw.slate600)
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("x${jsNumberToString(entry.pieces)} ", style = salesText(TwSize.xs, FontWeight.Normal, leadingNone = true))
                if (priceName != null) {
                    Text("($priceName) ", style = salesText(TwSize.x9, FontWeight.Normal, leadingNone = true))
                }
                Text(
                    "\$${formatCurrency(entry.amount)}",
                    style = salesText(TwSize.xs, FontWeight.SemiBold, leadingNone = true),
                )
            }
        }
    }
}

@Composable
private fun SalesTotalBar(
    totalAmount: Double,
    isEditing: Boolean,
    isProcessing: Boolean,
    sellEnabled: Boolean,
    onCancel: () -> Unit,
    onSell: () -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val progress by animateFloatAsState(if (shown) 1f else 0f, tween(250), label = "totalBar")
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = progress
                translationY = (1f - progress) * 12.dp.toPx()
            }
            .clip(shape)
            .background(Brand.primary)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.15f))
                    .padding(8.dp),
            ) {
                LIcon(LR.drawable.lucide_ic_ticket, size = 18.dp, tint = Color.White)
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    "TOTAL A PAGAR",
                    style = salesText(TwSize.x10, FontWeight.Bold, Color.Black.copy(alpha = 0.70f), Tracking.wider),
                )
                Text(
                    "\$${formatCurrency(totalAmount)}",
                    style = salesText(TwSize.lg, FontWeight.Black).copy(lineHeight = TwSize.lg * 1.25f),
                    maxLines = 1,
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (isEditing) {
                WebButton(
                    text = "Cancelar",
                    onClick = onCancel,
                    height = 40.dp,
                    shape = RoundedCornerShape(8.dp),
                    background = Color.Black.copy(alpha = 0.15f),
                    contentColor = Color.White,
                    textSize = TwSize.x10,
                    tracking = Tracking.normal,
                    uppercase = false,
                )
            }
            WebButton(
                text = if (isProcessing) "Procesando..." else if (isEditing) "Actualizar" else "Vender",
                onClick = onSell,
                enabled = sellEnabled,
                height = 40.dp,
                shape = RoundedCornerShape(8.dp),
                background = Color.White,
                contentColor = Tw.violet950,
                textSize = TwSize.sm,
                tracking = Tracking.normal,
                uppercase = false,
            )
        }
    }
}
