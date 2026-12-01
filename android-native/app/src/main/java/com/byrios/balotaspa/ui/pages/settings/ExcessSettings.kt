package com.byrios.balotaspa.ui.pages.settings

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.StoreException
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.sortDrawsChronologically
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebInput
import com.byrios.balotaspa.ui.webText
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

/** Port of ExcessSettingsSection.tsx. */
@Composable
internal fun SettingsExcessSection() {
    val draws = LocalStore.current.draws
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            "EXCEDENTES",
            style = webText(TwSize.sm, FontWeight.Black, Color.White, Tracking.widest),
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        Text(
            "El límite es informativo y no restringe las ventas. Déjalo vacío para desactivarlo.",
            style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400),
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        sortDrawsChronologically(draws).forEach { draw ->
            androidx.compose.runtime.key(draw.id) { ExcessDrawRow(draw) }
        }
        if (draws.isEmpty()) {
            Text(
                "No hay sorteos configurados.",
                style = webText(TwSize.xs, FontWeight.Normal, Tw.slate500),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
            )
        }
    }
}

private fun excessThresholdText(value: Double?): String = if (value == null) "" else settingsJsNumber(value)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExcessDrawRow(draw: Draw) {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    var value by remember { mutableStateOf(excessThresholdText(draw.excessThreshold)) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    LaunchedEffect(draw.excessThreshold) { value = excessThresholdText(draw.excessThreshold) }

    fun save() {
        val threshold: Double? = if (value.trim().isEmpty()) null else value.trim().toDoubleOrNull() ?: Double.NaN
        if (threshold != null && (!threshold.isFinite() || threshold < 0)) {
            message = "Introduce una cantidad válida mayor o igual a cero."
            return
        }
        if (store.currentUser == null) {
            message = "Inicia sesión para guardar."
            return
        }
        saving = true
        message = ""
        scope.launch {
            try {
                store.updateExcessThreshold(draw.id, threshold)
                message = "Guardado"
            } catch (e: StoreException) {
                message = e.message ?: "No se pudo guardar. Inténtalo de nuevo."
            } finally {
                saving = false
            }
        }
    }

    val shape = RoundedCornerShape(8.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(12.dp),
    ) {
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(
                Modifier
                    .widthIn(min = 140.dp)
                    .weight(1f)
                    .align(Alignment.Bottom),
            ) {
                Text(draw.name, style = webText(TwSize.sm, FontWeight.Bold, Color.White))
                Text(
                    formatAMPM(draw.drawTime) + if (!draw.isActive) " · Inactivo" else "",
                    style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400),
                )
            }
            Column(Modifier.align(Alignment.Bottom)) {
                Text("Límite en piezas", style = webText(TwSize.xs, FontWeight.Bold, Tw.slate300))
                Spacer(Modifier.height(4.dp))
                WebInput(
                    value = value,
                    onValueChange = {
                        value = it
                        message = ""
                    },
                    modifier = Modifier.width(128.dp),
                    placeholder = "Sin límite",
                    keyboardType = KeyboardType.Decimal,
                    shape = RoundedCornerShape(6.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    focusColor = com.byrios.balotaspa.ui.Brand.primary,
                )
            }
            WebClickable(
                Modifier
                    .align(Alignment.Bottom)
                    .size(40.dp)
                    .alpha(if (saving) 0.5f else 1f)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Color.White),
                enabled = !saving,
                onClick = { save() },
            ) {
                LIcon(LR.drawable.lucide_ic_save, Modifier.align(Alignment.Center), 18.dp, Tw.violet950)
            }
        }
        if (message.isNotEmpty()) {
            Text(
                message,
                style = webText(TwSize.xs, FontWeight.Normal, Tw.slate300),
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}
