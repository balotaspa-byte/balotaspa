package com.byrios.balotaspa.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.calculateTicketPayoutForDraw
import com.byrios.balotaspa.core.calculateTicketSalesForDraw
import com.byrios.balotaspa.core.canRecordResults
import com.byrios.balotaspa.core.currentDrawDay
import com.byrios.balotaspa.core.getDrawPrizeCount
import com.byrios.balotaspa.core.getDrawPrizeDigits
import com.byrios.balotaspa.core.getEntriesForDraw
import com.byrios.balotaspa.core.getNearestOpenDrawId
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.core.isPendingForResults
import com.byrios.balotaspa.core.rememberMinuteTick
import com.byrios.balotaspa.core.sortDrawsByActivity
import com.byrios.balotaspa.core.sortDrawsChronologically
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.Dialogs
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.PinValidationModal
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.WebPullToRefresh
import com.byrios.balotaspa.ui.pages.results.ResultsActionCard
import com.byrios.balotaspa.ui.pages.results.ResultsDrawCard
import com.byrios.balotaspa.ui.pages.results.ResultsDrawPickerModal
import com.byrios.balotaspa.ui.pages.results.ResultsEditorModal
import com.byrios.balotaspa.ui.pages.results.ResultsStats
import com.byrios.balotaspa.ui.pages.results.ResultsSuccessToast
import com.byrios.balotaspa.ui.webText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val RESULTS_SAVE_ERROR = "No se pudo guardar el resultado en Firestore. Verifica permisos y conexión."

private fun resultsErrorMessage(error: Exception): String =
    error.message?.takeIf { it.isNotEmpty() } ?: RESULTS_SAVE_ERROR

