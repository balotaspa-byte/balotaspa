package com.byrios.balotaspa.ui.pages.settings

import android.content.ClipData
import android.content.ClipboardManager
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.PASSWORD_SERVICE_SETUP
import com.byrios.balotaspa.core.SaleLimits
import com.byrios.balotaspa.core.StoreException
import com.byrios.balotaspa.core.TEMPORARY_PASSWORD
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.UserSaleLimits
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.PinValidationModal
import com.byrios.balotaspa.ui.SelectOption
import com.byrios.balotaspa.ui.Share
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebButton
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.webText
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.composables.icons.lucide.R as LR

private val USERS_ROLES = listOf(UserRole.VENDEDOR, UserRole.CEO)
private val USERS_ROLE_OPTIONS = USERS_ROLES.map { SelectOption(it.name, it.label) }
private val USERS_NON_DIGITS = Regex("\\D")

/** Cantidad decimal positiva: solo dígitos y un punto (la coma se toma como punto). */
private fun usersExcessDigits(text: String): String {
    val clean = text.replace(',', '.').filter { it.isDigit() || it == '.' }
    val dot = clean.indexOf('.')
    val single = if (dot < 0) clean else clean.substring(0, dot + 1) + clean.substring(dot + 1).replace(".", "")
    return single.take(9)
}
private val USERS_WHITESPACE = Regex("\\s")

private enum class UsersShareResult { SHARED, COPIED, FAILED }

/** Port of shareCredentials(): share sheet, clipboard as fallback. */
private fun usersShareCredentials(context: Context, username: String, password: String? = null): UsersShareResult {
    val text = "usuario: $username" + (if (!password.isNullOrEmpty()) "\ncontraseña: $password" else "")
    return try {
        Share.shareText(context, text, "Credenciales BalotasPa")
        UsersShareResult.SHARED
    } catch (e: Exception) {
        if (password != null) return UsersShareResult.FAILED
        try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Credenciales BalotasPa", text))
            UsersShareResult.COPIED
        } catch (inner: Exception) {
            UsersShareResult.FAILED
        }
    }
}

private data class UsersEditState(
    val id: String,
    val name: String,
    val pin: String,
    val commission: Double,
    val role: UserRole,
    val status: String,
    /** Vacío = usa el límite global; "0" = sin límite. */
    val limitPerNumber: String = "",
    val limitTotal: String = "",
    /** Piezas por número desde las que las ventas del usuario cuentan como excedente. Vacío o 0 = sin excedente propio. */
    val excessThreshold: String = "",
)

