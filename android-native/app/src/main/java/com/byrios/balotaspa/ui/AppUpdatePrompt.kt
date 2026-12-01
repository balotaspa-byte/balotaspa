package com.byrios.balotaspa.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.BuildConfig
import com.byrios.balotaspa.update.AppUpdater
import com.byrios.balotaspa.update.UpdatePhase
import java.util.Locale
import com.composables.icons.lucide.R as LR

/** Aviso de nueva versión: descarga e instala con el instalador de Android. Obligatoria = no se puede cerrar. */
@Composable
fun AppUpdatePrompt(updater: AppUpdater) {
    val info = updater.update ?: return
    if (!updater.isVisible) return
    val phase = updater.phase
    val downloading = phase is UpdatePhase.Downloading
    val canDismiss = !info.mandatory && !downloading

    WebModal(onDismiss = { updater.dismiss() }, dismissOnScrim = canDismiss, bottom = false) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Brand.primary.copy(alpha = 0.10f))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LIcon(LR.drawable.lucide_ic_download, size = 40.dp, tint = Brand.primary)
            Spacer(Modifier.height(12.dp))
            Text("Nueva versión disponible", style = webText(TwSize.lg, FontWeight.Black), textAlign = TextAlign.Center)
            Text(
                "BalotasPa ${info.versionName} · tienes la ${BuildConfig.VERSION_NAME}",
                style = webText(TwSize.xs, FontWeight.Medium, Tw.slate300),
                textAlign = TextAlign.Center,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.primary.copy(alpha = 0.20f)))
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (info.notes.isNotEmpty()) Text(info.notes, style = webText(TwSize.sm, FontWeight.Normal, Color.White))
            if (info.mandatory) {
                Text(
                    "Esta actualización es obligatoria para seguir usando BalotasPa.",
                    style = webText(TwSize.xs, FontWeight.Bold, Tw.amber400),
                )
            }
            when (phase) {
                UpdatePhase.Available -> UpdateHint(
                    if (info.size > 0) "Descarga de ${megabytes(info.size)}. Android te pedirá confirmar la instalación."
                    else "Android te pedirá confirmar la instalación.",
                )
                is UpdatePhase.Downloading -> UpdateProgress(phase.progress)
                UpdatePhase.NeedsPermission -> UpdateHint(
                    "Activa «Permitir desde esta fuente» para BalotasPa en los ajustes que se abrieron y vuelve a la app.",
                )
                UpdatePhase.ReadyToInstall -> UpdateHint("Si cancelaste la instalación, toca «Instalar» otra vez.")
                is UpdatePhase.Failed -> UpdateError(phase.message)
            }
            WhiteButton(
                text = when (phase) {
                    UpdatePhase.Available -> "Actualizar ahora"
                    is UpdatePhase.Downloading -> "Descargando…"
                    UpdatePhase.NeedsPermission -> "Abrir ajustes"
                    UpdatePhase.ReadyToInstall -> "Instalar"
                    is UpdatePhase.Failed -> "Reintentar"
                },
                enabled = !downloading,
                height = 52.dp,
                shape = RoundedCornerShape(16.dp),
                icon = LR.drawable.lucide_ic_download,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (phase == UpdatePhase.NeedsPermission) updater.openInstallPermissionSettings() else updater.start()
                },
            )
            if (canDismiss) {
                Text(
                    "Más tarde",
                    style = webText(TwSize.sm, FontWeight.Bold, Tw.slate400),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().noRippleClick { updater.dismiss() }.padding(vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun UpdateHint(text: String) {
    Text(text, style = webText(TwSize.xs, FontWeight.Medium, Tw.slate300))
}

@Composable
private fun UpdateProgress(progress: Float?) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.10f)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress ?: 0.05f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(50))
                    .background(Brand.primary),
            )
        }
        Text(
            progress?.let { "Descargando… ${(it * 100).toInt()}%" } ?: "Descargando…",
            style = webText(TwSize.xs, FontWeight.Bold, Tw.slate300),
        )
    }
}

@Composable
private fun UpdateError(message: String) {
    val shape = RoundedCornerShape(12.dp)
    Text(
        message,
        style = webText(TwSize.xs, FontWeight.Bold, Tw.rose400),
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Tw.rose400.copy(alpha = 0.10f))
            .border(1.dp, Tw.rose400.copy(alpha = 0.20f), shape)
            .padding(12.dp),
    )
}

private fun megabytes(bytes: Long): String = String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
