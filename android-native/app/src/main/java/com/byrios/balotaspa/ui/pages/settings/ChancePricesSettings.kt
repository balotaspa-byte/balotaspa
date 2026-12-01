package com.byrios.balotaspa.ui.pages.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.ChancePayouts
import com.byrios.balotaspa.core.ChancePrice
import com.byrios.balotaspa.core.StoreException
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.generateId
import com.byrios.balotaspa.ui.Dialogs
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.webText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

// Lucide "star" outline approximated as a polygon (24x24 viewBox) for the `fill-yellow-400` state.
private val CHANCE_STAR_POINTS = listOf(
    12f to 2.3f, 15.5f to 8.0f, 22.2f to 9.2f, 17.1f to 14.1f, 18.2f to 21.0f,
    12f to 17.9f, 5.8f to 21.0f, 6.9f to 14.1f, 1.8f to 9.2f, 8.5f to 8.0f,
)

@Composable
private fun ChanceStar(filled: Boolean, size: Dp) {
    val color = if (filled) Tw.yellow400 else Tw.slate600
    Box(contentAlignment = Alignment.Center) {
        if (filled) {
            Canvas(Modifier.size(size)) {
                val scale = this.size.width / 24f
                val path = Path().apply {
                    CHANCE_STAR_POINTS.forEachIndexed { index, (x, y) ->
                        if (index == 0) moveTo(x * scale, y * scale) else lineTo(x * scale, y * scale)
                    }
                    close()
                }
                drawPath(path, color)
            }
        }
        LIcon(LR.drawable.lucide_ic_star, size = size, tint = color)
    }
}

private fun chanceSave(scope: CoroutineScope, store: com.byrios.balotaspa.core.AppStore, prices: List<ChancePrice>) {
    scope.launch {
        try {
            store.updateSettings(store.settings.copy(chancePrices = prices))
        } catch (e: StoreException) {
            Dialogs.alert(e.message ?: "No se pudo guardar la configuración.")
        }
    }
}

/** Port of ChancePricesSettings.tsx. */
@Composable
internal fun SettingsChancePricesSection() {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    var isAdding by remember { mutableStateOf(false) }
    var editingId by remember { mutableStateOf<String?>(null) }
    val sortedPrices = store.settings.chancePrices.sortedBy { if (it.isDefault == true) 0 else 1 }

    val addAction: @Composable () -> Unit = {
        SettingsPermissionGuard(listOf(UserRole.CEO)) {
            SettingsHeaderButton("Añadir Precio", LR.drawable.lucide_ic_plus, { isAdding = true })
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSectionHeader(
            title = "Precios de Chances",
            subtitle = "Configura los valores y pagos de los chances.",
            action = addAction,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (sortedPrices.isNotEmpty()) {
                sortedPrices.forEach { price ->
                    if (editingId != price.id) {
                        ChancePriceItem(
                            price = price,
                            onEdit = { editingId = price.id },
                            onSetDefault = {
                                chanceSave(
                                    scope,
                                    store,
                                    store.settings.chancePrices.map { it.copy(isDefault = it.id == price.id) },
                                )
                            },
                            onDelete = {
                                if (price.isDefault == true) {
                                    Dialogs.alert("No puedes eliminar el precio predeterminado.")
                                } else {
                                    Dialogs.confirm("¿Estás seguro de eliminar el precio \"${price.name}\"?") { ok ->
                                        if (ok) chanceSave(scope, store, store.settings.chancePrices.filter { it.id != price.id })
                                    }
                                }
                            },
                        )
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 64.dp).alpha(0.5f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LIcon(LR.drawable.lucide_ic_tag, size = 32.dp, tint = Tw.slate600)
                    Spacer(Modifier.height(12.dp))
                    Text("No Hay Precios de Chance", style = webText(TwSize.sm, FontWeight.Bold, Tw.slate400))
                    Spacer(Modifier.height(4.dp))
                    Text("Añade tu primer precio para empezar a vender.", style = webText(TwSize.xs, FontWeight.Normal, Tw.slate500))
                }
            }
        }
    }

    if (isAdding) {
        ChancePriceFormModal(price = null, scope = scope, onClose = { isAdding = false })
    }
    val editing = store.settings.chancePrices.firstOrNull { it.id == editingId }
    if (editing != null) {
        ChancePriceFormModal(price = editing, scope = scope, onClose = { editingId = null })
    }
}

@Composable
private fun ChancePriceItem(price: ChancePrice, onEdit: () -> Unit, onSetDefault: () -> Unit, onDelete: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Top) {
            WebClickable(Modifier.padding(top = 2.dp), onClick = onSetDefault) {
                ChanceStar(price.isDefault == true, 20.dp)
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(
                    buildAnnotatedString {
                        append(price.name)
                        append(" ")
                        withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = TwSize.xs, fontWeight = FontWeight.Normal, color = Tw.slate400)) {
                            append("($${settingsFixed2(price.value)})")
                        }
                    },
                    style = webText(TwSize.sm, FontWeight.Bold, Color.White),
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ChancePayoutLabel("1er:", price.payouts.first)
                    ChancePayoutLabel("2do:", price.payouts.second)
                    ChancePayoutLabel("3er:", price.payouts.third)
                }
            }
        }
        SettingsPermissionGuard(listOf(UserRole.CEO)) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                WebClickable(Modifier.clip(RoundedCornerShape(8.dp)).padding(8.dp), onClick = onEdit) {
                    LIcon(LR.drawable.lucide_ic_square_pen, size = 16.dp, tint = Tw.slate500)
                }
                if (price.isDefault != true) {
                    WebClickable(Modifier.clip(RoundedCornerShape(8.dp)).padding(8.dp), onClick = onDelete) {
                        LIcon(LR.drawable.lucide_ic_trash_2, size = 16.dp, tint = Tw.slate600)
                    }
                }
            }
        }
    }
}

