package com.byrios.balotaspa.core

enum class TicketEntryMode { COPY, MANUAL }

data class DeleteTicketResult(
    val deleted: Boolean,
    val removedDrawIds: List<String>,
    val preservedDrawIds: List<String>,
)

/** Result of [prepareTicketDrawRemoval]: [ticket] is the updated ticket (ignored when [deleted]). */
data class TicketDrawRemoval(
    val deleted: Boolean,
    val removedDrawIds: List<String>,
    val preservedDrawIds: List<String>,
    val ticket: Ticket,
)

fun computeSubtotal(entries: List<Entry>): Double = toFixed2(entries.sumOf { it.amount })

fun buildDrawEntries(drawIds: List<String>, drawNames: List<String>, entryMap: Map<String, List<Entry>>): List<DrawEntryGroup> =
    drawIds.mapIndexed { index, drawId ->
        val entries = entryMap[drawId] ?: emptyList()
        DrawEntryGroup(
            drawId = drawId,
            drawName = drawNames.getOrNull(index)?.takeIf { it.isNotEmpty() } ?: "Sorteo",
            entries = entries,
            subtotal = computeSubtotal(entries),
        )
    }

/** Per-draw groups of a ticket; legacy tickets (entries + drawIds only) repeat the entries for every draw. */
fun normalizeTicketDrawEntries(ticket: Ticket): List<DrawEntryGroup> {
    val groups = ticket.drawEntries
    if (!groups.isNullOrEmpty()) return groups
    if (ticket.entries.isNotEmpty() && ticket.drawIds.isNotEmpty()) {
        val subtotal = computeSubtotal(ticket.entries)
        return ticket.drawIds.mapIndexed { index, drawId ->
            DrawEntryGroup(drawId, ticket.drawNames.getOrNull(index)?.takeIf { it.isNotEmpty() } ?: "Sorteo", ticket.entries, subtotal)
        }
    }
    return emptyList()
}

fun getEntriesForDraw(ticket: Ticket, drawId: String): List<Entry> =
    normalizeTicketDrawEntries(ticket).firstOrNull { it.drawId == drawId }?.entries ?: emptyList()

fun isChanceSale(entries: List<Entry>): Boolean = entries.isNotEmpty() &&
    entries.all { it.type == GameType.CHANCE && it.number.length == 2 && it.number.all { digit -> digit in '0'..'9' } }

fun validateSaleGroups(drawIds: List<String>, groups: List<DrawEntryGroup>) {
    if (drawIds.size != 1 || groups.size != 1 || groups.single().drawId != drawIds.single()) {
        throw StoreException("Cada venta debe corresponder a un solo sorteo.")
    }
    if (!isChanceSale(groups.single().entries)) throw StoreException("Solo se venden chances de dos cifras.")
}

const val CLOSED_DRAW_SALE_MESSAGE = "El sorteo está cerrado. No se pueden registrar, modificar ni eliminar ventas."

/** Every sale write (create, edit, delete), for any role, needs each of [drawIds] active, regular and open. */
fun requireOpenSaleDraws(drawIds: List<String>, draws: List<Draw>, nowMinutes: Int = getCurrentTimeMinutes()) {
    if (drawIds.isEmpty()) throw StoreException(CLOSED_DRAW_SALE_MESSAGE)
    drawIds.forEach { id ->
        val draw = draws.firstOrNull { it.id == id }
        if (draw == null || !draw.isActive || !isRegularDraw(draw) ||
            draw.saleTransferFromDay != null || draw.saleTransferToDay != null ||
            getDrawStatus(draw, nowMinutes) != DrawStatus.OPEN
        ) {
            if (draw?.saleTransferFromDay != null || draw?.saleTransferToDay != null) {
                throw StoreException("Las ventas están pausadas mientras se trasladan las fechas del sorteo.")
            }
            throw StoreException(CLOSED_DRAW_SALE_MESSAGE)
        }
    }
}

fun getNormalizedDrawGroup(ticket: Ticket, drawId: String): DrawEntryGroup? =
    normalizeTicketDrawEntries(ticket).firstOrNull { it.drawId == drawId }

/** All plays of the ticket merged by type + number (amounts, pieces and prizes summed). */
fun getTicketFlatEntries(ticket: Ticket): List<Entry> {
    val groups = normalizeTicketDrawEntries(ticket)
    if (groups.isEmpty()) return ticket.entries

    val grouped = LinkedHashMap<String, Entry>()
    groups.forEach { group ->
        group.entries.forEach { entry ->
            val key = "${entry.type.wire}:${entry.number}"
            val existing = grouped[key]
            grouped[key] = if (existing == null) {
                entry
            } else {
                existing.copy(
                    amount = toFixed2(existing.amount + entry.amount),
                    pieces = existing.pieces + entry.pieces,
                    prize = (existing.prize ?: 0.0) + (entry.prize ?: 0.0),
                )
            }
        }
    }
    return grouped.values.toList()
}

