package com.byrios.balotaspa

import java.util.Locale

internal fun loginEmailForUsername(username: String, adminEmail: String): String {
    val normalized = username.trim().lowercase(Locale.ROOT)
    require(normalized.isNotEmpty() && normalized.none { it.isWhitespace() || it == '@' }) {
        "Ingresa un usuario válido, sin espacios ni correo."
    }
    if (normalized == "admin01") {
        val email = adminEmail.trim().lowercase(Locale.ROOT)
        require(email.isNotEmpty()) { "Falta configurar el correo del administrador de BalotasPa." }
        return email
    }
    return "$normalized@lottopro.system"
}