@Composable
private fun ChancePayoutLabel(label: String, value: Double) {
    Text(
        buildAnnotatedString {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = Tw.slate300)) { append(label) }
            append(" $${settingsFixed2(value)}")
        },
        style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400),
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun ChancePriceFormModal(price: ChancePrice?, scope: CoroutineScope, onClose: () -> Unit) {
    val store = LocalStore.current
    var name by remember { mutableStateOf(price?.name.orEmpty()) }
    var value by remember { mutableStateOf(price?.value?.let(::settingsJsNumber).orEmpty()) }
    var first by remember { mutableStateOf(price?.payouts?.first?.let(::settingsJsNumber) ?: "60") }
    var second by remember { mutableStateOf(price?.payouts?.second?.let(::settingsJsNumber) ?: "8") }
    var third by remember { mutableStateOf(price?.payouts?.third?.let(::settingsJsNumber) ?: "4") }
    var error by remember { mutableStateOf("") }
    var isSaving by remember { mutableStateOf(false) }

    fun submit() {
        error = ""
        if (name.isBlank() || value.isBlank() || first.isBlank() || second.isBlank() || third.isBlank()) {
            error = "Todos los campos son obligatorios."
            return
        }
        val parsedValue = settingsParseFloat(value)
        val p1 = settingsParseFloat(first)
        val p2 = settingsParseFloat(second)
        val p3 = settingsParseFloat(third)
        if (parsedValue == null || parsedValue <= 0 || p1 == null || p2 == null || p3 == null) {
            error = "Por favor, introduce valores numéricos válidos y positivos."
            return
        }
        isSaving = true
        val current = store.settings.chancePrices
        val newPrice = ChancePrice(
            id = price?.id ?: generateId(),
            name = name.trim(),
            value = parsedValue,
            payouts = ChancePayouts(p1, p2, p3),
            isDefault = (price?.isDefault == true) || current.isEmpty(),
        )
        val updated = if (price != null) current.map { if (it.id == price.id) newPrice else it } else current + newPrice
        chanceSave(scope, store, updated)
        isSaving = false
        onClose()
    }

    SettingsFormModal(
        title = if (price != null) "Editar Precio" else "Nuevo Precio",
        icon = LR.drawable.lucide_ic_tag,
        onClose = onClose,
    ) {
        SettingsField("Nombre del Precio") {
            SettingsInput(name, { name = it }, placeholder = "Ej: Chance Normal")
        }
        SettingsField("Valor por Chance ($)") {
            SettingsInput(value, { value = it }, placeholder = "Ej: 0.50", keyboardType = KeyboardType.Decimal)
        }
        Column {
            SettingsField("Pagos por Posición (Multiplicador)") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SettingsField("1ra Posición", Modifier.weight(1f)) {
                        SettingsInput(first, { first = it }, placeholder = "Ej: 60", keyboardType = KeyboardType.Decimal)
                    }
                    SettingsField("2da Posición", Modifier.weight(1f)) {
                        SettingsInput(second, { second = it }, placeholder = "Ej: 8", keyboardType = KeyboardType.Decimal)
                    }
                    SettingsField("3ra Posición", Modifier.weight(1f)) {
                        SettingsInput(third, { third = it }, placeholder = "Ej: 4", keyboardType = KeyboardType.Decimal)
                    }
                }
            }
        }

        if (error.isNotEmpty()) SettingsErrorBox(error)

        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsModalButton("Cancelar", onClose, Modifier.weight(1f), primary = false)
            SettingsModalButton(
                if (isSaving) "Guardando..." else if (price != null) "Actualizar Precio" else "Añadir Precio",
                { submit() },
                Modifier.weight(1f),
                primary = true,
                enabled = !isSaving,
            )
        }
    }
}
