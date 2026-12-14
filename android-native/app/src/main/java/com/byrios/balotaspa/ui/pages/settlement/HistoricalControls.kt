package com.byrios.balotaspa.ui.pages.settlement

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.ArchivedResults
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.pages.archives.readLegacyArchiveResults
import com.byrios.balotaspa.ui.webText
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class ArchiveRead<T>(val data: T? = null, val error: String? = null)

@Composable
internal fun <T> rememberArchiveRead(vararg inputs: Any?, failure: String, load: suspend () -> T): ArchiveRead<T> {
    var state by remember(*inputs) { mutableStateOf(ArchiveRead<T>()) }
    LaunchedEffect(*inputs) {
        state = try {
            ArchiveRead(data = withContext(Dispatchers.Default) { load() })
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            android.util.Log.e("Liquidaciones", failure, error)
            ArchiveRead(error = failure)
        }
    }
    return state
}

@Composable
internal fun ArchiveError(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, style = webText(TwSize.xs, FontWeight.Bold, Tw.rose400), textAlign = TextAlign.Center)
        TextButton(onClick = onRetry) { Text("Reintentar", style = webText(TwSize.xs, FontWeight.Bold, Brand.primary)) }
    }
}

@Composable
internal fun HistoricalResults(date: LocalDate, scheduled: List<ArchivedResults>?) {
    var expanded by remember(date) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Ocultar resultados" else "Resultados de esta fecha") }
    if (!expanded) return
    val results = scheduled ?: run {
        var attempt by remember { mutableIntStateOf(0) }
        val read = rememberArchiveRead(date, attempt, failure = "No se pudieron cargar los resultados archivados.") {
            readLegacyArchiveResults(date)
        }
        if (read.error != null) {
            ArchiveError(read.error) { attempt++ }
            return
        }
        if (read.data == null) {
            Text("Cargando resultados…", style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400))
            return
        }
        read.data
    }
    if (results.isEmpty()) Text("Sin resultados registrados.", style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400))
    for (item in results) {
        Text("${item.drawName} ${formatAMPM(item.drawTime)}: ${item.results.joinToString(" · ")}",
            modifier = Modifier.padding(8.dp), style = webText(TwSize.sm, FontWeight.Bold, Color.White))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ArchiveDatePicker(value: LocalDate, onDismiss: () -> Unit, onSelect: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = value.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    val colors = DatePickerDefaults.colors(
        containerColor = Brand.cardBg, titleContentColor = Tw.slate400, headlineContentColor = Color.White,
        weekdayContentColor = Tw.slate400, subheadContentColor = Tw.slate300, navigationContentColor = Color.White,
        yearContentColor = Color.White, currentYearContentColor = Brand.primary, selectedYearContentColor = Color.White,
        selectedYearContainerColor = Brand.primary, dayContentColor = Color.White, selectedDayContentColor = Color.White,
        selectedDayContainerColor = Brand.primary, todayContentColor = Brand.primary, todayDateBorderColor = Brand.primary,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(enabled = state.selectedDateMillis != null, onClick = {
                state.selectedDateMillis?.let { onSelect(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate()) }
            }) { Text("Aceptar", style = webText(TwSize.sm, FontWeight.Bold, Brand.primary)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar", style = webText(TwSize.sm, FontWeight.Bold, Tw.slate300)) }
        },
        colors = colors,
    ) { DatePicker(state = state, colors = colors) }
}
