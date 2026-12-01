package com.byrios.balotaspa.ui.pages.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebButton
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.webText
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.math.roundToLong
import com.composables.icons.lucide.R as LR

private data class ProfileFeedback(val ok: Boolean, val text: String)

private enum class ProfilePanel { PIN, PASSWORD }

private val PROFILE_DIGITS = Regex("^\\d+$")

/** Port of ProfileSettingsSection.tsx. */
@Composable
internal fun SettingsProfileSection() {
    val store = LocalStore.current
    val currentUser = store.currentUser ?: return
    val isCEO = currentUser.role == UserRole.CEO
    val scope = rememberCoroutineScope()

    var isEditing by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var commission by remember { mutableStateOf("0") }
    var dataFeedback by remember { mutableStateOf<ProfileFeedback?>(null) }
    var isSavingData by remember { mutableStateOf(false) }

    var panel by remember { mutableStateOf<ProfilePanel?>(null) }
    var newPin by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var securityFeedback by remember { mutableStateOf<ProfileFeedback?>(null) }
    var isSavingPassword by remember { mutableStateOf(false) }

    fun startEditing() {
        name = currentUser.name
        commission = (currentUser.commission * 100).roundToLong().toString()
        dataFeedback = null
        isEditing = true
    }

    fun handleSaveData() {
        if (name.trim().isEmpty()) {
            dataFeedback = ProfileFeedback(false, "El nombre es obligatorio.")
            return
        }
        val changes = mutableMapOf<String, Any?>("name" to name.trim())
        if (isCEO) {
            val value = commission.toIntOrNull()
            if (!PROFILE_DIGITS.matches(commission) || value == null || value > 100) {
                dataFeedback = ProfileFeedback(false, "La comisión debe ser un entero entre 0 y 100.")
                return
            }
            changes["commission"] = value / 100.0
        }
        isSavingData = true
        scope.launch {
            try {
                store.updateUser(currentUser.id, changes)
                isEditing = false
                dataFeedback = ProfileFeedback(
                    true,
                    if (isCEO) "Datos guardados y comisiones recalculadas en todos los tickets y archivos." else "Datos actualizados.",
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                dataFeedback = ProfileFeedback(false, e.message ?: "No se pudieron guardar los datos.")
            } finally {
                isSavingData = false
            }
        }
    }

    fun togglePanel(next: ProfilePanel) {
        securityFeedback = null
        panel = if (panel == next) null else next
    }

    fun handleUpdatePin() {
        if (newPin.length < 4) {
            securityFeedback = ProfileFeedback(false, "El PIN debe contener entre 4 y 6 dígitos.")
            return
        }
        scope.launch {
            try {
                store.updateUser(currentUser.id, mapOf("pin" to newPin))
                newPin = ""
                panel = null
                securityFeedback = ProfileFeedback(true, "PIN actualizado.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                securityFeedback = ProfileFeedback(false, "No se pudo actualizar el PIN.")
            }
        }
    }

    fun handleUpdatePassword() {
        if (newPassword.length < 6) {
            securityFeedback = ProfileFeedback(false, "La contraseña debe tener al menos 6 caracteres.")
            return
        }
        if (newPassword != confirmPassword) {
            securityFeedback = ProfileFeedback(false, "Las contraseñas no coinciden.")
            return
        }
        val authUser = FirebaseAuth.getInstance().currentUser
        if (authUser == null) {
            securityFeedback = ProfileFeedback(false, "No hay una sesión activa.")
            return
        }
        isSavingPassword = true
        scope.launch {
            try {
                authUser.updatePassword(newPassword).await()
                newPassword = ""
                confirmPassword = ""
                panel = null
                securityFeedback = ProfileFeedback(true, "Contraseña actualizada.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: FirebaseAuthRecentLoginRequiredException) {
                securityFeedback = ProfileFeedback(false, "Por seguridad, cierra sesión, vuelve a entrar e inténtalo de nuevo.")
            } catch (e: Exception) {
                securityFeedback = ProfileFeedback(false, "No se pudo actualizar la contraseña.")
            } finally {
                isSavingPassword = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ProfileCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val avatarShape = RoundedCornerShape(12.dp)
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(avatarShape)
                        .background(Brand.primary.copy(alpha = 0.20f))
                        .border(1.dp, Brand.primary.copy(alpha = 0.30f), avatarShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        currentUser.name.take(1),
                        style = webText(TwSize.lg, FontWeight.Black, Brand.primary),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        currentUser.name,
                        style = webText(TwSize.sm, FontWeight.Bold, Color.White),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${currentUser.role.label} • ID: ${currentUser.sellerId ?: ""}".uppercase(),
                        style = webText(TwSize.xs, FontWeight.Bold, Tw.slate500, Tracking.widest),
                    )
                }
            }
        }

        ProfileCard {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "DATOS DEL USUARIO",
                    style = webText(TwSize.sm, FontWeight.Black, Color.White, Tracking.widest),
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp),
                )
                if (!isEditing) {
                    WebButton(
                        text = "Editar",
                        onClick = { startEditing() },
                        height = 32.dp,
                        shape = RoundedCornerShape(8.dp),
                        background = Color.White.copy(alpha = 0.10f),
                        contentColor = Color.White,
                        textSize = TwSize.xs,
                        icon = LR.drawable.lucide_ic_pen,
                        weight = FontWeight.Bold,
                        tracking = Tracking.wider,
                        iconSize = 14.dp,
                    )
                }
            }

            if (isEditing) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SettingsField("Nombre") {
                        SettingsInput(name, { name = it })
                    }
                    SettingsField("Usuario") {
                        SettingsInput(currentUser.username, {}, enabled = false)
                    }
                    if (isCEO) {
                        SettingsField("Comisión (%)") {
                            SettingsInput(
                                commission,
                                { commission = it.filter(Char::isDigit).take(3) },
                                keyboardType = KeyboardType.Number,
                            )
                        }
                    }
                    dataFeedback?.let { ProfileFeedbackMessage(it) }
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        SettingsModalButton(
                            "Cancelar",
                            {
                                isEditing = false
                                dataFeedback = null
                            },
                            Modifier.weight(1f),
                            primary = false,
                            enabled = !isSavingData,
                        )
                        SettingsModalButton(
                            if (isSavingData) "Recalculando..." else "Guardar",
                            { handleSaveData() },
                            Modifier.weight(1f),
                            primary = true,
                            enabled = !isSavingData,
                        )
                    }
                }
            } else {
                val rows = listOf(
                    "Nombre" to currentUser.name,
                    "Usuario" to "@${currentUser.username}",
                    "Rol" to currentUser.role.label,
                    "Comisión" to "${(currentUser.commission * 100).roundToLong()}%",
                )
                rows.forEachIndexed { index, (label, value) ->
                    ProfileInfoRow(label, value, last = index == rows.lastIndex)
                }
                dataFeedback?.let {
                    Spacer(Modifier.height(8.dp))
                    ProfileFeedbackMessage(it)
                }
            }
        }

        ProfileCard(spacing = 8) {
            Text(
                "SEGURIDAD",
                style = webText(TwSize.sm, FontWeight.Black, Color.White, Tracking.widest),
                modifier = Modifier.padding(horizontal = 4.dp),
            )

            ProfileSecurityRow("Cambiar PIN de Seguridad", LR.drawable.lucide_ic_lock, panel == ProfilePanel.PIN) {
                togglePanel(ProfilePanel.PIN)
            }
            ProfileExpandable(panel == ProfilePanel.PIN) {
                SettingsField("Nuevo PIN (4 a 6 dígitos)") {
                    SettingsInput(
                        newPin,
                        { newPin = it.filter(Char::isDigit).take(6) },
                        keyboardType = KeyboardType.NumberPassword,
                        password = true,
                    )
                }
                SettingsModalButton("Actualizar PIN", { handleUpdatePin() }, Modifier.fillMaxWidth(), primary = true)
            }

            ProfileSecurityRow("Cambiar Contraseña", LR.drawable.lucide_ic_key_round, panel == ProfilePanel.PASSWORD) {
                togglePanel(ProfilePanel.PASSWORD)
            }
            ProfileExpandable(panel == ProfilePanel.PASSWORD) {
                SettingsField("Nueva contraseña") {
                    SettingsInput(newPassword, { newPassword = it }, keyboardType = KeyboardType.Password, password = true)
                }
                SettingsField("Confirmar contraseña") {
                    SettingsInput(confirmPassword, { confirmPassword = it }, keyboardType = KeyboardType.Password, password = true)
                }
                SettingsModalButton(
                    if (isSavingPassword) "Guardando..." else "Actualizar Contraseña",
                    { handleUpdatePassword() },
                    Modifier.fillMaxWidth(),
                    primary = true,
                    enabled = !isSavingPassword,
                )
            }

            securityFeedback?.let { ProfileFeedbackMessage(it) }
        }
    }
}