@Composable
fun ResultsPage() {
    val store = LocalStore.current
    val clockTick = rememberMinuteTick(store.resumeTick)
    val scope = rememberCoroutineScope()
    val draws = store.draws
    val tickets = store.tickets
    val settings = store.settings
    val users = store.users
    val isCEO = store.currentUser?.role == UserRole.CEO

    var selectedDrawId by remember { mutableStateOf<String?>(null) }
    var isDrawListOpen by remember { mutableStateOf(false) }
    var isResultEditorOpen by remember { mutableStateOf(false) }
    var isPinModalOpen by remember { mutableStateOf(false) }
    var showSuccess by remember { mutableStateOf(false) }
    var successMessage by remember { mutableStateOf("Resultados guardados") }
    var successDuration by remember { mutableStateOf(2000L) }
    var successKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(successKey) {
        if (successKey > 0) {
            delay(successDuration)
            showSuccess = false
        }
    }

    val drawsPendingResults = remember(draws, tickets, clockTick) {
        sortDrawsChronologically(draws.filter { it.isPendingForResults(tickets) })
    }

    val filteredDraws = remember(draws, tickets, clockTick, isCEO) {
        val visible = draws.filter { draw ->
            hasCompleteDrawResults(draw) || tickets.any { it.drawIds.contains(draw.id) } ||
                (isCEO && draw in drawsPendingResults)
        }
        sortDrawsByActivity(visible, nearestOpenId = getNearestOpenDrawId(draws.filter { it.isActive }))
    }

    val drawFinancials = remember(draws, tickets, settings) {
        draws.associate { draw ->
            val drawTickets = tickets.filter { it.drawIds.contains(draw.id) }
            val totalSales = drawTickets.sumOf { calculateTicketSalesForDraw(it, draw.id) }
            val totalPrizes = if (hasCompleteDrawResults(draw)) {
                drawTickets.sumOf { calculateTicketPayoutForDraw(it, draw, settings) }
            } else 0.0
            draw.id to (totalSales to totalPrizes)
        }
    }

    val selectedDraw: Draw? = draws.firstOrNull { it.id == selectedDrawId }
    val resultCount = selectedDraw?.let { getDrawPrizeCount(it) } ?: 3

    var resultValues by remember(selectedDraw, selectedDraw?.currentDrawDay(), resultCount) {
        mutableStateOf(List(resultCount) { index -> selectedDraw?.results?.getOrNull(index) ?: "" })
    }
    val focusRequesters = remember(selectedDraw, resultCount) { List(resultCount) { FocusRequester() } }

    val stats = remember(selectedDrawId, tickets, draws, users, settings) {
        val id = selectedDrawId
        val draw = draws.firstOrNull { it.id == id }
        if (id == null || draw == null) {
            ResultsStats()
        } else {
            var sales = 0.0
            var prizes = 0.0
            var commission = 0.0
            tickets.filter { it.drawIds.contains(id) }.forEach { ticket ->
                val ticketSales = calculateTicketSalesForDraw(ticket, id)
                sales += ticketSales
                val seller = users.firstOrNull { it.sellerId == ticket.sellerId }
                val rate = seller?.commission ?: settings.commissionRate
                commission += ticketSales * rate
                if (hasCompleteDrawResults(draw)) prizes += calculateTicketPayoutForDraw(ticket, draw, settings)
            }
            ResultsStats(sales, prizes, commission, sales - commission - prizes)
        }
    }

    val totalPieces = remember(selectedDrawId, tickets) {
        val id = selectedDrawId
        if (id == null) 0.0 else tickets.filter { it.drawIds.contains(id) }.sumOf { ticket ->
            getEntriesForDraw(ticket, id).filter { it.type == GameType.CHANCE }.sumOf { it.pieces }
        }
    }

    fun handleResultInput(index: Int, value: String) {
        val requiredDigits = selectedDraw?.let { getDrawPrizeDigits(it, index) } ?: 2
        val clean = value.filter { it in '0'..'9' }.take(requiredDigits)
        resultValues = resultValues.mapIndexed { resultIndex, result -> if (resultIndex == index) clean else result }
        if (clean.length == requiredDigits && index + 1 < resultCount) {
            runCatching { focusRequesters.getOrNull(index + 1)?.requestFocus() }
        }
    }

    fun showToast(message: String, duration: Long) {
        successMessage = message
        successDuration = duration
        showSuccess = true
        successKey++
    }

    fun handleSave() {
        val drawId = selectedDrawId
        if (!isCEO || drawId == null) return
        val results = resultValues.take(resultCount)
        val valid = results.size == resultCount && results.withIndex().all { (index, result) ->
            result.length == (selectedDraw?.let { getDrawPrizeDigits(it, index) } ?: 2)
        }
        if (!valid) return
        scope.launch {
            try {
                store.setResults(drawId, results)
                selectedDrawId = null
                isResultEditorOpen = false
                showToast("Resultados guardados", 2000L)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Dialogs.alert(resultsErrorMessage(error))
            }
        }
    }

    fun confirmDelete() {
        val drawId = selectedDrawId
        if (!isCEO || drawId == null) return
        scope.launch {
            try {
                store.removeResults(drawId)
                resultValues = List(resultCount) { "" }
                selectedDrawId = null
                isResultEditorOpen = false
                isPinModalOpen = false
                showToast("Resultados eliminados", 2500L)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                Dialogs.alert(resultsErrorMessage(error))
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Brand.darkBg)) {
        WebPullToRefresh(onRefresh = { store.softRefresh() }, modifier = Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 96.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    Modifier.widthIn(max = 448.dp).fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (isCEO) {
                        ResultsActionCard(onClick = { isDrawListOpen = true })
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "SORTEO EN CURSO",
                            style = webText(9.sp, FontWeight.Black, Tw.slate500, 0.2.em),
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            filteredDraws.forEach { draw ->
                                val financials = drawFinancials[draw.id]
                                val prizesExceedSales = financials != null && financials.second > financials.first
                                val hasResults = hasCompleteDrawResults(draw)
                                ResultsDrawCard(
                                    draw = draw,
                                    hasResults = hasResults,
                                    prizesExceedSales = prizesExceedSales,
                                    selected = selectedDrawId == draw.id,
                                    canEdit = isCEO && (if (hasResults) draw.canRecordResults() else draw in drawsPendingResults),
                                    onOpenEditor = {
                                        selectedDrawId = draw.id
                                        isResultEditorOpen = true
                                    },
                                    onDelete = {
                                        selectedDrawId = draw.id
                                        isPinModalOpen = true
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        ResultsSuccessToast(
            visible = showSuccess,
            message = successMessage,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 43.dp),
        )
    }

    if (isCEO && isResultEditorOpen && selectedDraw != null &&
        (selectedDraw in drawsPendingResults || hasCompleteDrawResults(selectedDraw))) {
        ResultsEditorModal(
            draw = selectedDraw,
            canPublish = selectedDraw.canRecordResults(),
            resultValues = resultValues,
            resultCount = resultCount,
            totalPieces = totalPieces,
            stats = stats,
            focusRequesters = focusRequesters,
            onValueChange = ::handleResultInput,
            onClose = {
                selectedDrawId = null
                isResultEditorOpen = false
            },
            onSave = ::handleSave,
            onDelete = {
                isResultEditorOpen = false
                isPinModalOpen = true
            },
        )
    }

    if (isCEO && isDrawListOpen) {
        ResultsDrawPickerModal(
            draws = drawsPendingResults,
            selectedDrawId = selectedDrawId,
            onSelect = { draw ->
                selectedDrawId = draw.id
                isResultEditorOpen = true
                isDrawListOpen = false
            },
            onClose = { isDrawListOpen = false },
        )
    }

    if (isPinModalOpen) {
        PinValidationModal(
            expectedPin = store.currentUser?.pin,
            onClose = { isPinModalOpen = false },
            onSuccess = ::confirmDelete,
            title = "Eliminar Resultados",
            description = "Confirma tu PIN para eliminar los resultados de este sorteo.",
        )
    }
}
