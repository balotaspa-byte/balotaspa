package com.byrios.balotaspa.core

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction
import java.util.Locale

/** A Firestore document as read by the web (`{ id, data }`). */
data class DocumentData(val id: String, val data: Map<String, Any?>)

data class ScannedTicket(
    val ticket: Ticket,
    val drawSnapshots: List<Draw>? = null,
    val useStoredPrizes: Boolean? = null,
)

private val URL_SCHEME = Regex("^[A-Za-z][A-Za-z0-9+.-]*:")
private val TICKET_PATH = Regex("/ticket/([^/]+)/?$", RegexOption.IGNORE_CASE)
private val VALID_TICKET_ID = Regex("^[^/?#\\s]{1,150}$")
private val SPECIAL_SCHEMES = setOf("http", "https", "ws", "wss", "ftp", "file")

/**
 * Ticket id from a QR value: either a bare id or any URL ending in `/ticket/<id>`.
 * Mirrors `new URL(value, origin)` + `decodeURIComponent` of the web; returns null for invalid ids.
 */
fun getTicketIdFromQr(rawValue: String): String? {
    val value = rawValue.trim()
    if (value.isEmpty()) return null

    val path = urlPathOf(value) ?: return null
    var id = value
    val match = TICKET_PATH.find(path)
    if (match != null && match.groupValues[1].isNotEmpty()) {
        id = decodeUriComponent(match.groupValues[1]) ?: return null
    }
    return if (id != "." && id != ".." && VALID_TICKET_ID.matches(id)) id else null
}

private fun urlPathOf(value: String): String? {
    val target = value.substringBefore('#').substringBefore('?')
    val scheme = URL_SCHEME.find(target)
    if (scheme == null) {
        val relative = target.replace('\\', '/')
        return when {
            relative.startsWith("//") -> pathAfterAuthority(relative.substring(2), requireHost = true)
            relative.startsWith("/") -> relative
            else -> "/$relative"
        }
    }
    val schemeName = scheme.value.dropLast(1).lowercase(Locale.ROOT)
    val rest = target.substring(scheme.value.length)
    if (schemeName !in SPECIAL_SCHEMES) {
        return if (rest.startsWith("//")) pathAfterAuthority(rest.substring(2), requireHost = false) else rest
    }
    val normalized = rest.replace('\\', '/').trimStart('/')
    return pathAfterAuthority(normalized, requireHost = schemeName != "file")
}

private fun pathAfterAuthority(value: String, requireHost: Boolean): String? {
    val slash = value.indexOf('/')
    val authority = if (slash >= 0) value.substring(0, slash) else value
    if (requireHost && authority.substringAfterLast('@').substringBefore(':').isEmpty()) return null
    return if (slash >= 0) value.substring(slash) else "/"
}

/** decodeURIComponent: null when a percent sequence is malformed or not valid UTF-8. */
private fun decodeUriComponent(value: String): String? {
    if (!value.contains('%')) return value
    val out = StringBuilder()
    var i = 0
    while (i < value.length) {
        if (value[i] != '%') {
            out.append(value[i])
            i++
            continue
        }
        val bytes = ByteArrayOutputStream()
        while (i < value.length && value[i] == '%') {
            if (i + 2 >= value.length) return null
            val high = Character.digit(value[i + 1], 16)
            val low = Character.digit(value[i + 2], 16)
            if (high < 0 || low < 0) return null
            bytes.write(high * 16 + low)
            i += 3
        }
        try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            out.append(decoder.decode(ByteBuffer.wrap(bytes.toByteArray())))
        } catch (error: CharacterCodingException) {
            return null
        }
    }
    return out.toString()
}

private fun isFiniteNumber(value: Any?): Boolean = value is Number && value.toDouble().isFinite()

private fun isEntryData(value: Any?): Boolean {
    val entry = asMap(value) ?: return false
    return entry["number"] is String && entry["type"] is String &&
        isFiniteNumber(entry["amount"]) && isFiniteNumber(entry["pieces"]) &&
        (!entry.containsKey("prize") || isFiniteNumber(entry["prize"]))
}

private fun isDrawGroupData(value: Any?): Boolean {
    val group = asMap(value) ?: return false
    val drawId = group["drawId"]
    val entries = group["entries"]
    return drawId is String && drawId.isNotEmpty() && group["drawName"] is String &&
        entries is List<*> && entries.all(::isEntryData) && isFiniteNumber(group["subtotal"])
}

