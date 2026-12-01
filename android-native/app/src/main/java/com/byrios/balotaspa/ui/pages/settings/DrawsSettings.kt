package com.byrios.balotaspa.ui.pages.settings

import android.app.TimePickerDialog
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.AllowedSpecialBets
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.StoreException
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.generateId
import com.byrios.balotaspa.core.isRegularDraw
import com.byrios.balotaspa.core.minutesToTime
import com.byrios.balotaspa.core.sortDrawsChronologically
import com.byrios.balotaspa.core.timeToMinutes
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.Dialogs
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebButton
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.webText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

@Composable
internal fun SettingsDrawsSection() {
    val store = LocalStore.current
    val scope = rememberCoroutineScope()
    var isModalOpen by remember { mutableStateOf(false) }
    var editingDraw by remember { mutableStateOf<Draw?>(null) }
    val normalDraws = sortDrawsChronologically(store.draws).filter { isRegularDraw(it) }

    fun openModal(draw: Draw?) {
        editingDraw = draw
        isModalOpen = true
    }

    fun runAction(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (error: StoreException) {
                Dialogs.alert(error.message ?: "No se pudo guardar el sorteo.")
            }
        }
    }

    // Single-draw mode: a new draw can only be created while no regular draw exists.
    val addAction: @Composable () -> Unit = {
        SettingsPermissionGuard(listOf(UserRole.CEO)) {
            SettingsHeaderButton("Añadir Sorteo", LR.drawable.lucide_ic_plus, { openModal(null) })
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSectionHeader(
            title = "Administración de Sorteos",
            subtitle = "Añade, edita y gestiona los sorteos.",
            action = if (normalDraws.isEmpty()) addAction else null,
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (normalDraws.isNotEmpty()) {
                normalDraws.forEach { draw ->
                    DrawsSettingsRow(
                        draw = draw,
                        onToggle = { runAction { store.updateDraw(draw.id, mapOf("isActive" to !draw.isActive)) } },
                        onEdit = { openModal(draw) },
                        onDelete = {
                            Dialogs.confirm(
                                "¿Estás seguro de que quieres eliminar el sorteo \"${draw.name}\"? Esta acción no se puede deshacer.",
                            ) { ok -> if (ok) runAction { store.deleteDraw(draw.id) } }
                        },
                    )
                }
            } else {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 64.dp).alpha(0.5f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LIcon(LR.drawable.lucide_ic_circle_alert, size = 32.dp, tint = Tw.slate600)
                    Spacer(Modifier.height(12.dp))
                    Text("No se Encontraron Sorteos", style = webText(TwSize.sm, FontWeight.Bold, Tw.slate400))
                    Spacer(Modifier.height(4.dp))
                    Text("Crea tu primer sorteo para empezar.", style = webText(TwSize.xs, FontWeight.Normal, Tw.slate500))
                }
            }
        }
    }

    if (isModalOpen) {
        DrawsFormModal(
            draw = editingDraw,
            scope = scope,
            onClose = {
                editingDraw = null
                isModalOpen = false
            },
        )
    }
}

@Composable
private fun DrawsSettingsRow(draw: Draw, onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .alpha(if (draw.isActive) 1f else 0.7f)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, if (draw.isActive) Color.White.copy(alpha = 0.10f) else Tw.red500.copy(alpha = 0.20f), shape)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    draw.name,
                    style = webText(TwSize.sm, FontWeight.Bold, Color.White, Tracking.tight),
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!draw.isActive) {
                    Spacer(Modifier.width(8.dp))
                    val badgeShape = RoundedCornerShape(6.dp)
                    Text(
                        "INACTIVO",
                        style = webText(TwSize.xxs, FontWeight.Black, Tw.red400, Tracking.widest),
                        modifier = Modifier
                            .clip(badgeShape)
                            .background(Tw.red500.copy(alpha = 0.20f))
                            .border(1.dp, Tw.red500.copy(alpha = 0.30f), badgeShape)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "HORA: ${formatAMPM(draw.drawTime)}".uppercase(),
                    style = webText(TwSize.x11, FontWeight.Bold, Tw.slate400, Tracking.wider),
                    maxLines = 1,
                    softWrap = false,
                )
                Text(
                    "CIERRE: ${formatAMPM(draw.closeTime)}".uppercase(),
                    style = webText(TwSize.x11, FontWeight.Bold, Tw.rose400, Tracking.wider),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }

        SettingsPermissionGuard(
            allowedRoles = listOf(UserRole.CEO),
            fallback = {
                Text(
                    "SIN PERMISOS",
                    style = webText(TwSize.x10, FontWeight.Bold, Tw.slate600),
                    modifier = Modifier.padding(end = 8.dp),
                )
            },
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                WebClickable(Modifier.clip(RoundedCornerShape(8.dp)).padding(8.dp), pressedScale = 0.9f, onClick = onToggle) {
                    LIcon(
                        if (draw.isActive) LR.drawable.lucide_ic_toggle_right else LR.drawable.lucide_ic_toggle_left,
                        size = 24.dp,
                        tint = if (draw.isActive) Tw.slate300 else Tw.slate600,
                    )
                }
                WebClickable(Modifier.clip(RoundedCornerShape(8.dp)).padding(8.dp), onClick = onEdit) {
                    LIcon(LR.drawable.lucide_ic_pen, size = 16.dp, tint = Tw.slate500)
                }
                WebClickable(Modifier.clip(RoundedCornerShape(8.dp)).padding(8.dp), onClick = onDelete) {
                    LIcon(LR.drawable.lucide_ic_trash_2, size = 16.dp, tint = Tw.slate600)
                }
            }
        }
    }
}

