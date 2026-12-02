package com.byrios.balotaspa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.AppStore
import com.byrios.balotaspa.core.Page
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.print.PrinterManager
import com.byrios.balotaspa.update.AppUpdater
import com.byrios.balotaspa.ui.pages.ArchivePage
import com.byrios.balotaspa.ui.pages.DashboardPage
import com.byrios.balotaspa.ui.pages.HistoryPage
import com.byrios.balotaspa.ui.pages.ResultsPage
import com.byrios.balotaspa.ui.pages.SalesPage
import com.byrios.balotaspa.ui.pages.SettingsPage
import com.byrios.balotaspa.ui.pages.SettlementPage
import com.byrios.balotaspa.ui.pages.StatsPage
import com.byrios.balotaspa.ui.pages.WinnersPage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

val LocalStore = staticCompositionLocalOf<AppStore> { error("AppStore no disponible") }
val LocalPrinter = staticCompositionLocalOf<PrinterManager> { error("PrinterManager no disponible") }

@Composable
fun BalotasApp(store: AppStore, printer: PrinterManager, updater: AppUpdater) {
    CompositionLocalProvider(LocalStore provides store, LocalPrinter provides printer) {
        Box(Modifier.fillMaxSize().background(Brand.darkBg)) {
            when {
                store.authLoading -> LoadingScreen()
                store.pendingPasswordEmail != null -> key(store.pendingPasswordEmail) { TemporaryPasswordScreen(store) }
                store.currentUser == null -> LoginScreen(store)
                else -> key(store.currentUser?.id, store.currentUser?.role) { MainShell(store) }
            }
            AnimatedVisibility(store.currentUser != null && store.showWelcome, enter = fadeIn(), exit = fadeOut()) {
                WelcomeOverlay(store.currentUser?.name.orEmpty(), store::dismissWelcome)
            }
            if (!store.isOnline) OfflineScreen(store)
            AppUpdatePrompt(updater)
            DialogHost()
        }
    }
}

@Composable
private fun LoadingScreen() {
    Column(
        Modifier.fillMaxSize().background(Brand.darkBg),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppLogo(64.dp, shape = RoundedCornerShape(16.dp))
        Spacer(Modifier.height(12.dp))
        Text("CARGANDO BALOTASPA", style = webText(TwSize.xs, FontWeight.Bold, Color.White, Tracking.widest))
    }
}

