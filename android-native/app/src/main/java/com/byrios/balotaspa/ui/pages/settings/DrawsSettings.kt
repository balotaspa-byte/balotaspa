package com.byrios.balotaspa.ui.pages.settings

import android.app.DatePickerDialog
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
import com.byrios.balotaspa.core.ServerTime
import com.byrios.balotaspa.core.StoreException
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.currentDrawDay
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.generateId
import com.byrios.balotaspa.core.isRegularDraw
import com.byrios.balotaspa.core.minutesToTime
import com.byrios.balotaspa.core.panamaDay
import com.byrios.balotaspa.core.rememberMinuteTick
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
import com.byrios.balotaspa.ui.formatDrawDay
import com.byrios.balotaspa.ui.webText
import java.time.LocalDate
import java.time.ZoneId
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
    val today = remember(rememberMinuteTick(store.resumeTick)) { panamaDay() }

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
                        today = today,
                        onToggle = { runAction { store.updateDraw(draw.id, mapOf("isActive" to !draw.isActive)) } },
                        onEdit = { openModal(draw) },
                        onTransfer = { targetDay ->
                            val fromDay = draw.saleTransferFromDay ?: draw.currentDrawDay(today)
                            val targetDate = formatDrawDay(targetDay)
                            val sourceDate = fromDay?.let(::formatDrawDay) ?: "la fecha actual"
                            val message = if (draw.saleTransferFromDay != null) {
                                "El traslado de $sourceDate a $targetDate quedó pendiente. ¿Quieres completarlo?"
                            } else {
                                "Se trasladarán todas las ventas de $sourceDate a $targetDate. Los tickets conservarán sus demás datos. Durante el proceso se pausarán las ventas."
                            }
                            Dialogs.confirm(message) { confirmed ->
                                if (confirmed) {
                                    runAction {
                                        val moved = store.transferSalesToDate(draw.id, targetDay)
                                        Dialogs.alert("Traslado completado. Ventas trasladadas en este intento: $moved.")
                                    }
                                }
                            }
                        },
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
            today = today,
            scope = scope,
            onClose = {
                editingDraw = null
                isModalOpen = false
            },
        )
    }
}

