package com.byrios.balotaspa.ui.pages

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebPullToRefresh
import com.byrios.balotaspa.ui.pages.settings.SettingsChancePricesSection
import com.byrios.balotaspa.ui.pages.settings.SettingsDrawsSection
import com.byrios.balotaspa.ui.pages.settings.SettingsExcessSection
import com.byrios.balotaspa.ui.pages.settings.SettingsPrinterSection
import com.byrios.balotaspa.ui.pages.settings.SettingsProfileSection
import com.byrios.balotaspa.ui.pages.settings.SettingsSaleLimitsSection
import com.byrios.balotaspa.ui.pages.settings.SettingsUsersSection
import com.byrios.balotaspa.ui.webText
import com.composables.icons.lucide.R as LR

private data class SettingsTabDef(val id: String, val label: String, val icon: Int, val ceoOnly: Boolean)

private val SETTINGS_TABS = listOf(
    SettingsTabDef("draws", "Sorteos", LR.drawable.lucide_ic_clock, true),
    SettingsTabDef("users", "Usuarios", LR.drawable.lucide_ic_users, true),
    SettingsTabDef("chances", "Chances", LR.drawable.lucide_ic_tag, true),
    SettingsTabDef("excess", "Excedentes", LR.drawable.lucide_ic_chart_column, true),
    SettingsTabDef("limits", "Límites", LR.drawable.lucide_ic_ban, true),
    SettingsTabDef("devices", "Dispositivos", LR.drawable.lucide_ic_bluetooth, false),
    SettingsTabDef("profile", "Mi Perfil", LR.drawable.lucide_ic_shield_check, false),
)

/** Port of SettingsPage.tsx. */
@Composable
fun SettingsPage() {
    val store = LocalStore.current
    val currentUser = store.currentUser
    val isCEO = currentUser?.role == UserRole.CEO
    var selectedTab by rememberSaveable { mutableStateOf("draws") }
    val tabs = SETTINGS_TABS.filter { isCEO || !it.ceoOnly }
    val activeTab = if (tabs.any { it.id == selectedTab }) selectedTab else tabs.first().id

    Column(Modifier.fillMaxSize().background(Brand.darkBg)) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Brand.darkBg)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            SettingsTabBar(tabs, activeTab) { selectedTab = it }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))

        WebPullToRefresh(onRefresh = { store.refresh() }, modifier = Modifier.weight(1f).fillMaxWidth()) {
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
            ) {
                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = {
                        (fadeIn(tween(200)) + slideInHorizontally(tween(200)) { it / 40 })
                            .togetherWith(fadeOut(tween(200)) + slideOutHorizontally(tween(200)) { -it / 40 })
                    },
                    label = "settings-tab",
                ) { tab ->
                    Box(Modifier.fillMaxWidth()) {
                        when (tab) {
                            "draws" -> SettingsDrawsSection()
                            "users" -> SettingsUsersSection()
                            "chances" -> SettingsChancePricesSection()
                            "excess" -> SettingsExcessSection()
                            "limits" -> SettingsSaleLimitsSection()
                            "devices" -> SettingsPrinterSection()
                            "profile" -> SettingsProfileSection()
                        }
                    }
                }

                SettingsFooter(
                    name = currentUser?.name.orEmpty(),
                    roleLabel = currentUser?.role?.label.orEmpty(),
                )
            }
        }
    }
}

@Composable
private fun SettingsTabBar(tabs: List<SettingsTabDef>, activeTab: String, onSelect: (String) -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.05f), shape),
    ) {
        val available = maxWidth
        Box(Modifier.horizontalScroll(rememberScrollState()).padding(4.dp)) {
            // flex-1 shrink-0: every tab keeps its natural width and the free space is shared equally.
            Layout(
                content = {
                    tabs.forEach { tab ->
                        SettingsTabButton(tab, tab.id == activeTab) { onSelect(tab.id) }
                    }
                },
            ) { measurables, _ ->
                val gap = 4.dp.roundToPx()
                val inner = (available - 8.dp).roundToPx().coerceAtLeast(0)
                val natural = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
                val totalNatural = natural.sum() + gap * (measurables.size - 1).coerceAtLeast(0)
                val extra = if (measurables.isEmpty()) 0 else ((inner - totalNatural).coerceAtLeast(0) / measurables.size)
                val placeables = measurables.mapIndexed { index, measurable ->
                    val w = natural[index] + extra
                    measurable.measure(Constraints.fixedWidth(w))
                }
                val height = placeables.maxOfOrNull { it.height } ?: 0
                val width = placeables.sumOf { it.width } + gap * (placeables.size - 1).coerceAtLeast(0)
                layout(width, height) {
                    var x = 0
                    placeables.forEach {
                        it.placeRelative(x, (height - it.height) / 2)
                        x += it.width + gap
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsTabButton(tab: SettingsTabDef, active: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    val color = if (active) Tw.violet950 else Tw.slate400
    WebClickable(
        modifier = Modifier
            .clip(shape)
            .background(if (active) Color.White else Color.Transparent),
        onClick = onClick,
    ) {
        Row(
            Modifier.align(Alignment.Center).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            LIcon(tab.icon, size = 14.dp, tint = color)
            Spacer(Modifier.width(6.dp))
            Text(
                tab.label.uppercase(),
                style = webText(TwSize.xs, FontWeight.Black, color, Tracking.wider),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}

@Composable
private fun SettingsFooter(name: String, roleLabel: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 48.dp)
            .alpha(0.6f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LIcon(LR.drawable.lucide_ic_shield_check, size = 12.dp, tint = Brand.primary)
            Spacer(Modifier.width(8.dp))
            Text(
                "BalotasPa Cloud v2.5.1".uppercase(),
                style = webText(TwSize.x9, FontWeight.Black, Color.White, Tracking.wider),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "Sesión: $name ($roleLabel)".uppercase(),
            style = webText(TwSize.x9, FontWeight.Bold, Color.White, Tracking.widest),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            "La actividad en esta sección es monitoreada.".uppercase(),
            style = webText(TwSize.xxs, FontWeight.Bold, Tw.slate500, Tracking.widest),
            textAlign = TextAlign.Center,
        )
    }
}
