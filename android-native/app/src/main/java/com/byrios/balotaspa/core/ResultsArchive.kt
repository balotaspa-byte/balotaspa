package com.byrios.balotaspa.core

/** Colección (solo Admin) con los resultados de días anteriores; la web los archivaba con una función programada. */
const val RESULTS_ARCHIVE_COLLECTION = "archives"

/** Resultados de un sorteo que quedaron de un día de negocio anterior. */
data class ArchivedResults(
    val businessDate: String,
    val drawId: String,
    val drawName: String,
    val drawTime: String,
    val drawTimeSort: Int?,
    val results: List<String>,
    val enteredAt: Long?,
)

/** Determinista: archivar otra vez el mismo sorteo y día reescribe el mismo documento. */
fun resultsArchiveId(businessDate: String, drawId: String): String = "${businessDate}_$drawId"

/** Día de negocio al que pertenecen los resultados de [draw]; null si no se pueden fechar. */
fun archivedResultsDate(draw: Draw): String? = draw.resultsEnteredAt?.let(::getBusinessDateForTimestamp)

/** Documento de [RESULTS_ARCHIVE_COLLECTION] para [draw] (quien escribe añade `archivedAt`); null si no hay nada que archivar. */
fun archivedResultsData(draw: Draw): Map<String, Any?>? {
    val results = draw.results?.takeIf { it.isNotEmpty() } ?: return null
    val enteredAt = draw.resultsEnteredAt ?: return null
    return buildMap<String, Any?> {
        put("businessDate", getBusinessDateForTimestamp(enteredAt))
        put("drawId", draw.id)
        put("drawName", draw.name)
        put("drawTime", draw.drawTime)
        draw.drawTimeSort?.let { put("drawTimeSort", it.toLong()) }
        put("results", results)
        put("enteredAt", enteredAt)
    }
}

fun archivedResultsFromMap(data: Map<String, Any?>): ArchivedResults? {
    val results = asList(data["results"])?.map { it as? String ?: "" }?.takeIf { it.isNotEmpty() } ?: return null
    return ArchivedResults(
        businessDate = asString(data["businessDate"]) ?: return null,
        drawId = asString(data["drawId"]) ?: return null,
        drawName = asString(data["drawName"]) ?: "",
        drawTime = asString(data["drawTime"]) ?: "",
        drawTimeSort = asInt(data["drawTimeSort"]),
        results = results,
        enteredAt = millisOf(data["enteredAt"]),
    )
}
