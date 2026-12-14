package com.byrios.balotaspa.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.getBusinessDate
import com.byrios.balotaspa.core.rememberMinuteTick
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.Dialogs
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.LocalBacking
import com.byrios.balotaspa.ui.BackingPending
import com.byrios.balotaspa.ui.SelectOption
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebButton
import com.byrios.balotaspa.ui.WebSelect
import com.byrios.balotaspa.ui.noRippleClick
import com.byrios.balotaspa.ui.pages.dashboard.DashboardReceipt
import com.byrios.balotaspa.ui.pages.dashboard.DashboardRow
import com.byrios.balotaspa.ui.pages.dashboard.dashboardComputeData
import com.byrios.balotaspa.ui.pages.dashboard.dashboardMoney
import com.byrios.balotaspa.ui.pages.reports.ReportHiddenCapture
import com.byrios.balotaspa.ui.pages.reports.reportNameCollator
import com.byrios.balotaspa.ui.pages.reports.reportShareBitmap
import com.byrios.balotaspa.ui.rememberCaptureController
import com.byrios.balotaspa.ui.webText
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

/** Port of DashboardPage.tsx (Panel del negocio, CEO only). */
@Composable
fun DashboardPage() {
    val store = LocalStore.current
    val currentUser = store.currentUser
    val users = store.users
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    var scope by rememberSaveable { mutableStateOf("global") }
    var selectedUserId by rememberSaveable { mutableStateOf("") }
    val sortedUsers = remember(users) { users.sortedWith { a, b -> reportNameCollator.compare(a.name, b.name) } }
    val scopeUserId = if (scope == "user") selectedUserId.takeIf { it.isNotEmpty() } ?: sortedUsers.firstOrNull()?.id else null
    val scopeUser = scopeUserId?.let { id -> sortedUsers.firstOrNull { it.id == id } }
    val scopeLabel = if (scopeUser != null) "Usuario: ${scopeUser.name}" else "Global"
    val backing = LocalBacking.current ?: return BackingPending()
    val tick = rememberMinuteTick()
    val data = remember(backing, users, scopeUserId) {
        dashboardComputeData(backing, users, scopeUserId)
    }
    val captureController = rememberCaptureController()
    var isSharing by remember { mutableStateOf(false) }
    val date = store.activeDrawDay?.let { java.time.LocalDate.ofEpochDay(it).toString() } ?: getBusinessDate()
    val time = remember(tick) {
        val now = LocalTime.now()
        formatAMPM("${now.hour.toString().padStart(2, '0')}:${now.minute.toString().padStart(2, '0')}")
    }

    if (currentUser == null || currentUser.role != UserRole.CEO) return

    fun handleShare() {
        isSharing = true
        coroutineScope.launch {
            try {
                val bitmap = captureController.capture()
                reportShareBitmap(
                    context,
                    bitmap,
                    "panel-negocio-$date.png",
                    "Panel BalotasPa - $date",
                    "¿Cómo va el negocio? $date $time\n$scopeLabel\nUtilidad: ${dashboardMoney(data.utility)}\n" +
                        "Ventas: $${formatCurrency(data.sales)}\n" +
                        "*${(currentUser.name.ifEmpty { currentUser.username.ifEmpty { "USUARIO" } }).uppercase()}*",
                    "Compartir panel del negocio",
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                android.util.Log.e("DashboardPage", "Error al compartir el panel", error)
                Dialogs.alert("No se pudo generar o compartir la imagen del panel.")
            } finally {
                isSharing = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Brand.darkBg)) {
        ReportHiddenCapture(captureController, 600.dp) {
            DashboardReceipt(data = data, date = date, time = time, scopeLabel = scopeLabel)
        }

        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 16.dp, bottom = 96.dp),
        ) {
            // Header
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("¿CÓMO VA EL NEGOCIO?", style = webText(TwSize.sm, FontWeight.Black, Color.White))
                    Spacer(Modifier.height(4.dp))
                    Text("$date · Corte $time", style = webText(TwSize.x10, FontWeight.Bold, Tw.slate400))
                }
                Spacer(Modifier.width(8.dp))
                WebButton(
                    text = if (isSharing) "Generando..." else "Compartir",
                    onClick = { handleShare() },
                    enabled = !isSharing,
                    height = 36.dp,
                    shape = RoundedCornerShape(8.dp),
                    background = Color.White.copy(alpha = 0.05f),
                    contentColor = Color.White,
                    textSize = TwSize.x10,
                    icon = LR.drawable.lucide_ic_share_2,
                    border = Color.White.copy(alpha = 0.10f),
                    tracking = Tracking.normal,
                    uppercase = false,
                    iconSize = 14.dp,
                )
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))

            // Scope selector
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                val shape = RoundedCornerShape(8.dp)
                Row(
                    Modifier
                        .clip(shape)
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                        .padding(2.dp),
                ) {
                    listOf("global" to "Global", "user" to "Por usuario").forEach { (id, label) ->
                        val active = scope == id
                        Box(
                            Modifier
                                .height(32.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (active) Color.White else Color.Transparent)
                                .noRippleClick { scope = id }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                label.uppercase(),
                                style = webText(TwSize.x10, FontWeight.Black, if (active) Tw.violet950 else Tw.slate300, Tracking.wide),
                            )
                        }
                    }
                }
                if (scope == "user") {
                    Spacer(Modifier.width(8.dp))
                    WebSelect(
                        value = scopeUserId ?: "",
                        options = sortedUsers.map { SelectOption(it.id, it.name) },
                        onSelect = { selectedUserId = it },
                        modifier = Modifier.weight(1f),
                        textStyle = webText(TwSize.xs, FontWeight.Bold, Color.White),
                        background = Brand.cardBg,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    )
                }
            }

            // Utility hero
            val positive = data.utility >= 0
            val heroShape = RoundedCornerShape(16.dp)
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp)
                    .clip(heroShape)
                    .background(if (positive) Tw.emerald500.copy(alpha = 0.15f) else Tw.rose500.copy(alpha = 0.15f))
                    .border(1.dp, if (positive) Tw.emerald400.copy(alpha = 0.30f) else Tw.rose400.copy(alpha = 0.30f), heroShape)
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val tint = if (positive) Color(0xFFA7F3D0) else Color(0xFFFECDD3)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LIcon(LR.drawable.lucide_ic_trending_up, size = 13.dp, tint = tint)
                    Spacer(Modifier.width(6.dp))
                    Text("UTILIDAD DE HOY", style = webText(TwSize.x10, FontWeight.Black, tint, Tracking.widest))
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    dashboardMoney(data.utility),
                    style = webText(TwSize.x4l, FontWeight.Black, Color.White).copy(lineHeight = 40.sp),
                    textAlign = TextAlign.Center,
                )
            }

            // Cards
            Column(Modifier.fillMaxWidth().padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DashboardCard(LR.drawable.lucide_ic_receipt, "Ventas respaldadas", "$${formatCurrency(data.sales)}", Color.White, Modifier.weight(1f))
                    DashboardCard(LR.drawable.lucide_ic_trophy, "Premios", dashboardMoney(data.prizes), Tw.rose300, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DashboardCard(LR.drawable.lucide_ic_percent, "Comisión", dashboardMoney(data.commission), Tw.blue300, Modifier.weight(1f))
                    DashboardCard(LR.drawable.lucide_ic_ticket, "Tickets", data.ticketCount.toString(), Color.White, Modifier.weight(1f))
                }
            }

            if (scopeUser == null) {
                val shape = RoundedCornerShape(12.dp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .clip(shape)
                        .background(Color.White.copy(alpha = 0.05f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LIcon(LR.drawable.lucide_ic_users, size = 13.dp, tint = Tw.slate300)
                    Spacer(Modifier.width(8.dp))
                    val count = data.sellers.size
                    Text(
                        "$count ${if (count == 1) "usuario ha vendido" else "usuarios han vendido"} en este sorteo".uppercase(),
                        style = webText(TwSize.x10, FontWeight.Black, Tw.slate300, Tracking.widest),
                    )
                }
            }

            Column(Modifier.fillMaxWidth().padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (scopeUser == null) DashboardRanking("Ventas por usuario", data.sellers)
                DashboardRanking("Ventas por sorteo", data.draws)
            }
        }
    }
}

