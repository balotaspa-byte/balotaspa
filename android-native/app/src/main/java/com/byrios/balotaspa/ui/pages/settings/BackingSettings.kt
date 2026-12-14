package com.byrios.balotaspa.ui.pages.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.BackingOccurrence
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.ObservedBacking
import com.byrios.balotaspa.core.ServerTime
import com.byrios.balotaspa.core.StoreException
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.backingFor
import com.byrios.balotaspa.core.backingOccurrence
import com.byrios.balotaspa.core.observeBacking
import com.byrios.balotaspa.core.parseBackingPieces
import com.byrios.balotaspa.core.rememberMinuteTick
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.PinValidationModal
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.formatDrawDay
import com.byrios.balotaspa.ui.webText
import com.composables.icons.lucide.R as LR
import kotlinx.coroutines.launch

private data class BackingEdit(
    val label: String,
    val expected: Map<String, ObservedBacking>,
    val occurrence: BackingOccurrence,
    val all: Boolean,
)

private fun piecesLabel(pieces: Double?): String = pieces?.let { "${settingsJsNumber(it)} pz por número" } ?: "Sin tope"

@Composable
internal fun SettingsBackingSection() {
    val store = LocalStore.current
    val admin = store.currentUser?.takeIf { it.role == UserRole.CEO } ?: return
    val profiles = store.users.sortedWith(compareBy<AppUser> { it.id != admin.id }.thenBy { it.name.lowercase() })
    val tick = rememberMinuteTick(store.resumeTick)
    val plan = remember(store.draws, tick) { runCatching { backingOccurrence(store.draws, ServerTime.now()) } }
    val occurrence = plan.getOrNull()
    val draw = store.draws.find { it.id == occurrence?.drawId } ?: Draw("")
    var editing by remember { mutableStateOf<BackingEdit?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun open(targets: List<AppUser>, all: Boolean) {
        if (occurrence == null) return
        message = null
        val label = if (all) "Todos los usuarios (${targets.size}), incluido el administrador" else targets.single().name
        editing = BackingEdit(label, targets.associate { it.id to observeBacking(it, draw, occurrence.day, store.settings) }, occurrence, all)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSectionHeader("Respaldos", "Piezas que cubre la casa por número, usuario y sorteo.")
        Text(
            "El vendedor puede vender más: lo que supere su respaldo es excedente. Con 0, todo es excedente; sin tope, la casa cubre todas las piezas.",
            style = webText(TwSize.sm, FontWeight.Normal, Tw.slate300),
        )
        store.backingMigrationError?.let { SettingsErrorBox(it) }
        when {
            occurrence == null -> SettingsErrorBox(plan.exceptionOrNull()?.message ?: "Revisa el calendario del sorteo.")
            profiles.none { it.id == admin.id } -> Text("Cargando usuarios…", style = webText(TwSize.sm, FontWeight.Normal, Tw.slate400))
            else -> {
                Text(
                    "Respaldos desde ${formatDrawDay(occurrence.day)}. Los sorteos anteriores no cambian.",
                    style = webText(TwSize.sm, FontWeight.Bold, Color.White),
                )
                SettingsModalButton(
                    "Aplicar el mismo respaldo a todos", { open(profiles, true) }, Modifier.fillMaxWidth(), primary = true,
                )
                profiles.forEach { user ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "${user.name} · ${user.role.label}" + if (user.status != "active") " · Inactivo" else "",
                                style = webText(TwSize.sm, FontWeight.Bold, Color.White),
                            )
                            Text(
                                piecesLabel(backingFor(user, draw, occurrence.day, store.settings)),
                                style = webText(TwSize.sm, FontWeight.Normal, Tw.slate300),
                            )
                            user.backing?.changes?.entries?.filter { it.key > occurrence.day }?.minByOrNull { it.key }?.let {
                                Text("Desde ${formatDrawDay(it.key)}: ${piecesLabel(it.value)}", style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400))
                            }
                        }
                        SettingsHeaderButton("Cambiar", LR.drawable.lucide_ic_square_pen, { open(listOf(user), false) })
                    }
                }
            }
        }
        message?.let { Text(it, style = webText(TwSize.sm, FontWeight.Bold, Tw.emerald400)) }
    }
    editing?.let { edit ->
        BackingEditor(edit, admin.pin, onClose = { editing = null }, onSaved = {
            message = "Respaldo guardado para ${edit.label} desde ${formatDrawDay(edit.occurrence.day)}."
            editing = null
        })
    }
}

@Composable
private fun BackingEditor(edit: BackingEdit, pin: String?, onClose: () -> Unit, onSaved: () -> Unit) {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    val initial = edit.expected.values.singleOrNull()?.pieces
    var text by remember { mutableStateOf(if (edit.all) "" else initial?.let(::settingsJsNumber).orEmpty()) }
    var unlimited by remember { mutableStateOf(!edit.all && initial == null) }
    var confirming by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableStateOf<Double?>(null) }
    val date = formatDrawDay(edit.occurrence.day)
    if (confirming) {
        PinValidationModal(
            expectedPin = pin, onClose = { confirming = false },
            title = "Confirmar respaldo",
            description = "${edit.label}: ${piecesLabel(amount)} desde $date. Confirma con tu PIN.",
            onSuccess = {
                confirming = false
                saving = true
                scope.launch {
                    try {
                        store.saveBacking(edit.expected, edit.occurrence, amount, edit.all)
                        onSaved()
                    } catch (e: StoreException) {
                        error = e.message ?: "No se pudo guardar el respaldo."
                    } finally {
                        saving = false
                    }
                }
            },
        )
        return
    }
    SettingsFormModal("Cambiar respaldo", LR.drawable.lucide_ic_shield_check, { if (!saving) onClose() }) {
        Text(edit.label, style = webText(TwSize.sm, FontWeight.Bold, Color.White))
        Text(
            "Vigente desde $date. Se conservan los cambios ya programados para fechas posteriores.",
            style = webText(TwSize.sm, FontWeight.Normal, Tw.slate300),
        )
        if (!saving) SettingsInlineToggle("Sin tope", unlimited) { unlimited = !unlimited; error = null }
        if (!unlimited) {
            SettingsField("Piezas por número") {
                SettingsInput(text, { text = it; error = null }, keyboardType = KeyboardType.Decimal, enabled = !saving)
            }
        }
        error?.let { SettingsErrorBox(it) }
        SettingsModalButton(if (saving) "Guardando…" else "Confirmar con mi PIN", {
            try {
                amount = if (unlimited) null else parseBackingPieces(text)
                error = null
                confirming = true
            } catch (e: StoreException) {
                error = e.message
            }
        }, Modifier.fillMaxWidth(), primary = true, enabled = !saving)
        SettingsModalButton("Volver a Respaldos", onClose, Modifier.fillMaxWidth(), primary = false, enabled = !saving)
    }
}