fun getTicketSubtotalForDraw(ticket: Ticket, drawId: String): Double {
    getNormalizedDrawGroup(ticket, drawId)?.let { return it.subtotal }
    val drawCount = ticket.drawIds.size.takeIf { it > 0 } ?: 1
    return toFixed2(ticket.total / drawCount)
}

fun calculateTicketSalesForDraw(ticket: Ticket, drawId: String): Double = getTicketSubtotalForDraw(ticket, drawId)

fun getWinningEntriesForDraw(ticket: Ticket, draw: Draw, settings: AppSettings): List<Entry> {
    val group = getNormalizedDrawGroup(ticket, draw.id) ?: return emptyList()
    return group.entries.map { entry ->
        val result = calculateEntryPrize(entry, draw, settings)
        entry.copy(
            prize = result.prize,
            winningPosition = result.winningPosition,
            status = if (result.prize > 0) "winner" else "loser",
        )
    }.filter { (it.prize ?: 0.0) > 0 }
}

fun calculateTicketPayoutForDraw(ticket: Ticket, draw: Draw, settings: AppSettings): Double {
    val group = getNormalizedDrawGroup(ticket, draw.id) ?: return 0.0
    return group.entries.sumOf { calculateEntryPrize(it, draw, settings).prize }
}

fun getTicketEntryMode(ticket: Ticket): TicketEntryMode {
    val groups = normalizeTicketDrawEntries(ticket)
    if (groups.size <= 1) return TicketEntryMode.COPY
    val base = groups[0].entries
    return if (groups.all { it.entries == base }) TicketEntryMode.COPY else TicketEntryMode.MANUAL
}

fun cloneDrawEntryMap(drawEntries: List<DrawEntryGroup>): Map<String, List<Entry>> =
    drawEntries.associate { it.drawId to it.entries }

/** Recomputes prizes/status of every entry from the current results (port of useStore `computeTicket`). */
fun recalculateTicketPrizes(ticket: Ticket, drawMap: Map<String, Draw>, settings: AppSettings): Ticket {
    var totalPrize = 0.0
    val updatedGroups = normalizeTicketDrawEntries(ticket).map { group ->
        val draw = drawMap[group.drawId]?.takeIf { ticket.drawDay == null || ticket.drawDay == it.resultDay }
        val updatedEntries = group.entries.map { entry ->
            var entryPrize = 0.0
            var winningPosition: String? = null
            var status = "pending"
            if (draw != null && hasCompleteDrawResults(draw)) {
                val result = calculateEntryPrize(entry, draw, settings)
                if (result.prize > 0) {
                    entryPrize += result.prize
                    status = "winner"
                    winningPosition = result.winningPosition
                } else {
                    status = "loser"
                }
            }
            totalPrize += entryPrize
            entry.copy(prize = entryPrize, status = status, winningPosition = winningPosition)
        }
        group.copy(entries = updatedEntries, subtotal = computeSubtotal(updatedEntries))
    }

    return ticket.copy(
        drawId = ticket.drawIds.firstOrNull(),
        hasResults = updatedGroups.any { group -> drawMap[group.drawId]?.let {
            (ticket.drawDay == null || ticket.drawDay == it.resultDay) && hasCompleteDrawResults(it)
        } == true },
        isWinner = totalPrize > 0,
        drawEntries = updatedGroups,
        entries = getTicketFlatEntries(ticket.copy(drawEntries = updatedGroups)),
        totalPrize = totalPrize,
    )
}

fun recalculateTicketPrizes(tickets: List<Ticket>, draws: List<Draw>, settings: AppSettings): List<Ticket> {
    val drawMap = draws.associateBy { it.id }
    return tickets.map { recalculateTicketPrizes(it, drawMap, settings) }
}

/** Merges plays with the same number and type (amounts and pieces summed without rounding, like the web). */
fun accumulateEntries(entries: List<Entry>): List<Entry> {
    val accumulated = mutableListOf<Entry>()
    entries.forEach { entry ->
        val index = accumulated.indexOfFirst { it.number == entry.number && it.type == entry.type }
        if (index >= 0) {
            val existing = accumulated[index]
            accumulated[index] = existing.copy(amount = existing.amount + entry.amount, pieces = existing.pieces + entry.pieces)
        } else {
            accumulated.add(entry)
        }
    }
    return accumulated
}

/**
 * Port of useStore.addTicket ticket computation: totals, commission, entry types and seller id.
 * [userId] is the Firebase uid, [timestamp] the server-corrected time.
 */
fun prepareNewTicket(ticket: Ticket, user: AppUser, userId: String?, timestamp: Long): Ticket {
    val groups = normalizeTicketDrawEntries(ticket)
    val source = if (groups.isNotEmpty()) groups.flatMap { it.entries } else ticket.entries
    val accumulated = accumulateEntries(source)
    val rate = ticket.commissionRateApplied ?: user.commission
    val total = if (groups.isNotEmpty()) {
        toFixed2(groups.sumOf { it.subtotal })
    } else {
        accumulated.sumOf { it.amount } * (ticket.drawIds.size.takeIf { it > 0 } ?: 1)
    }
    return ticket.copy(
        timestamp = timestamp,
        userId = userId,
        drawId = ticket.drawIds.firstOrNull(),
        entryTypes = accumulated.map { it.type }.distinct(),
        hasResults = false,
        isWinner = false,
        sellerId = user.sellerId?.takeIf { it.isNotEmpty() } ?: ticket.sellerId,
        drawEntries = groups,
        entries = accumulated,
        total = total,
        commission = toFixed2(total * rate),
        commissionRateApplied = rate,
    )
}