private fun isValidDrawSnapshot(value: Any?, drawId: String): Boolean {
    val draw = asMap(value) ?: return false
    if (draw["id"] != drawId || draw["digitsMode"] !is Number) return false
    if (!draw.containsKey("results")) return true
    val results = draw["results"]
    return results is List<*> && results.all { it is String }
}

/**
 * Port of scannedTicket.ts `resolveScannedTicket`. [live] is `tickets/{id}`, [archives] the matching
 * `archiveRecords` documents and [today] the current business date. Throws [StoreException].
 */
fun resolveScannedTicket(ticketId: String, live: DocumentData?, archives: List<DocumentData>, today: String, calendarDay: Long = panamaDay()): ScannedTicket {
    val matches = listOfNotNull(live) + archives
    if (matches.isEmpty()) {
        throw StoreException("No se encontró el ticket. Los tickets se eliminan después de 90 días cuando está activa la función de archivo.")
    }
    if (matches.size > 1) {
        throw StoreException("Hay varios tickets con este identificador. No se puede verificar cuál corresponde al QR.")
    }

    val invalidRecord = "El registro del ticket está incompleto o tiene un formato inválido."
    val record = matches[0].data
    val isArchive = archives.size == 1
    val data = (if (isArchive) asMap(record["ticketSnapshot"]) else record) ?: throw StoreException(invalidRecord)

    val userId = data["userId"]
    val timestampValue = data["timestamp"]
    val validTimestamp = timestampValue is Number && timestampValue.toDouble().isFinite() &&
        kotlin.math.abs(timestampValue.toDouble()) <= 8.64e15
    val drawIds = data["drawIds"]
    val entries = data["entries"]
    val drawEntries = data["drawEntries"]
    val invalid = userId !is String || userId.isEmpty() || !validTimestamp || !isFiniteNumber(data["total"]) ||
        (!isArchive && (
            drawIds !is List<*> || !drawIds.all { it is String } ||
                entries !is List<*> || !entries.all(::isEntryData) ||
                (data.containsKey("drawEntries") && (drawEntries !is List<*> || !drawEntries.all(::isDrawGroupData)))
            ))
    if (invalid) throw StoreException(invalidRecord)

    val timestamp = (timestampValue as Number).toLong()
    val businessDate = getBusinessDateForTimestamp(timestamp)
    if (businessDate > today) throw StoreException("El ticket tiene una fecha futura y no se puede verificar.")

    if (!isArchive) {
        val ticket = ticketFromMap(ticketId, data) ?: throw StoreException(invalidRecord)
        return ScannedTicket(ticket = ticket, useStoredPrizes = ticket.drawDay?.let { it < calendarDay } ?: (businessDate < today))
    }

    val recordGroups = record["drawEntries"]
    val recordSnapshots = record["drawSnapshots"]
    val invalidArchive = record["ticketId"] != ticketId || record["userId"] != userId ||
        record["businessDate"] !is String || record["businessDate"] != businessDate ||
        recordGroups !is List<*> || recordGroups.isEmpty() || !recordGroups.all(::isDrawGroupData) ||
        recordSnapshots !is List<*> ||
        !recordGroups.all { group ->
            val groupDrawId = asMap(group)?.get("drawId") as? String ?: return@all false
            recordSnapshots.any { isValidDrawSnapshot(it, groupDrawId) }
        }
    if (invalidArchive) throw StoreException("El archivo del ticket está incompleto o tiene un formato inválido.")

    val groups = (recordGroups as List<*>).mapNotNull { asMap(it)?.let(::drawEntryGroupFromMap) }
    val snapshots = (recordSnapshots as List<*>).mapNotNull { snapshot ->
        val map = asMap(snapshot) ?: return@mapNotNull null
        drawFromMap(map["id"] as? String ?: return@mapNotNull null, map)
    }
    val baseTicket = ticketFromMap(ticketId, data)
        ?: throw StoreException("El archivo del ticket está incompleto o tiene un formato inválido.")
    val ticket = baseTicket.copy(
        drawIds = groups.map { it.drawId },
        drawNames = groups.map { it.drawName },
        drawId = groups.first().drawId,
        drawEntries = groups,
        entries = groups.flatMap { it.entries },
    )
    return ScannedTicket(ticket = ticket, drawSnapshots = snapshots, useStoredPrizes = true)
}