@Composable
private fun DrawsSettingsRow(
    draw: Draw,
    today: Long,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onTransfer: (Long) -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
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
            val pending = draw.scheduleDays?.filter { it >= today }
            Text(
                when {
                    pending == null -> "Sin calendario programado"
                    pending.isEmpty() -> "Sin fechas pendientes"
                    else -> "Fechas: ${pending.joinToString(", ", transform = ::formatDrawDay)}"
                },
                style = webText(TwSize.xs, FontWeight.Bold, Tw.slate300),
            )
            val transferFrom = draw.saleTransferFromDay ?: draw.currentDrawDay(today)
            SettingsPermissionGuard(allowedRoles = listOf(UserRole.CEO)) {
                if (draw.saleTransferFromDay != null || (draw.isActive && transferFrom != null)) {
                    Spacer(Modifier.height(6.dp))
                    SettingsModalButton(
                        if (draw.saleTransferFromDay != null) "Completar traslado pendiente"
                        else "Trasladar todas las ventas",
                        onClick = {
                            val pendingTarget = draw.saleTransferToDay
                            if (pendingTarget != null) {
                                onTransfer(pendingTarget)
                            } else {
                                chooseSalesTransferDate(context, draw, today, onTransfer)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        primary = false,
                        height = 32.dp,
                        textSize = TwSize.xxs,
                        icon = LR.drawable.lucide_ic_calendar,
                    )
                }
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
            if (draw.saleTransferFromDay == null) {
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
}

private fun chooseSalesTransferDate(context: Context, draw: Draw, today: Long, onPicked: (Long) -> Unit) {
    val fromDay = draw.currentDrawDay(today) ?: return
    val minimum = fromDay + 1
    val nextDay = draw.scheduleDays.orEmpty().firstOrNull { it > fromDay && it >= today }
    val initial = nextDay ?: minimum
    val initialDate = LocalDate.ofEpochDay(initial)
    DatePickerDialog(
        context,
        { _, year, month, dayOfMonth ->
            onPicked(LocalDate.of(year, month + 1, dayOfMonth).toEpochDay())
        },
        initialDate.year,
        initialDate.monthValue - 1,
        initialDate.dayOfMonth,
    ).apply {
        datePicker.minDate = LocalDate.ofEpochDay(minimum).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        if (nextDay != null) {
            datePicker.maxDate = LocalDate.ofEpochDay(nextDay).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }
    }.show()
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
private fun DrawScheduleField(days: List<Long>, lockedDay: Long?, onChange: (List<Long>) -> Unit) {
    val context = LocalContext.current
    var error by remember(days) { mutableStateOf("") }

    fun pickDate(replacing: Long?) {
        val minimum = maxOf(panamaDay(), lockedDay?.plus(1) ?: Long.MIN_VALUE)
        val remaining = days.filterNot { it == replacing }
        val initial = replacing?.takeIf { it >= minimum }
            ?: generateSequence(minimum) { it + 1 }.first { it !in remaining }
        val date = LocalDate.ofEpochDay(initial)
        DatePickerDialog(
            context,
            { _, year, month, dayOfMonth ->
                val picked = LocalDate.of(year, month + 1, dayOfMonth).toEpochDay()
                when {
                    picked < panamaDay() -> error = "La fecha no puede ser anterior a hoy en Panamá."
                    picked in remaining -> error = "El ${formatDrawDay(picked)} ya está en el calendario."
                    lockedDay != null && picked <= lockedDay -> error = "Elige una fecha posterior a la del sorteo en curso."
                    else -> {
                        error = ""
                        onChange((remaining + picked).sorted())
                    }
                }
            },
            date.year, date.monthValue - 1, date.dayOfMonth,
        ).apply {
            // The native picker interprets minDate in the device zone; its calendar fields represent Panama dates.
            datePicker.minDate = LocalDate.ofEpochDay(minimum).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.show()
    }

    SettingsField("Fechas del sorteo (${days.size}/5)") {
        Text(
            "Elige de una a cinco fechas de hoy en adelante (Panamá).",
            style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400),
        )
        days.forEach { day ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (day == lockedDay) {
                    LIcon(LR.drawable.lucide_ic_lock, size = 14.dp, tint = Tw.slate400)
                    Text(
                        "${formatDrawDay(day)} · En curso (no se puede cambiar)",
                        style = webText(TwSize.xs, FontWeight.Bold, Color.White),
                    )
                } else {
                    SettingsModalButton(
                        formatDrawDay(day), { pickDate(day) }, Modifier.weight(1f), primary = false,
                        icon = LR.drawable.lucide_ic_pen, height = 34.dp, textSize = TwSize.xs,
                    )
                    SettingsModalButton(
                        "Quitar", { onChange(days - day) }, primary = false,
                        height = 34.dp, textSize = TwSize.xs,
                    )
                }
            }
        }
        if (days.size < 5) {
            SettingsModalButton(
                "Añadir fecha", { pickDate(null) }, Modifier.fillMaxWidth(), primary = false,
                icon = LR.drawable.lucide_ic_plus, height = 34.dp, textSize = TwSize.xs,
            )
        }
        if (error.isNotEmpty()) SettingsErrorBox(error)
    }
}

@Composable
private fun DrawsFormModal(draw: Draw?, today: Long, scope: CoroutineScope, onClose: () -> Unit) {
    val store = LocalStore.current
    val initialDrawTime = draw?.drawTimeSort?.let(::minutesToTime) ?: draw?.drawTime?.ifEmpty { null } ?: "12:00"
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
    var saving by remember { mutableStateOf(false) }
    var editedDays by remember { mutableStateOf(draw?.scheduleDays.orEmpty()) }
    val lockedDay = draw?.currentDrawDay(today)
    val days = (editedDays.filter { it >= today } + listOfNotNull(lockedDay)).distinct().sorted()

    fun submit() {
        if (saving) return
        if (name.trim().isEmpty()) {
            error = "El nombre es obligatorio"
            return
        }
        val drawTimeSort = timeToMinutes(drawTime)
        if (closeTime.isEmpty()) {
            error = "La hora de cierre es obligatoria"
            return
        }
        if (days.isEmpty()) {
            error = "Añade al menos una fecha para este sorteo."
            return
        }
        if (draw != null) {
            val latest = store.draws.firstOrNull { it.id == draw.id }
            if (latest == null || latest.scheduleDays != draw.scheduleDays) {
                error = "El calendario cambió. Vuelve a abrir el sorteo para editar sus fechas."
                return
            }
        }
        val closeTimeSort = timeToMinutes(closeTime)
        val now = ServerTime.now()
        val by = store.currentUser?.username?.takeIf { it.isNotEmpty() } ?: "admin"
        val editing = draw
        error = ""
        saving = true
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
                            "scheduleDays" to days,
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
                            scheduleDays = days,
                            createdAt = now,
                            updatedAt = now,
                            createdBy = by,
                            updatedBy = by,
                        ),
                    )
                }
                onClose()
            } catch (e: StoreException) {
                error = e.message ?: "No se pudo guardar el sorteo."
            } finally {
                saving = false
            }
        }
    }

    SettingsFormModal(
        title = if (draw != null) "Editar Sorteo" else "Nuevo Sorteo",
        icon = LR.drawable.lucide_ic_tag,
        onClose = { if (!saving) onClose() },
    ) {
        SettingsField("Nombre del Sorteo") {
            SettingsInput(name, { name = it }, placeholder = "Ej. La Primera, Lote-Real...")
        }
        DrawScheduleField(
            days = days,
            lockedDay = lockedDay,
            onChange = {
                editedDays = it
                error = ""
            },
        )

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
            SettingsModalButton("Cancelar", onClose, Modifier.weight(1f), primary = false, enabled = !saving)
            SettingsModalButton(
                if (saving) "Guardando…" else if (draw != null) "Actualizar Sorteo" else "Crear Sorteo",
                { submit() },
                Modifier.weight(1f),
                primary = true,
                enabled = !saving,
            )
        }
    }
}