private fun totalPrizeFor(groups: List<DrawEntryGroup>, drawMap: Map<String, Draw>, settings: AppSettings): Double =
    groups.sumOf { group ->
        val draw = drawMap[group.drawId]
        if (draw == null || draw.results.isNullOrEmpty()) 0.0
        else group.entries.sumOf { calculateEntryPrize(it, draw, settings).prize }
    }

private fun hasResultsFor(groups: List<DrawEntryGroup>, drawMap: Map<String, Draw>): Boolean =
    groups.any { group -> drawMap[group.drawId]?.let(::hasCompleteDrawResults) == true }

/**
 * Port of useStore.updateTicket computation. [merged] is the existing ticket with the edited fields applied;
 * only the draws in [requestedDrawIds] are replaced/added. Throws [StoreException] with the web messages.
 */
fun prepareUpdatedTicket(
    existing: Ticket,
    merged: Ticket,
    requestedDrawIds: List<String>,
    drawMap: Map<String, Draw>,
    settings: AppSettings,
    fallbackRate: Double,
): Ticket {
    val existingGroups = normalizeTicketDrawEntries(existing)
    val incomingGroups = normalizeTicketDrawEntries(merged)
    val editable = requestedDrawIds.toSet()
    if (editable.isEmpty()) throw StoreException("No hay sorteos para editar.")

    val incomingById = incomingGroups.associateBy { it.drawId }
    val existingIds = existingGroups.map { it.drawId }.toSet()
    val groups = existingGroups
        .filter { it.drawId !in editable || incomingById.containsKey(it.drawId) }
        .map { group -> if (group.drawId in editable) incomingById.getValue(group.drawId) else group }
        .toMutableList()
    incomingGroups.forEach { group ->
        if (group.drawId in editable && group.drawId !in existingIds) groups.add(group)
    }
    if (groups.isEmpty()) throw StoreException("El ticket debe conservar al menos un sorteo.")

    val drawIds = groups.map { it.drawId }
    val flatEntries = getTicketFlatEntries(merged.copy(drawEntries = groups))
    val total = toFixed2(groups.sumOf { it.subtotal })
    val rate = existing.commissionRateApplied ?: fallbackRate
    val totalPrize = totalPrizeFor(groups, drawMap, settings)
    return merged.copy(
        drawId = drawIds.first(),
        drawIds = drawIds,
        drawNames = groups.map { it.drawName },
        entryTypes = flatEntries.map { it.type }.distinct(),
        drawEntries = groups,
        entries = flatEntries,
        total = total,
        totalPrize = totalPrize,
        hasResults = hasResultsFor(groups, drawMap),
        isWinner = totalPrize > 0,
        commissionRateApplied = rate,
        commission = toFixed2(total * rate),
    )
}

/**
 * Port of useStore.deleteTicket computation. [requestedDrawIds] null removes every draw.
 * Throws [StoreException] "No hay jugadas para borrar." when nothing matches.
 * Unlike the web (which would produce NaN), a missing commissionRateApplied falls back to [fallbackRate].
 */
fun prepareTicketDrawRemoval(
    ticket: Ticket,
    requestedDrawIds: List<String>?,
    drawMap: Map<String, Draw>,
    settings: AppSettings,
    fallbackRate: Double,
): TicketDrawRemoval {
    val groups = normalizeTicketDrawEntries(ticket)
    val removedDrawIds = groups.filter { requestedDrawIds == null || it.drawId in requestedDrawIds }.map { it.drawId }
    if (removedDrawIds.isEmpty()) throw StoreException("No hay jugadas para borrar.")

    val removedSet = removedDrawIds.toSet()
    val preserved = groups.filter { it.drawId !in removedSet }
    val remainingTotal = toFixed2(preserved.sumOf { it.subtotal })
    val rate = ticket.commissionRateApplied ?: fallbackRate
    val preservedEntries = getTicketFlatEntries(ticket.copy(drawEntries = preserved))
    val totalPrize = totalPrizeFor(preserved, drawMap, settings)
    val updated = ticket.copy(
        drawId = preserved.firstOrNull()?.drawId,
        drawIds = preserved.map { it.drawId },
        drawNames = preserved.map { it.drawName },
        drawEntries = preserved,
        entries = preservedEntries,
        entryTypes = preservedEntries.map { it.type }.distinct(),
        total = remainingTotal,
        commission = toFixed2(remainingTotal * rate),
        totalPrize = totalPrize,
        isWinner = totalPrize > 0,
        hasResults = hasResultsFor(preserved, drawMap),
    )
    return TicketDrawRemoval(preserved.isEmpty(), removedDrawIds, preserved.map { it.drawId }, updated)
}