@Composable
private fun LoginScreen(store: AppStore) {
    var username by remember { mutableStateOf(store.rememberedUsername) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var rememberMe by remember { mutableStateOf(store.rememberedUsername.isNotEmpty()) }
    val inputShape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    0f to Color(0xFF4C1D75),
                    0.48f to Color(0xFF1C1034),
                    1f to Color(0xFF100B1E),
                    center = Offset(Float.POSITIVE_INFINITY / 2, 0f),
                    radius = 1600f,
                ),
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 448.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(32.dp))
                .background(Color(0xF21E1434))
                .border(1.dp, Tw.violet300.copy(alpha = 0.15f), RoundedCornerShape(32.dp))
                .padding(24.dp),
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AppLogo(80.dp, shape = RoundedCornerShape(22.dp))
                Spacer(Modifier.height(16.dp))
                Text("BalotasPa", style = webText(TwSize.x3l, FontWeight.Black, Color.White, Tracking.tight))
                Spacer(Modifier.height(8.dp))
                Text("Bienvenido, inicia sesión para continuar", style = webText(TwSize.sm, FontWeight.Normal, Color.White))
            }
            store.authError?.let { error ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 24.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Tw.red500.copy(alpha = 0.10f))
                        .border(1.dp, Tw.red500.copy(alpha = 0.20f), RoundedCornerShape(16.dp))
                        .padding(16.dp),
                ) {
                    Text(
                        error.uppercase(),
                        style = webText(TwSize.xs, FontWeight.Bold, Tw.red500, Tracking.tight),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            Text("USUARIO", style = webText(TwSize.xs, FontWeight.Bold, Color.White, Tracking.wide))
            Spacer(Modifier.height(8.dp))
            WebInput(
                value = username,
                onValueChange = { username = it },
                placeholder = "Escribe tu usuario",
                keyboardType = KeyboardType.Email,
                background = Color.White.copy(alpha = 0.05f),
                borderColor = Tw.violet200.copy(alpha = 0.15f),
                focusColor = Tw.violet400,
                placeholderColor = Tw.violet200.copy(alpha = 0.4f),
                shape = inputShape,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
            Text("CONTRASEÑA", style = webText(TwSize.xs, FontWeight.Bold, Color.White, Tracking.wide))
            Spacer(Modifier.height(8.dp))
            WebInput(
                value = password,
                onValueChange = { password = it },
                placeholder = "••••••••",
                password = !showPassword,
                keyboardType = KeyboardType.Password,
                background = Color.White.copy(alpha = 0.05f),
                borderColor = Tw.violet200.copy(alpha = 0.15f),
                focusColor = Tw.violet400,
                placeholderColor = Tw.violet200.copy(alpha = 0.4f),
                shape = inputShape,
                contentPadding = PaddingValues(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
                modifier = Modifier.fillMaxWidth(),
                onDone = { store.signIn(username, password, rememberMe) },
                trailing = {
                    LIcon(
                        if (showPassword) LR.drawable.lucide_ic_eye_off else LR.drawable.lucide_ic_eye,
                        Modifier.noRippleClick { showPassword = !showPassword },
                        20.dp,
                        Tw.violet200.copy(alpha = 0.7f),
                    )
                },
            )
            Spacer(Modifier.height(16.dp))
            Row(
                Modifier.noRippleClick { rememberMe = !rememberMe }.padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(16.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (rememberMe) Tw.violet500 else Color.White)
                        .border(1.dp, if (rememberMe) Tw.violet500 else Tw.slate500, RoundedCornerShape(3.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (rememberMe) LIcon(LR.drawable.lucide_ic_check, size = 12.dp, tint = Color.White)
                }
                Spacer(Modifier.width(8.dp))
                Text("Recordar usuario", style = webText(TwSize.xs, FontWeight.Normal, Color.White))
            }
            Spacer(Modifier.height(32.dp))
            WebButton(
                text = "Iniciar Sesión",
                onClick = { store.signIn(username, password, rememberMe) },
                modifier = Modifier.fillMaxWidth(),
                background = Color.White,
                contentColor = Tw.violet950,
                weight = FontWeight.Bold,
            )
            Spacer(Modifier.height(8.dp))
            WebButton("Usar contraseña temporal", { store.beginTemporaryPasswordChange(username, password) }, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun WelcomeOverlay(name: String, onDone: () -> Unit) {
    LaunchedEffect(Unit) {
        delay(5000)
        onDone()
    }
    val rings = remember { List(5) { Animatable(0f) } }
    val logo = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        rings.forEachIndexed { index, ring ->
            launch {
                delay(160L * index)
                ring.animateTo(1f, tween(1900, easing = FastOutSlowInEasing))
            }
        }
        logo.animateTo(1f, tween(2000, easing = FastOutSlowInEasing))
    }
    Box(Modifier.fillMaxSize().background(Brand.appBottom).noRippleClick { }, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(144.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(64.dp).blur(40.dp).clip(CircleShape).background(Brand.primary.copy(alpha = 0.2f)))
                rings.forEachIndexed { index, ring ->
                    val progress = ring.value
                    val rotation = -360f + progress * (if (index % 2 == 0) 1440f else -720f)
                    val opacity = if (progress < 0.5f) progress * 2 else (1f - progress) * 2
                    Canvas(
                        Modifier
                            .size(80.dp)
                            .graphicsLayer {
                                scaleX = 0.08f + progress * 3.12f
                                scaleY = scaleX
                                rotationZ = rotation
                                alpha = opacity.coerceIn(0f, 1f)
                            },
                    ) {
                        val stroke = Stroke(3.dp.toPx())
                        drawArc(Brand.primary, -90f, 90f, false, style = stroke, size = Size(size.width, size.height))
                        drawArc(Brand.primary.copy(alpha = 0.7f), 0f, 90f, false, style = stroke, size = Size(size.width, size.height))
                    }
                }
                val t = logo.value
                val scale = if (t < 0.7f) 0.04f + (t / 0.7f) * (1.22f - 0.04f) else 1.22f - ((t - 0.7f) / 0.3f) * 0.22f
                val rotation = if (t < 0.7f) -1080f + (t / 0.7f) * 1100f else 20f - ((t - 0.7f) / 0.3f) * 20f
                Box(
                    Modifier
                        .size(80.dp)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            rotationZ = rotation
                            alpha = (t * 3f).coerceAtMost(1f)
                        }
                        .clip(RoundedCornerShape(16.dp))
                        .border(1.dp, Brand.primary.copy(alpha = 0.3f), RoundedCornerShape(16.dp)),
                ) { AppLogo(80.dp, shape = RoundedCornerShape(16.dp)) }
            }
            Spacer(Modifier.height(16.dp))
            Text("BalotasPa", style = webText(TwSize.xl, FontWeight.Black))
            Spacer(Modifier.height(4.dp))
            Text("Bienvenido, $name", style = webText(TwSize.sm, FontWeight.SemiBold, Tw.slate300))
        }
    }
}

@Composable
private fun OfflineScreen(store: AppStore) {
    var retrying by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        while (true) {
            delay(8000)
            store.retryConnection()
        }
    }
    val spin = rememberInfiniteTransition(label = "retry").animateFloat(
        0f, -360f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "retry",
    )
    Box(
        Modifier.fillMaxSize().background(Brand.appBottom).noRippleClick { }.padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .widthIn(max = 384.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White.copy(alpha = 0.05f))
                .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(24.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(Tw.orange500.copy(alpha = 0.10f))
                    .border(1.dp, Tw.orange400.copy(alpha = 0.40f), CircleShape),
                contentAlignment = Alignment.Center,
            ) { LIcon(LR.drawable.lucide_ic_wifi_off, size = 28.dp, tint = Tw.orange300) }
            Spacer(Modifier.height(16.dp))
            Text("SIN CONEXIÓN", style = webText(TwSize.x2l, FontWeight.Black, Color.White, 0.2.em))
            Spacer(Modifier.height(12.dp))
            Text(
                "Revisa tu conexión a internet y vuelve a intentarlo. La app queda bloqueada hasta que el servidor responda de nuevo.",
                style = webText(TwSize.sm, FontWeight.Normal, Tw.slate300).copy(lineHeight = 24.sp),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            WebClickable(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .alpha(if (retrying) 0.6f else 1f)
                    .padding(vertical = 12.dp),
                enabled = !retrying,
                onClick = {
                    retrying = true
                    scope.launch {
                        store.retryConnection()
                        delay(1500)
                        retrying = false
                    }
                },
            ) {
                Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                    LIcon(LR.drawable.lucide_ic_rotate_ccw, Modifier.rotate(if (retrying) spin.value else 0f), 16.dp, Tw.violet950)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (retrying) "REINTENTANDO..." else "REINTENTAR",
                        style = webText(TwSize.sm, FontWeight.Black, Tw.violet950, 0.2.em),
                    )
                }
            }
        }
    }
}

