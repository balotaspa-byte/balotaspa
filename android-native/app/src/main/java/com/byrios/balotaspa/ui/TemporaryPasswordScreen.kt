package com.byrios.balotaspa.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.AppStore
import com.byrios.balotaspa.core.StoreException
import kotlinx.coroutines.launch

@Composable
internal fun TemporaryPasswordScreen(store: AppStore) {
    val scope = rememberCoroutineScope()
    var code by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("Cambia tu contraseña temporal", style = webText(TwSize.xl, FontWeight.Black, Color.White))
        Text("Escribe el código privado que te dio el administrador. Antes de usar BalotasPa, elige una contraseña que solo conozcas tú.",
            style = webText(TwSize.sm, FontWeight.Normal, Tw.slate300))
        WebInput(code, { code = it }, placeholder = "Código privado de un solo uso", password = true,
            keyboardType = KeyboardType.Password, modifier = Modifier.fillMaxWidth())
        WebInput(password, { password = it }, placeholder = "Nueva contraseña", password = true,
            keyboardType = KeyboardType.Password, modifier = Modifier.fillMaxWidth())
        WebInput(confirm, { confirm = it }, placeholder = "Confirmar contraseña", password = true,
            keyboardType = KeyboardType.Password, modifier = Modifier.fillMaxWidth())
        error?.let { Text(it, style = webText(TwSize.sm, FontWeight.Bold, Tw.red400)) }
        WebButton(
            if (busy) "Guardando…" else "Cambiar contraseña",
            {
                if (!busy) {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            store.completeTemporaryPasswordChange(code, password, confirm)
                        } catch (e: StoreException) {
                            error = e.message
                        } finally {
                            busy = false
                        }
                    }
                }
            },
            Modifier.fillMaxWidth(), enabled = !busy, background = Brand.primary,
        )
        WebButton("Volver al inicio", store::signOut, Modifier.fillMaxWidth(), enabled = !busy)
    }
}
