package com.byrios.balotaspa.ui.pages.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.SaleLimitSettings
import com.byrios.balotaspa.core.SaleLimits
import com.byrios.balotaspa.core.StoreException
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.webText
import kotlinx.coroutines.launch

/** Texto de un límite en piezas (0 = sin límite). */
internal fun saleLimitText(value: Double): String = if (value > 0) settingsJsNumber(value) else "sin límite"

/** Solo dígitos (piezas enteras). */
internal fun saleLimitDigits(text: String): String = text.filter { it.isDigit() }.take(7)

private fun saleLimitInput(value: Double): String = if (value > 0) settingsJsNumber(value) else ""

private fun saleLimitValue(text: String): Double = text.toLongOrNull()?.toDouble() ?: 0.0

/** Límites de venta de chance por sorteo y día: por vendedor (valor por defecto) y general (suma de todos). */
@Composable
internal fun SettingsSaleLimitsSection() {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    val limits = store.settings.saleLimits
    var sellerNumber by remember(limits) { mutableStateOf(saleLimitInput(limits.perSeller.perNumber)) }
    var sellerTotal by remember(limits) { mutableStateOf(saleLimitInput(limits.perSeller.total)) }
    var sharedNumber by remember(limits) { mutableStateOf(saleLimitInput(limits.shared.perNumber)) }
    var sharedTotal by remember(limits) { mutableStateOf(saleLimitInput(limits.shared.total)) }
    var saving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var isError by remember { mutableStateOf(false) }

    fun save() {
        val next = SaleLimitSettings(
            perSeller = SaleLimits(saleLimitValue(sellerNumber), saleLimitValue(sellerTotal)),
            shared = SaleLimits(saleLimitValue(sharedNumber), saleLimitValue(sharedTotal)),
        )
        saving = true
        message = null
        scope.launch {
            try {
                store.updateSaleLimits(next)
                isError = false
                message = "Límites guardados."
            } catch (error: StoreException) {
                isError = true
                message = error.message ?: "No se pudieron guardar los límites de venta."
            } finally {
                saving = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSectionHeader(title = "Límites de venta", subtitle = "Piezas de chance por sorteo del día.")
        Text(
            "Al llegar al límite se bloquea ese número o las ventas. Vacío o 0 = sin límite. También aplica al administrador.",
            style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400),
            modifier = Modifier.padding(horizontal = 8.dp),
        )

        SaleLimitsCard(
            title = "Por vendedor",
            description = "Valor por defecto de cada usuario. Puedes cambiarlo a un usuario en la pestaña Usuarios.",
            perNumber = sellerNumber,
            total = sellerTotal,
            onPerNumber = {
                sellerNumber = it
                message = null
            },
            onTotal = {
                sellerTotal = it
                message = null
            },
        )
        SaleLimitsCard(
            title = "General",
            description = "Suma de las ventas de todos los usuarios. Requiere conexión al vender.",
            perNumber = sharedNumber,
            total = sharedTotal,
            onPerNumber = {
                sharedNumber = it
                message = null
            },
            onTotal = {
                sharedTotal = it
                message = null
            },
        )

        message?.let {
            Text(
                it,
                style = webText(TwSize.xs, FontWeight.Bold, if (isError) Tw.rose400 else Tw.emerald400),
                modifier = Modifier.padding(horizontal = 8.dp),
            )
        }
        SettingsModalButton(
            if (saving) "Guardando..." else "Guardar límites",
            { save() },
            Modifier.fillMaxWidth(),
            primary = true,
            enabled = !saving,
        )
    }
}

@Composable
private fun SaleLimitsCard(
    title: String,
    description: String,
    perNumber: String,
    total: String,
    onPerNumber: (String) -> Unit,
    onTotal: (String) -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title.uppercase(), style = webText(TwSize.sm, FontWeight.Black, Color.White))
        Text(description, style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsField("Por número", Modifier.weight(1f)) {
                SettingsInput(
                    perNumber,
                    { onPerNumber(saleLimitDigits(it)) },
                    placeholder = "Sin límite",
                    keyboardType = KeyboardType.Number,
                )
            }
            SettingsField("Total", Modifier.weight(1f)) {
                SettingsInput(
                    total,
                    { onTotal(saleLimitDigits(it)) },
                    placeholder = "Sin límite",
                    keyboardType = KeyboardType.Number,
                )
            }
        }
    }
}