@Composable
private fun MainShell(store: AppStore) {
    var sidebarOpen by remember { mutableStateOf(false) }
    BackHandler(enabled = sidebarOpen) { sidebarOpen = false }
    BackHandler(enabled = !sidebarOpen && store.currentPage != Page.SALES) { store.currentPage = Page.SALES }
    Box(Modifier.fillMaxSize().background(AppBackground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            GlobalHeader(store) { sidebarOpen = true }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                key(if (store.currentPage == Page.SETTINGS) null else store.activeDrawDay) {
                    when (store.currentPage) {
                        Page.SALES -> SalesPage()
                        Page.HISTORY -> HistoryPage()
                        Page.STATS -> StatsPage()
                        Page.RESULTS -> ResultsPage()
                        Page.SETTINGS -> SettingsPage()
                        Page.WINNERS -> WinnersPage()
                        Page.SETTLEMENT -> SettlementPage()
                        Page.DASHBOARD -> DashboardPage()
                        Page.ARCHIVES -> ArchivePage()
                    }
                }
            }
            BottomNav(store.currentPage) { store.currentPage = it }
        }
        Sidebar(store, sidebarOpen) { sidebarOpen = false }
    }
}

@Composable
private fun GlobalHeader(store: AppStore, onMenu: () -> Unit) {
    val userId = store.currentUser?.id
    val own = store.tickets.filter { it.userId == userId }
    val sales = own.sumOf { it.total }
    val commission = Math.round(own.sumOf { it.commission } * 100) / 100.0
    val prizes = own.sumOf { it.totalPrize ?: 0.0 }
    val utility = Math.round((sales - commission - prizes) * 100) / 100.0
    Row(
        Modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(Brand.darkBg)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        WebClickable(Modifier.padding(8.dp), pressedScale = 0.9f, onClick = onMenu) {
            LIcon(LR.drawable.lucide_ic_menu, Modifier.alpha(0.8f), 20.dp, Color.White)
        }
        if (store.currentPage == Page.SETTLEMENT || store.currentPage == Page.DASHBOARD) {
            Text(
                if (store.currentPage == Page.SETTLEMENT) "LIQUIDACIÓN" else "PANEL DEL NEGOCIO",
                style = webText(TwSize.x10, FontWeight.Black, Tw.slate300, Tracking.widest),
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).padding(end = 36.dp),
            )
        } else {
            Row(
                Modifier.weight(1f).padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HeaderMetric("Ventas", sales, Color.White)
                HeaderSeparator()
                HeaderMetric("Comisión", commission, Tw.orange400)
                HeaderSeparator()
                HeaderMetric("Premios", prizes, Tw.red500)
                HeaderSeparator()
                HeaderMetric("Utilidad", utility, if (utility < 0) Tw.red500 else Brand.profit)
            }
        }
    }
    Divider()
}

