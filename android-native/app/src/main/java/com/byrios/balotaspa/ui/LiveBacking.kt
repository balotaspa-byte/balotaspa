package com.byrios.balotaspa.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.AppStore
import com.byrios.balotaspa.core.BackedTicket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.allocateBacking

internal val LocalBacking = compositionLocalOf<List<BackedTicket>?> { null }

@Composable
internal fun rememberLiveBacking(store: AppStore): List<BackedTicket>? {
    val user = store.currentUser ?: return null
    if (!store.ticketsLoaded || (user.role == UserRole.CEO && store.users.isEmpty())) return null
    val tickets = store.tickets
    val draws = store.draws
    val users = store.users
    val settings = store.settings
    val day = store.activeDrawDay
    return remember(tickets, draws, users, settings, day, user) {
        val visible = if (user.role == UserRole.CEO) tickets else tickets.filter { it.userId == user.id }
        allocateBacking(visible, draws, users + user, settings, day)
    }
}

@Composable
internal fun BackingPending() {
    Text("Esperando las ventas y los respaldos. Verifica la conexión.",
        modifier = Modifier.padding(16.dp), style = webText(TwSize.sm, FontWeight.Bold, Tw.slate300))
}