private fun drawsPickTime(context: Context, current: String, onPicked: (String) -> Unit) {
    val minutes = timeToMinutes(current)
    TimePickerDialog(
        context,
        { _, hour, minute -> onPicked(minutesToTime(hour * 60 + minute)) },
        (minutes / 60) % 24,
        minutes % 60,
        false,
    ).show()
}

/** `<input type="time">` look-alike that opens the native time picker. */
@Composable
private fun DrawsTimeInput(value: String, onChange: (String) -> Unit) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(8.dp)
    WebClickable(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Brand.darkBg)
            .border(1.dp, Color.White.copy(alpha = 0.20f), shape),
        pressedScale = 1f,
        onClick = { drawsPickTime(context, value, onChange) },
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                formatAMPM(value).ifEmpty { "--:-- --" },
                style = webText(TwSize.sm, FontWeight.Normal, Color.White),
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            LIcon(LR.drawable.lucide_ic_clock, size = 16.dp, tint = Tw.slate400)
        }
    }
}

@Composable
private fun DrawsFormModal(draw: Draw?, scope: CoroutineScope, onClose: () -> Unit) {
    val store = LocalStore.current
    val initialDrawTime = draw?.drawTimeSort?.takeIf { it != 0 }?.let { minutesToTime(it) } ?: "12:00"
    var name by remember { mutableStateOf(draw?.name.orEmpty()) }
    var drawTime by remember { mutableStateOf(initialDrawTime) }
    var digitsMode by remember { mutableStateOf(draw?.digitsMode?.takeIf { it != 0 } ?: 2) }
    var closeTime by remember {
        mutableStateOf(
            draw?.closeTime?.takeIf { it.isNotEmpty() }
                ?: minutesToTime((timeToMinutes(initialDrawTime) - 3 + 1440) % 1440),
        )
    }
    var isActive by remember { mutableStateOf(draw?.isActive ?: true) }
    var error by remember { mutableStateOf("") }

    fun submit() {
        if (name.trim().isEmpty()) {
            error = "El nombre es obligatorio"
            return
        }
        val drawTimeSort = timeToMinutes(drawTime)
        if (closeTime.isEmpty()) {
            error = "La hora de cierre es obligatoria"
            return
        }
        val closeTimeSort = timeToMinutes(closeTime)
        val now = System.currentTimeMillis()
        val by = store.currentUser?.username?.takeIf { it.isNotEmpty() } ?: "admin"
        val editing = draw
        scope.launch {
            try {
                if (editing != null) {
                    store.updateDraw(
                        editing.id,
                        mapOf(
                            "drawType" to "normal",
                            "name" to name,
                            "drawTime" to drawTime,
                            "drawTimeSort" to drawTimeSort,
                            "closeTime" to closeTime,
                            "closeTimeSort" to closeTimeSort,
                            "digitsMode" to digitsMode,
                            "isActive" to isActive,
                            "updatedAt" to now,
                            "updatedBy" to by,
                        ),
                    )
                } else {
                    store.addDraw(
                        Draw(
                            id = generateId(),
                            drawType = "normal",
                            name = name,
                            drawTime = drawTime,
                            drawTimeSort = drawTimeSort,
                            closeTime = closeTime,
                            closeTimeSort = closeTimeSort,
                            digitsMode = digitsMode,
                            allowedSpecialBets = AllowedSpecialBets(pale = false, billete = false),
                            isActive = isActive,
                            createdAt = now,
                            updatedAt = now,
                            createdBy = by,
                            updatedBy = by,
                        ),
                    )
                }
            } catch (e: StoreException) {
                Dialogs.alert(e.message ?: "No se pudo guardar el sorteo.")
            }
        }
        onClose()
    }

    SettingsFormModal(
        title = if (draw != null) "Editar Sorteo" else "Nuevo Sorteo",
        icon = LR.drawable.lucide_ic_tag,
        onClose = onClose,
    ) {
        SettingsField("Nombre del Sorteo") {
            SettingsInput(name, { name = it }, placeholder = "Ej. La Primera, Lote-Real...")
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsField("Hora del Sorteo", Modifier.weight(1f)) {
                DrawsTimeInput(drawTime) { drawTime = it }
            }
            SettingsField("Hora de Cierre", Modifier.weight(1f)) {
                DrawsTimeInput(closeTime) { closeTime = it }
            }
        }

        SettingsField("Modalidad de Cifras") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(2, 4).forEach { mode ->
                    val selected = digitsMode == mode
                    WebButton(
                        text = "$mode Cifras",
                        onClick = { digitsMode = mode },
                        modifier = Modifier.weight(1f),
                        height = 34.dp,
                        shape = RoundedCornerShape(12.dp),
                        background = if (selected) Color.White else Color.Transparent,
                        contentColor = if (selected) Tw.violet950 else Tw.slate300,
                        textSize = TwSize.xs,
                        border = if (selected) Color.Transparent else Color.White.copy(alpha = 0.10f),
                        tracking = Tracking.wider,
                    )
                }
            }
        }

        Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsInlineToggle("Sorteo Activo", isActive) { isActive = !isActive }
        }

        if (error.isNotEmpty()) SettingsErrorBox(error)

        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsModalButton("Cancelar", onClose, Modifier.weight(1f), primary = false)
            SettingsModalButton(
                if (draw != null) "Actualizar Sorteo" else "Crear Sorteo",
                { submit() },
                Modifier.weight(1f),
                primary = true,
            )
        }
    }
}