@Composable
private fun HeaderMetric(label: String, value: Double, color: Color) {
    Column(Modifier.padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label.uppercase(), style = webText(TwSize.xxs, FontWeight.Bold, Color.White, Tracking.widest).copy(lineHeight = 10.sp))
        Spacer(Modifier.height(2.dp))
        Text("$${formatCurrency(value)}", style = webText(14.sp, FontWeight.Black, color, Tracking.tight).copy(lineHeight = 14.sp), maxLines = 1)
    }
}

@Composable
private fun HeaderSeparator() {
    Box(Modifier.width(1.dp).height(24.dp).background(Brand.separator))
}

private data class NavItem(val page: Page, val label: String, val icon: Int)

@Composable
private fun BottomNav(current: Page, onSelect: (Page) -> Unit) {
    val items = listOf(
        NavItem(Page.SALES, "Ventas", LR.drawable.lucide_ic_ticket),
        NavItem(Page.HISTORY, "Historial", LR.drawable.lucide_ic_history),
        NavItem(Page.RESULTS, "Resultados", LR.drawable.lucide_ic_trophy),
        NavItem(Page.STATS, "Reportes", LR.drawable.lucide_ic_chart_column),
    )
    Divider()
    Row(
        Modifier.fillMaxWidth().height(52.dp).background(Brand.darkBg).padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items.forEach { item ->
            val active = current == item.page
            val scale by animateFloatAsState(if (active) 1.05f else 1f, label = "nav")
            Column(
                Modifier
                    .scale(scale)
                    .noRippleClick { onSelect(item.page) }
                    .padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LIcon(item.icon, size = 20.dp, tint = if (active) Brand.primary else Tw.slate500)
                Spacer(Modifier.height(4.dp))
                Text(item.label.uppercase(), style = webText(7.sp, FontWeight.Black, Color.White, Tracking.widest))
            }
        }
    }
}