@Composable
private fun DashboardCard(icon: Int, label: String, value: String, color: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            LIcon(icon, size = 12.dp, tint = Tw.slate400)
            Spacer(Modifier.width(6.dp))
            Text(label.uppercase(), style = webText(TwSize.x9, FontWeight.Black, Tw.slate400, Tracking.widest), maxLines = 1)
        }
        Spacer(Modifier.height(8.dp))
        Text(value, style = webText(TwSize.lg, FontWeight.Black, color))
    }
}

@Composable
private fun DashboardRanking(title: String, rows: List<DashboardRow>) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title.uppercase(),
            style = webText(TwSize.x10, FontWeight.Black, Tw.slate400, Tracking.widest),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        if (rows.isEmpty()) {
            Text(
                "Aún no hay ventas en este sorteo.",
                style = webText(TwSize.xs, FontWeight.Bold, Tw.slate500),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 16.dp),
            )
        } else {
            rows.forEachIndexed { index, row ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${index + 1}",
                            style = webText(TwSize.x10, FontWeight.Bold, Tw.slate500),
                            modifier = Modifier.width(16.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            row.label,
                            style = webText(TwSize.xs, FontWeight.Bold, Tw.slate200),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("$${formatCurrency(row.sales)}", style = webText(TwSize.xs, FontWeight.Black, Color.White))
                }
            }
        }
    }
}