/** Port of UsersSettingsSection.tsx. */
@Composable
internal fun SettingsUsersSection() {
    val store = LocalStore.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUser = store.currentUser
    var isAddingUser by remember { mutableStateOf(false) }
    var editingUser by remember { mutableStateOf<UsersEditState?>(null) }
    var confirmDelete by remember { mutableStateOf<String?>(null) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var savingUserId by remember { mutableStateOf<String?>(null) }
    var updateError by remember { mutableStateOf<String?>(null) }
    var resetTarget by remember { mutableStateOf<AppUser?>(null) }
    var resetting by remember { mutableStateOf(false) }
    var resetResult by remember { mutableStateOf<String?>(null) }

    if (currentUser == null || currentUser.role != UserRole.CEO) return

    val sortedUsers = store.users.sortedWith { a, b -> a.username.compareTo(b.username, ignoreCase = true) }

    fun handleUpdateUser(user: UsersEditState) {
        if (editingUser == null) return
        savingUserId = user.id
        updateError = null
        scope.launch {
            try {
                val saleLimits = UserSaleLimits(
                    perNumber = user.limitPerNumber.toLongOrNull()?.toDouble(),
                    total = user.limitTotal.toLongOrNull()?.toDouble(),
                )
                val excessThreshold = user.excessThreshold.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 }
                store.updateUser(
                    user.id,
                    mapOf(
                        "name" to user.name,
                        "pin" to user.pin,
                        "commission" to user.commission,
                        "role" to user.role,
                        "status" to user.status,
                        "saleLimits" to (saleLimits.takeUnless { it.isEmpty } ?: FieldValue.delete()),
                        "excessThreshold" to (excessThreshold ?: FieldValue.delete()),
                    ),
                )
                editingUser = null
            } catch (error: StoreException) {
                updateError = error.message ?: "No se pudieron guardar los cambios."
            } finally {
                savingUserId = null
            }
        }
    }

    fun handleDeleteUser(userId: String) {
        scope.launch {
            try {
                store.deleteUser(userId)
                confirmDelete = null
            } catch (error: StoreException) {
                android.util.Log.e("SettingsUsers", "Error deleting user", error)
            }
        }
    }

    fun toggleUserStatus(user: AppUser) {
        scope.launch {
            try {
                store.toggleUserStatus(user)
            } catch (error: StoreException) {
                android.util.Log.e("SettingsUsers", "Error toggling user status", error)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SettingsSectionHeader(
            title = "Gestión de Usuarios",
            subtitle = "Crea y administra los usuarios.",
            action = { SettingsHeaderButton("Añadir Usuario", LR.drawable.lucide_ic_user_plus, { isAddingUser = true }) },
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sortedUsers.filter { it.id != currentUser.id }.forEach { user ->
                val active = user.status == "active"
                val shape = RoundedCornerShape(16.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .alpha(if (active) 1f else 0.7f)
                        .clip(shape)
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, if (active) Color.White.copy(alpha = 0.10f) else Tw.red500.copy(alpha = 0.20f), shape)
                        .padding(12.dp),
                ) {
                    val editing = editingUser
                    if (editing != null && editing.id == user.id) {
                        UsersEditForm(
                            state = editing,
                            onChange = { editingUser = it },
                            globalLimits = store.settings.saleLimits.perSeller,
                            saving = savingUserId == user.id,
                            error = updateError,
                            onCancel = {
                                editingUser = null
                                updateError = null
                            },
                            onSave = { pendingAction = { handleUpdateUser(editing) } },
                        )
                    } else {
                        UsersRow(
                            user = user,
                            onShare = { usersShareCredentials(context, user.username) },
                            onToggle = { toggleUserStatus(user) },
                            onEdit = {
                                editingUser = UsersEditState(
                                    id = user.id,
                                    name = user.name,
                                    pin = user.pin.orEmpty(),
                                    commission = user.commission,
                                    role = user.role,
                                    status = user.status,
                                    limitPerNumber = user.saleLimits?.perNumber?.let(::settingsJsNumber).orEmpty(),
                                    limitTotal = user.saleLimits?.total?.let(::settingsJsNumber).orEmpty(),
                                    excessThreshold = user.excessThreshold?.let(::settingsJsNumber).orEmpty(),
                                )
                                updateError = null
                            },
                            onDelete = { confirmDelete = user.id },
                        )
                    }
                    if (user.role == UserRole.VENDEDOR && active) {
                        WebButton(
                            "Restablecer contraseña",
                            { resetTarget = user; resetResult = null },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            height = 36.dp, textSize = TwSize.xs,
                        )
                    }
                    if (confirmDelete == user.id) {
                        UsersDeleteConfirm(
                            onCancel = { confirmDelete = null },
                            onConfirm = { pendingAction = { handleDeleteUser(user.id) } },
                        )
                    }
                }
            }
        }
    }

    if (isAddingUser) {
        UsersAddUserModal(onDone = { isAddingUser = false })
    }

    resetTarget?.let { target ->
        val close: () -> Unit = {
            if (!resetting) {
                resetResult = null
                resetTarget = null
            }
        }
        SettingsFormModal("Restablecer contraseña", LR.drawable.lucide_ic_lock, close) {
            Text("@${target.username}", style = webText(TwSize.sm, FontWeight.Bold, Color.White))
            val result = resetResult
            Text(
                result ?: "El vendedor usará $TEMPORARY_PASSWORD y un código privado para elegir su nueva contraseña. " +
                    "Confirma la identidad del vendedor antes de continuar. $PASSWORD_SERVICE_SETUP",
                style = webText(TwSize.sm, FontWeight.Normal, Tw.slate200),
            )
            if (result == null) {
                SettingsModalButton(
                    if (resetting) "Restableciendo…" else "Confirmar con mi PIN",
                    {
                        if (!resetting) pendingAction = {
                            resetting = true
                            scope.launch {
                                try {
                                    val receipt = store.resetUserPassword(target.id)
                                    resetResult = "Temporal: $TEMPORARY_PASSWORD\nCódigo privado: ${receipt.code}\n\n" +
                                        "Válido ${receipt.minutes} minutos y para un solo uso. Entrega ambos en privado al vendedor. " +
                                        "Debe escribir su usuario y la temporal, elegir «Usar contraseña temporal» y poner el código y una contraseña nueva."
                                } catch (e: StoreException) {
                                    resetResult = e.message ?: "El servidor no confirmó el cambio."
                                } finally {
                                    resetting = false
                                }
                            }
                        }
                    },
                    Modifier.fillMaxWidth(), primary = true, enabled = !resetting,
                )
            }
            SettingsModalButton("Cerrar", close, Modifier.fillMaxWidth(), primary = false, enabled = !resetting)
        }
    }

    if (pendingAction != null) {
        PinValidationModal(
            expectedPin = currentUser.pin,
            onClose = { pendingAction = null },
            onSuccess = {
                val action = pendingAction
                pendingAction = null
                action?.invoke()
            },
            title = "Confirmar Acción",
            description = "Ingresa tu PIN para confirmar.",
        )
    }
}

@Composable
private fun UsersIconButton(icon: Int, tint: Color, size: Int = 16, onClick: () -> Unit) {
    WebClickable(
        Modifier.clip(RoundedCornerShape(8.dp)).padding(8.dp),
        pressedScale = 0.9f,
        onClick = onClick,
    ) { LIcon(icon, size = size.dp, tint = tint) }
}

@Composable
private fun UsersRow(user: AppUser, onShare: () -> Unit, onToggle: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val active = user.status == "active"
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    user.name,
                    style = webText(TwSize.sm, FontWeight.Bold, Color.White, Tracking.tight),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (!active) {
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
            Text(
                "@${user.username} · ${user.role.label} · ${(user.commission * 100).roundToInt()}%".uppercase(),
                style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400, Tracking.wider),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            user.saleLimits?.let { limits ->
                Text(
                    "Límite propio: " + listOfNotNull(
                        limits.perNumber?.let { "${saleLimitText(it)} por número" },
                        limits.total?.let { "${saleLimitText(it)} total" },
                    ).joinToString(" · "),
                    style = webText(TwSize.xs, FontWeight.Bold, Tw.amber400),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            user.excessThreshold?.let { threshold ->
                Text(
                    "Excedente propio: desde ${settingsJsNumber(threshold)} pz por número",
                    style = webText(TwSize.xs, FontWeight.Bold, Tw.emerald300),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            UsersIconButton(LR.drawable.lucide_ic_share_2, Tw.slate500, onClick = onShare)
            UsersIconButton(
                if (active) LR.drawable.lucide_ic_toggle_right else LR.drawable.lucide_ic_toggle_left,
                if (active) Tw.slate300 else Tw.slate600,
                size = 24,
                onClick = onToggle,
            )
            UsersIconButton(LR.drawable.lucide_ic_square_pen, Tw.slate500, onClick = onEdit)
            UsersIconButton(LR.drawable.lucide_ic_trash_2, Tw.slate600, onClick = onDelete)
        }
    }
}

@Composable
private fun UsersEditForm(
    state: UsersEditState,
    onChange: (UsersEditState) -> Unit,
    globalLimits: SaleLimits,
    saving: Boolean,
    error: String?,
    onCancel: () -> Unit,
    onSave: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SettingsField("Nombre") {
            SettingsInput(state.name, { onChange(state.copy(name = it)) })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsField("PIN", Modifier.weight(1f)) {
                SettingsInput(
                    state.pin,
                    { onChange(state.copy(pin = it.replace(USERS_NON_DIGITS, "").take(4))) },
                    keyboardType = KeyboardType.Number,
                )
            }
            SettingsField("Comisión (%)", Modifier.weight(1f)) {
                SettingsInput(
                    (state.commission * 100).roundToInt().toString(),
                    { text ->
                        val digits = text.replace(USERS_NON_DIGITS, "")
                        val value = digits.take(9).toLongOrNull() ?: 0L
                        onChange(state.copy(commission = minOf(100L, value) / 100.0))
                    },
                    keyboardType = KeyboardType.Number,
                )
            }
        }
        SettingsField("Rol") {
            SettingsSelect(
                state.role.name,
                USERS_ROLE_OPTIONS,
                { value -> onChange(state.copy(role = UserRole.valueOf(value))) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SettingsField("Límite por número", Modifier.weight(1f)) {
                SettingsInput(
                    state.limitPerNumber,
                    { onChange(state.copy(limitPerNumber = saleLimitDigits(it))) },
                    placeholder = "Global: ${saleLimitText(globalLimits.perNumber)}",
                    keyboardType = KeyboardType.Number,
                )
            }
            SettingsField("Límite total", Modifier.weight(1f)) {
                SettingsInput(
                    state.limitTotal,
                    { onChange(state.copy(limitTotal = saleLimitDigits(it))) },
                    placeholder = "Global: ${saleLimitText(globalLimits.total)}",
                    keyboardType = KeyboardType.Number,
                )
            }
        }
        Text(
            "Piezas en el sorteo del día. Vacío = usa el límite global; 0 = sin límite.",
            style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400),
        )
        SettingsField("Excedente propio (piezas por número)") {
            SettingsInput(
                state.excessThreshold,
                { onChange(state.copy(excessThreshold = usersExcessDigits(it))) },
                placeholder = "Usar umbral del sorteo",
                keyboardType = KeyboardType.Decimal,
            )
        }
        Text(
            "El usuario ve y comparte su excedente desde Reportes. Vacío o 0 = usar el umbral del sorteo.",
            style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400),
        )
        if (error != null) {
            Text(error, style = webText(TwSize.xs, FontWeight.Bold, Tw.rose400))
        }
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsModalButton("Cancelar", onCancel, Modifier.weight(1f), primary = false, enabled = !saving)
            SettingsModalButton(
                if (saving) "Recalculando..." else "Guardar",
                onSave,
                Modifier.weight(1f),
                primary = true,
                enabled = !saving,
            )
        }
    }
}

@Composable
private fun UsersDeleteConfirm(onCancel: () -> Unit, onConfirm: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .padding(top = 12.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(Tw.red500.copy(alpha = 0.10f))
            .border(1.dp, Tw.red500.copy(alpha = 0.20f), shape)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "¿Seguro que quieres eliminar a este usuario?",
            style = webText(TwSize.sm, FontWeight.Bold, Color.White),
            textAlign = TextAlign.Center,
        )
        Text(
            "Esta acción no se puede deshacer.",
            style = webText(TwSize.xs, FontWeight.Normal, Tw.red300),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SettingsModalButton("Cancelar", onCancel, Modifier.weight(1f), primary = false, textSize = TwSize.xs)
            WebButton(
                text = "Sí, Eliminar",
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                height = 40.dp,
                shape = RoundedCornerShape(16.dp),
                background = Tw.red500,
                contentColor = Color.White,
                textSize = TwSize.xs,
            )
        }
    }
}

/** Port of AddUserForm. */
@Composable
private fun UsersAddUserModal(onDone: () -> Unit) {
    val store = LocalStore.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var commission by remember { mutableStateOf("25") }
    var role by remember { mutableStateOf(UserRole.VENDEDOR) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var created by remember { mutableStateOf<Pair<String, String>?>(null) }
    var shareStatus by remember { mutableStateOf<String?>(null) }

    fun handleCreateUser() {
        error = null
        // `required` attributes of the web form.
        if (name.isEmpty() || username.isEmpty() || pin.isEmpty() || password.isEmpty() || commission.isEmpty()) {
            error = "Completa todos los campos."
            return
        }
        loading = true
        scope.launch {
            try {
                val user = store.createUser(name, username, password, pin, commission, role)
                created = user.username to password
            } catch (e: StoreException) {
                error = e.message ?: "Ocurrió un error desconocido al crear el usuario."
            } finally {
                loading = false
            }
        }
    }

    val createdNow = created
    SettingsFormModal(
        title = if (createdNow != null) "Usuario Creado" else "Nuevo Usuario",
        icon = LR.drawable.lucide_ic_user_plus,
        onClose = onDone,
        dismissOnScrim = true,
        spacing = if (createdNow != null) 12.dp else 8.dp,
    ) {
        if (createdNow != null) {
            val shape = RoundedCornerShape(12.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("USUARIO", style = webText(TwSize.x10, FontWeight.Black, Tw.slate200, Tracking.widest))
                Text(createdNow.first, style = webText(TwSize.sm, FontWeight.Bold, Color.White))
                Text(
                    "CONTRASEÑA",
                    style = webText(TwSize.x10, FontWeight.Black, Tw.slate200, Tracking.widest),
                    modifier = Modifier.padding(top = 4.dp),
                )
                Text(createdNow.second, style = webText(TwSize.sm, FontWeight.Bold, Color.White))
            }
            shareStatus?.let { Text(it, style = webText(TwSize.xs, FontWeight.Bold, SettingsLime400)) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsModalButton("Cerrar", onDone, Modifier.weight(1f), primary = false)
                SettingsModalButton(
                    "Compartir",
                    {
                        shareStatus = when (usersShareCredentials(context, createdNow.first, createdNow.second)) {
                            UsersShareResult.COPIED -> "Credenciales copiadas."
                            UsersShareResult.FAILED -> "No se pudo compartir."
                            UsersShareResult.SHARED -> null
                        }
                    },
                    Modifier.weight(1f),
                    primary = true,
                    icon = LR.drawable.lucide_ic_share_2,
                )
            }
        } else {
            SettingsField("Nombre Completo") {
                SettingsInput(name, { name = it }, placeholder = "Ej. Juan Pérez")
            }
            SettingsField("Nombre de Usuario") {
                SettingsInput(username, { username = it.replace(USERS_WHITESPACE, "") }, placeholder = "Ej. juanp")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsField("PIN (4 dígitos)", Modifier.weight(1f)) {
                    SettingsInput(
                        pin,
                        { pin = it.replace(USERS_NON_DIGITS, "").take(4) },
                        placeholder = "0000",
                        keyboardType = KeyboardType.Number,
                    )
                }
                SettingsField("Contraseña", Modifier.weight(1f)) {
                    SettingsInput(password, { password = it }, password = true, keyboardType = KeyboardType.Password)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SettingsField("Rol", Modifier.weight(1f)) {
                    SettingsSelect(role.name, USERS_ROLE_OPTIONS, { role = UserRole.valueOf(it) })
                }
                SettingsField("Comisión (%)", Modifier.weight(1f)) {
                    SettingsInput(
                        commission,
                        { commission = it.replace(USERS_NON_DIGITS, "").take(3) },
                        placeholder = "25",
                        keyboardType = KeyboardType.Number,
                    )
                }
            }

            error?.let { SettingsErrorBox(it, LR.drawable.lucide_ic_triangle_alert) }

            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SettingsModalButton("Cancelar", onDone, Modifier.weight(1f), primary = false)
                SettingsModalButton(
                    if (loading) "Creando..." else "Crear Usuario",
                    { handleCreateUser() },
                    Modifier.weight(1f),
                    primary = true,
                    enabled = !loading,
                )
            }
        }
    }
}