@Composable
private fun Sidebar(store: AppStore, open: Boolean, onClose: () -> Unit) {
    val progress by animateFloatAsState(if (open) 1f else 0f, spring(dampingRatio = 0.95f, stiffness = 250f), label = "sidebar")
    if (progress <= 0.001f && !open) return
    val items = buildList {
        if (store.currentUser?.role == UserRole.CEO) add(NavItem(Page.DASHBOARD, "Panel del negocio", LR.drawable.lucide_ic_layout_dashboard))
        add(NavItem(Page.WINNERS, "Ganadores", LR.drawable.lucide_ic_trophy))
        add(NavItem(Page.ARCHIVES, "Archivos", LR.drawable.lucide_ic_archive))
        add(NavItem(Page.SETTLEMENT, "Liquidación", LR.drawable.lucide_ic_wallet))
        add(NavItem(Page.SETTINGS, if (store.currentUser?.role == UserRole.CEO) "Configuración" else "Mi cuenta", LR.drawable.lucide_ic_user_cog))
    }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = progress.coerceIn(0f, 1f) }
                .background(Color.Black.copy(alpha = 0.70f))
                .noRippleClick(onClick = onClose),
        )
        Column(
            Modifier
                .fillMaxHeight()
                .width(300.dp)
                .graphicsLayer { translationX = -(1f - progress) * size.width }
                .background(Brand.darkBg)
                .noRippleClick { }
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brand.primary.copy(alpha = 0.20f))
                            .border(1.dp, Brand.primary.copy(alpha = 0.30f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) { LIcon(LR.drawable.lucide_ic_ticket, size = 22.dp, tint = Brand.primary) }
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text("BalotasPa", style = webText(TwSize.xl, FontWeight.Black).copy(lineHeight = 20.sp))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            (store.currentUser?.role?.label ?: "Panel").uppercase(),
                            style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400, Tracking.wider),
                        )
                    }
                }
                CircleIconButton(
                    LR.drawable.lucide_ic_x, onClose, size = 36.dp, iconSize = 20.dp,
                    background = Color.White.copy(alpha = 0.05f), tint = Tw.slate400,
                )
            }
            Divider()
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items.forEach { item ->
                    val active = store.currentPage == item.page
                    val shape = RoundedCornerShape(16.dp)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(if (active) Brand.primary.copy(alpha = 0.10f) else Color.Transparent)
                            .border(1.dp, if (active) Brand.primary.copy(alpha = 0.20f) else Color.Transparent, shape)
                            .clickable {
                                store.currentPage = item.page
                                onClose()
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) Brand.primary.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.05f)),
                            contentAlignment = Alignment.Center,
                        ) { LIcon(item.icon, size = 20.dp, tint = if (active) Brand.primary else Tw.slate400) }
                        Spacer(Modifier.width(16.dp))
                        Text(item.label, style = webText(TwSize.base, FontWeight.Bold, Color.White, Tracking.tight), modifier = Modifier.weight(1f))
                        if (active) LIcon(LR.drawable.lucide_ic_chevron_right, size = 18.dp, tint = Tw.slate600)
                    }
                }
            }
            Divider()
            Column(Modifier.padding(16.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            onClose()
                            store.signOut()
                        }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Tw.red500.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center,
                    ) { LIcon(LR.drawable.lucide_ic_log_out, size = 20.dp, tint = Tw.red400.copy(alpha = 0.8f)) }
                    Spacer(Modifier.width(16.dp))
                    Text("Cerrar Sesión", style = webText(TwSize.base, FontWeight.Bold, Tw.red400.copy(alpha = 0.8f), Tracking.tight))
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    "BALOTASPA V2.5.0",
                    style = webText(TwSize.x9, FontWeight.Bold, Tw.slate700, Tracking.widest),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
