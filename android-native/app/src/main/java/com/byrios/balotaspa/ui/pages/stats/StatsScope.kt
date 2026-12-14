package com.byrios.balotaspa.ui.pages.stats

import com.byrios.balotaspa.core.AppUser
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.calculateExcess
import com.byrios.balotaspa.core.effectiveExcessThreshold
import com.byrios.balotaspa.ui.SelectOption

internal const val STATS_SCOPE_GLOBAL = "global"
internal const val STATS_SCOPE_MINE = "local"
private const val STATS_SCOPE_USER_PREFIX = "user:"

/**
 * Clave del corte del reporte global en `Draw.excessBaseline`. Guarda el excedente de cada número al momento del
 * corte, no las ventas: la antigua clave «global» guardaba ventas de todos y ya no se usa.
 */
internal const val STATS_GLOBAL_BASELINE_KEY = "globalExcess"

/** Qué ventas muestra un reporte y con qué umbral de excedente se mide a cada vendedor. */
internal data class StatsScope(
    val id: String,
    /** Dueño de las ventas; null cuando el reporte es global. */
    val userId: String?,
    /** Final de la frase «más vendidos …» del texto compartido. */
    val headingLabel: String,
    /** Vendedor que aparece en la nota de los reportes compartidos. */
    val sellerName: String? = null,
    /** Clave en `Draw.excessBaseline`; null si el reporte no tiene corte (los cortes solo los registra el Admin). */
    val baselineKey: String? = null,
    /** Umbral propio del dueño de las ventas; null = se usa el del sorteo. */
    val ownerThreshold: Double? = null,
    /** Umbral propio de cada usuario; el reporte global mide a cada vendedor con el suyo. */
    val userThresholds: Map<String, Double?> = emptyMap(),
) {
    val isGlobal: Boolean get() = id == STATS_SCOPE_GLOBAL

    fun includes(ticket: Ticket): Boolean = isGlobal || ticket.userId == userId

    /**
     * Umbral con el que se miden las ventas de [ticketUserId]: el propio del vendedor y, si no tiene, el del sorteo.
     * Solo el reporte global distingue vendedores; los demás reportes son de un único dueño.
     */
    fun thresholdFor(draw: Draw, ticketUserId: String? = userId): Double? {
        val own = if (isGlobal) ticketUserId?.let { userThresholds[it] } else ownerThreshold
        return effectiveExcessThreshold(own, draw.excessThreshold)
    }

    /** True si algún vendedor del reporte tiene umbral, propio o del sorteo. */
    fun hasThreshold(draw: Draw): Boolean =
        thresholdFor(draw, null) != null ||
            (isGlobal && userThresholds.values.any { effectiveExcessThreshold(it, null) != null })

    /** Excedente que falta por reportar: el calculado menos lo que ya cubre el último corte del Admin. */
    fun reportedExcess(draw: Draw, report: StatsReport): Map<String, Double> {
        val cut = baselineKey?.let { draw.excessBaseline?.get(it) } ?: return report.excess
        return if (isGlobal) {
            calculateExcess(report.excess, 0.0, cut)
        } else {
            calculateExcess(report.total.salesByNumber, thresholdFor(draw), cut)
        }
    }

    /** Lo que guarda «Registrar corte»: en el reporte global el excedente de cada número; en los demás, las ventas. */
    fun baselineCounts(report: StatsReport): Map<String, Double> =
        if (isGlobal) report.excess else report.total.salesByNumber
}

/**
 * Alcance que corresponde a la elección guardada [scopeId]. El vendedor solo ve lo suyo; el Admin puede ver todo,
 * lo suyo o las ventas de otro usuario. Una elección que ya no existe vuelve a global.
 */
internal fun resolveStatsScope(scopeId: String, currentUser: AppUser?, users: List<AppUser>): StatsScope {
    val isAdmin = currentUser?.role == UserRole.CEO
    val mine = StatsScope(
        id = STATS_SCOPE_MINE,
        userId = currentUser?.id,
        headingLabel = "locales",
        sellerName = currentUser?.name?.takeIf { !isAdmin && it.isNotBlank() },
        baselineKey = if (isAdmin) "local" else null,
        ownerThreshold = currentUser?.excessThreshold,
    )
    if (!isAdmin || scopeId == STATS_SCOPE_MINE) return mine

    val seller = if (scopeId.startsWith(STATS_SCOPE_USER_PREFIX)) {
        users.firstOrNull { it.id == scopeId.removePrefix(STATS_SCOPE_USER_PREFIX) && it.id != currentUser?.id }
    } else {
        null
    }
    if (seller == null) {
        // El propio Admin también vende: se incluye aunque no aparezca en la lista de usuarios.
        val thresholds = (listOfNotNull(currentUser) + users).distinctBy { it.id }.associate { it.id to it.excessThreshold }
        return StatsScope(
            STATS_SCOPE_GLOBAL,
            userId = null,
            headingLabel = "globales",
            baselineKey = STATS_GLOBAL_BASELINE_KEY,
            userThresholds = thresholds,
        )
    }
    val name = seller.name.ifBlank { seller.username }
    return StatsScope(
        id = STATS_SCOPE_USER_PREFIX + seller.id,
        userId = seller.id,
        headingLabel = "de $name",
        sellerName = name,
        ownerThreshold = seller.excessThreshold,
    )
}

/** Opciones del selector del Admin: global, lo suyo y cada usuario (activos primero; el usuario distingue nombres repetidos). */
internal fun statsScopeOptions(currentUserId: String?, users: List<AppUser>): List<SelectOption> {
    val sellers = users
        .filter { it.id != currentUserId }
        .sortedWith(compareBy<AppUser>({ it.status != "active" }, { it.name.lowercase() }, { it.username.lowercase() }))
    val repeated = sellers.groupingBy { it.name.trim().lowercase() }.eachCount()
    return buildList {
        add(SelectOption(STATS_SCOPE_GLOBAL, "Global (todos)"))
        add(SelectOption(STATS_SCOPE_MINE, "Mis ventas"))
        sellers.forEach { user ->
            val name = user.name.ifBlank { user.username }
            val label = buildString {
                append(name)
                if ((repeated[user.name.trim().lowercase()] ?: 0) > 1) append(" (${user.username})")
                if (user.status != "active") append(" - inactivo")
            }
            add(SelectOption(STATS_SCOPE_USER_PREFIX + user.id, label))
        }
    }
}