/** `bg-white/5 rounded-2xl p-3 border border-white/10`. */
@Composable
private fun ProfileCard(spacing: Int = 0, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(spacing.dp),
        content = content,
    )
}

@Composable
private fun ProfileInfoRow(label: String, value: String, last: Boolean) {
    Column {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                label.uppercase(),
                style = webText(TwSize.x10, FontWeight.Black, Tw.slate200, Tracking.widest),
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.weight(1f))
            Text(
                value,
                style = webText(TwSize.sm, FontWeight.Bold, Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (!last) Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
    }
}

@Composable
private fun ProfileFeedbackMessage(feedback: ProfileFeedback) {
    val color = if (feedback.ok) SettingsLime400 else Tw.rose400
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.20f), shape)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LIcon(
            if (feedback.ok) LR.drawable.lucide_ic_circle_check else LR.drawable.lucide_ic_circle_alert,
            size = 16.dp,
            tint = color,
        )
        Spacer(Modifier.width(8.dp))
        Text(feedback.text, style = webText(TwSize.xs, FontWeight.Bold, color))
    }
}

@Composable
private fun ProfileSecurityRow(label: String, icon: Int, open: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    WebClickable(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape),
        pressedScale = 1f,
        onClick = onClick,
    ) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            LIcon(icon, size = 18.dp, tint = Tw.slate400)
            Spacer(Modifier.width(12.dp))
            Text(label, style = webText(TwSize.sm, FontWeight.Bold, Color.White), modifier = Modifier.weight(1f))
            LIcon(
                LR.drawable.lucide_ic_chevron_right,
                Modifier.rotate(if (open) 90f else 0f),
                16.dp,
                Tw.slate600,
            )
        }
    }
}

@Composable
private fun ProfileExpandable(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        val shape = RoundedCornerShape(12.dp)
        Column(
            Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(Color.Black.copy(alpha = 0.20f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            content = content,
        )
    }
}
