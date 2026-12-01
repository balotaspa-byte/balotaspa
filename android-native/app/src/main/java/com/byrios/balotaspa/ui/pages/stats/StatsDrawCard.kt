package com.byrios.balotaspa.ui.pages.stats

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.DrawStatus
import com.byrios.balotaspa.core.ExcessRow
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.PlayKind
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.core.calculateExcess
import com.byrios.balotaspa.core.effectiveExcessThreshold
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.formatExcessText
import com.byrios.balotaspa.core.formatPlayNumberForDisplay
import com.byrios.balotaspa.core.getBusinessDate
import com.byrios.balotaspa.core.getDrawStatus
import com.byrios.balotaspa.core.getPlayTypeAbbreviation
import com.byrios.balotaspa.core.getResultDigitsForPlay
import com.byrios.balotaspa.core.hasCompleteDrawResults
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.Dialogs
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Share
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.pages.reports.BestSellingReportData
import com.byrios.balotaspa.ui.pages.reports.ReportRow
import com.byrios.balotaspa.ui.pages.reports.RptColor
import com.byrios.balotaspa.ui.pages.reports.createBestSellingImage
import com.byrios.balotaspa.ui.pages.reports.createBestSellingPdf
import com.byrios.balotaspa.ui.pages.reports.reportPieces
import com.byrios.balotaspa.ui.pages.reports.reportShareBitmap
import com.byrios.balotaspa.ui.pages.reports.reportShareFile
import com.byrios.balotaspa.ui.pages.sales.TicketsForNumberModal
import com.byrios.balotaspa.ui.webText
import java.text.Normalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

private data class StatsFilterOption(val id: String, val label: String)

private val statsReportFilterOptions = listOf(
    StatsFilterOption("global", "Global"),
    StatsFilterOption("chance", "Chances"),
    StatsFilterOption("excess", "Excedentes"),
    StatsFilterOption("billete", "Billetes"),
    StatsFilterOption("pale", "Palés"),
)

private val StatsGreen100 = Color(0xFFDCFCE7)

/**
 * Port of StatsDrawCard.tsx. [reportScope] decides whose sales are listed and which excess threshold applies;
 * [withoutExcess] drops, per number, the pieces above that threshold from every figure except the Excedentes tab.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StatsDrawCard(
    draw: Draw,
    tickets: List<Ticket>,
    reportScope: StatsScope,
    withoutExcess: Boolean,
    nowMinutes: Int,
) {
    val store = LocalStore.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isExpanded by rememberSaveable(draw.id) { mutableStateOf(false) }
    var selectedCombination by remember { mutableStateOf<StatsCombination?>(null) }
    var viewMode by rememberSaveable(draw.id) { mutableStateOf("grid") }
    var selectedReportFilter by rememberSaveable(draw.id) { mutableStateOf("global") }
    var selectedNumber by remember { mutableStateOf<String?>(null) }
    var isSharing by remember { mutableStateOf(false) }
    var isRegisteringExcess by remember { mutableStateOf(false) }
    var excessNotice by remember { mutableStateOf("") }

    val settings = store.settings
    val role = store.currentUser?.role
    val excessThreshold = effectiveExcessThreshold(reportScope.ownerThreshold, draw.excessThreshold)
    val canViewExcess = role == UserRole.CEO || reportScope.ownerThreshold != null
    val canRegisterBaseline = role == UserRole.CEO && reportScope.baselineKey != null
    val reportFilter = if (selectedReportFilter == "excess" && !canViewExcess) "global" else selectedReportFilter
    val canShareReport = role == UserRole.CEO || role == UserRole.VENDEDOR

    // La pestaña Excedentes y los cortes parten siempre de las ventas completas.
    val grossStats = remember(draw, tickets, settings) { statsComputeDrawData(draw, tickets, settings) }
    val hidesExcess = withoutExcess && excessThreshold != null
    val stats = remember(grossStats, draw, excessThreshold, hidesExcess) {
        if (hidesExcess) statsWithoutExcess(grossStats, excessThreshold, hasCompleteDrawResults(draw)) else grossStats
    }

    val isExcess = reportFilter == "excess"
    val showsChances = reportFilter == "global" || reportFilter == "chance" || isExcess
    val visibleChanceGrid: Map<String, Double> = if (isExcess) {
        calculateExcess(
            grossStats.salesByNumber,
            excessThreshold,
            reportScope.baselineKey?.let { draw.excessBaseline?.get(it) },
        )
    } else stats.salesByNumber
    val visibleChanceRows: List<ExcessRow> = when {
        isExcess -> statsSortRows(visibleChanceGrid.map { (number, pieces) -> ExcessRow(number, pieces) })
        showsChances -> stats.chanceRows
        else -> emptyList()
    }
    val visibleCombinations = when (reportFilter) {
        "global" -> stats.combinations
        "pale" -> stats.combinations.filter { it.type == GameType.PALE }
        "billete" -> stats.combinations.filter { it.type == GameType.BILLETE || it.type == GameType.BILLETE_ESPECIAL }
        else -> emptyList()
    }
    val filteredTotalSold = when {
        reportFilter == "global" -> stats.totalSoldMoney
        reportFilter == "chance" -> stats.salesChance
        isExcess -> grossStats.salesChance
        reportFilter == "billete" -> stats.salesBillete
        else -> stats.salesPale
    }
    val nothingToShare = visibleChanceRows.isEmpty() && visibleCombinations.isEmpty()

    fun excessShareText(timeLabel: String): String =
        formatExcessText(draw.name, timeLabel + (reportScope.sellerName?.let { " - $it" } ?: ""), visibleChanceRows)

    fun handleShareReport(format: String) {
        if (!canShareReport) return
        isSharing = true
        scope.launch {
            try {
                val date = getBusinessDate()
                val selectedFilterLabel = statsReportFilterOptions.firstOrNull { it.id == reportFilter }?.label ?: "Global"
                val drawTimeLabel = formatAMPM(draw.drawTime)
                val noExcessLabel = excessThreshold
                    ?.takeIf { hidesExcess && !isExcess }
                    ?.let { "Sin excedentes (umbral ${reportPieces(it)} pz)" }
                val reportData = BestSellingReportData(
                    drawName = draw.name,
                    drawTime = drawTimeLabel,
                    date = date,
                    totalSold = "$${formatCurrency(filteredTotalSold)}",
                    category = selectedFilterLabel,
                    isExcess = isExcess,
                    chances = visibleChanceRows
                        .filter { isExcess || it.pieces >= 8 }
                        .map { ReportRow(it.number, "${reportPieces(it.pieces)} pz") },
                    chancesGrid = if (showsChances) visibleChanceGrid else null,
                    combinations = visibleCombinations.map { combo ->
                        ReportRow(
                            "${formatPlayNumberForDisplay(combo.number, combo.type)} ${getPlayTypeAbbreviation(combo.type)}",
                            "$${formatCurrency(combo.amount)}",
                        )
                    },
                    scopeNote = listOfNotNull(reportScope.sellerName?.let { "Vendedor: $it" }, noExcessLabel)
                        .joinToString(" - ")
                        .ifEmpty { null },
                )
                val title = "Reporte de Ventas $selectedFilterLabel - $drawTimeLabel ${draw.name}" +
                    (reportScope.sellerName?.let { " - $it" } ?: "")
                val reportHeading = "Reporte de $drawTimeLabel ${draw.name} más vendidos ${reportScope.headingLabel}"
                val text = if (isExcess) {
                    excessShareText(drawTimeLabel)
                } else {
                    listOfNotNull(
                        reportHeading,
                        "Filtro: $selectedFilterLabel",
                        noExcessLabel,
                        "Fecha: $date",
                        "Total vendido: $${formatCurrency(filteredTotalSold)}",
                    ).joinToString("\n")
                }
                val safeName = Normalizer.normalize("$drawTimeLabel ${draw.name} ${reportScope.sellerName.orEmpty()}", Normalizer.Form.NFD)
                    .replace(Regex("[\\u0300-\\u036f]"), "")
                    .replace(Regex("[^a-zA-Z0-9]+"), "-")
                    .replace(Regex("^-+|-+$"), "")
                if (format == "image") {
                    val bitmap = createBestSellingImage(reportData)
                    reportShareBitmap(
                        context, bitmap, "Reporte-de-Ventas-$safeName-$date.png", title, text,
                        "Compartir reporte como imagen",
                    )
                } else {
                    val file = createBestSellingPdf(context, reportData, "Reporte-de-Ventas-$safeName-$date.pdf")
                    reportShareFile(context, file, "application/pdf", title, text, "Compartir reporte como PDF")
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                android.util.Log.e("StatsDrawCard", "Error al compartir el reporte de ventas", error)
                Dialogs.alert("No se pudo generar o compartir el reporte.")
            } finally {
                isSharing = false
            }
        }
    }

    fun handleShareExcessText() {
        val text = excessShareText(formatAMPM(draw.drawTime))
        try {
            Share.shareText(context, text, "Compartir excedentes")
        } catch (error: Throwable) {
            android.util.Log.e("StatsDrawCard", "Error al compartir los excedentes", error)
            Dialogs.alert("No se pudo compartir el texto de excedentes.")
        }
    }

    fun handleRegisterExcessBaseline() {
        val baselineKey = reportScope.baselineKey
        if (!canRegisterBaseline || isRegisteringExcess) return
        isRegisteringExcess = true
        excessNotice = ""
        scope.launch {
            try {
                store.registerExcessBaseline(draw.id, baselineKey, grossStats.salesByNumber)
                excessNotice = "Conteo reiniciado desde el valor actual."
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                android.util.Log.e("StatsDrawCard", "Error al registrar el corte de excedentes", error)
                excessNotice = "No se pudo registrar el corte."
            } finally {
                isRegisteringExcess = false
            }
        }
    }

    val isLoss = stats.isLoss
    val isWinner = stats.isWinnerDraw
    val cardBg = when {
        isLoss -> RptColor.red700
        isWinner -> RptColor.winnerCard
        else -> Brand.cardBg
    }
    val cardBorder = when {
        isLoss -> if (isExpanded) Tw.red300 else Tw.red400
        isWinner -> Tw.green500.copy(alpha = if (isExpanded) 0.5f else 0.3f)
        else -> if (isExpanded) Brand.primary.copy(alpha = 0.3f) else Brand.separator
    }
    val cardShape = RoundedCornerShape(19.2.dp)
    val mainText = when {
        isLoss -> RptColor.red100
        isWinner -> StatsGreen100
        else -> Color.White
    }

    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 12.dp)
            .clip(cardShape)
            .background(cardBg)
            .border(1.dp, cardBorder, cardShape),
    ) {
        val headerInteraction = remember { MutableInteractionSource() }
        val headerPressed by headerInteraction.collectIsPressedAsState()
        val rotation by animateFloatAsState(if (isExpanded) 180f else 0f, label = "statsChevron")
        Row(
            Modifier
                .fillMaxWidth()
                .background(
                    if (headerPressed) {
                        when {
                            isLoss -> RptColor.red800
                            isWinner -> Tw.green500.copy(alpha = 0.10f)
                            else -> Color.White.copy(alpha = 0.05f)
                        }
                    } else Color.Transparent,
                )
                .clickable(interactionSource = headerInteraction, indication = null) { isExpanded = !isExpanded }
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                LIcon(
                    LR.drawable.lucide_ic_chevron_down,
                    Modifier.rotate(rotation),
                    18.dp,
                    when {
                        isLoss -> Color.White
                        isWinner -> Tw.green400
                        else -> Tw.slate500
                    },
                )
                Spacer(Modifier.width(4.dp))
                Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        draw.name,
                        style = webText(TwSize.sm, FontWeight.Black, mainText, Tracking.tight).copy(lineHeight = TwSize.sm),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (getDrawStatus(draw, nowMinutes) == DrawStatus.CLOSED) {
                        Spacer(Modifier.width(8.dp))
                        LIcon(
                            LR.drawable.lucide_ic_lock,
                            size = 10.dp,
                            tint = when {
                                isLoss -> Color.White
                                isWinner -> Tw.green500.copy(alpha = 0.6f)
                                else -> Tw.slate600
                            },
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        formatAMPM(draw.drawTime).uppercase(),
                        style = webText(
                            TwSize.x10, FontWeight.Bold,
                            when {
                                isLoss -> Color.White
                                isWinner -> Tw.green400.copy(alpha = 0.7f)
                                else -> Tw.slate500
                            },
                            Tracking.widest,
                        ).copy(lineHeight = TwSize.x10),
                        maxLines = 1,
                    )
                }
            }
            val boxShape = RoundedCornerShape(12.dp)
            Column(
                Modifier
                    .widthIn(min = 80.dp)
                    .clip(boxShape)
                    .background(
                        when {
                            isLoss -> RptColor.red900
                            isWinner -> Tw.green500.copy(alpha = 0.10f)
                            else -> Brand.darkBg
                        },
                    )
                    .border(
                        1.dp,
                        when {
                            isLoss -> Tw.red300
                            isWinner -> Tw.green500.copy(alpha = 0.20f)
                            else -> Color.White.copy(alpha = 0.05f)
                        },
                        boxShape,
                    )
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "FRACCIONES",
                    style = webText(
                        TwSize.xxs, FontWeight.Black,
                        when {
                            isLoss -> Color.White
                            isWinner -> Tw.green400
                            else -> Tw.slate500
                        },
                        Tracking.widest,
                    ),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    reportPieces(stats.totalFractions),
                    style = webText(TwSize.sm, FontWeight.Black, mainText, Tracking.tight).copy(lineHeight = TwSize.sm),
                )
            }
        }

        AnimatedVisibility(
            visible = isExpanded,
            enter = expandVertically(tween(300, easing = FastOutSlowInEasing)) + fadeIn(tween(300)),
            exit = shrinkVertically(tween(300, easing = FastOutSlowInEasing)) + fadeOut(tween(300)),
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(
                        when {
                            isLoss -> RptColor.red800
                            isWinner -> RptColor.green950.copy(alpha = 0.20f)
                            else -> Color.Black.copy(alpha = 0.20f)
                        },
                    )
                    .padding(start = 12.dp, end = 12.dp, bottom = 24.dp),
            ) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
                Spacer(Modifier.height(16.dp))

                StatsResultsHeader(draw.results)

                // View mode + share buttons
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val toggleShape = RoundedCornerShape(8.dp)
                    Row(
                        Modifier
                            .clip(toggleShape)
                            .background(Color.Black.copy(alpha = 0.20f))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), toggleShape)
                            .padding(2.dp),
                    ) {
                        listOf(
                            Triple("grid", "Cuadrícula", LR.drawable.lucide_ic_layout_grid),
                            Triple("list", "Lista", LR.drawable.lucide_ic_list),
                        ).forEach { (mode, label, icon) ->
                            val active = viewMode == mode
                            val color = if (active) Tw.violet950 else Tw.slate300
                            Row(
                                Modifier
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (active) Color.White else Color.Transparent)
                                    .clickable(interactionSource = null, indication = null) { viewMode = mode }
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                LIcon(icon, size = 12.dp, tint = color)
                                Spacer(Modifier.width(4.dp))
                                Text(label.uppercase(), style = webText(TwSize.x10, FontWeight.Black, color, Tracking.wide))
                            }
                        }
                    }
                    if (canShareReport) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (isExcess) {
                                StatsSmallButton(
                                    "Texto", visibleChanceRows.isNotEmpty(),
                                    Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.10f),
                                ) { handleShareExcessText() }
                            }
                            StatsSmallButton(
                                "Imagen", !isSharing && !nothingToShare,
                                Brand.primary.copy(alpha = 0.15f), Brand.primary.copy(alpha = 0.30f),
                            ) { handleShareReport("image") }
                            StatsSmallButton(
                                "PDF", !isSharing && !nothingToShare,
                                Color.White.copy(alpha = 0.05f), Color.White.copy(alpha = 0.10f),
                            ) { handleShareReport("pdf") }
                        }
                    }
                }

                // Report filters
                val filters = statsReportFilterOptions.filter { it.id != "excess" || canViewExcess }
                val filterShape = RoundedCornerShape(8.dp)
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .clip(filterShape)
                        .background(Color.Black.copy(alpha = 0.20f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), filterShape)
                        .padding(2.dp),
                ) {
                    val minButton = (maxWidth - 4.dp * (filters.size - 1)) / filters.size
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        filters.forEach { option ->
                            val active = reportFilter == option.id
                            Box(
                                Modifier
                                    .widthIn(min = minButton)
                                    .height(28.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(if (active) Color.White else Color.Transparent)
                                    .clickable(interactionSource = null, indication = null) { selectedReportFilter = option.id }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    option.label.uppercase(),
                                    style = webText(TwSize.x9, FontWeight.Black, if (active) Tw.violet950 else Tw.slate300, Tracking.wide),
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                val scopeNotice = when {
                    excessThreshold == null && isExcess -> "No hay umbral de excedente para este reporte."
                    excessThreshold == null && withoutExcess -> "No hay umbral de excedente: se muestran todas las ventas."
                    excessThreshold != null && withoutExcess && !isExcess ->
                        "Sin excedentes: cada número cuenta hasta ${reportPieces(excessThreshold)} pz."
                    else -> null
                }
                if (scopeNotice != null) {
                    Text(
                        scopeNotice,
                        style = webText(TwSize.x10, FontWeight.Bold, if (excessThreshold != null) Tw.emerald300 else Tw.slate400),
                        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    )
                }

                if (isExcess && canRegisterBaseline) {
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (excessNotice.isNotEmpty()) {
                            Text(
                                excessNotice,
                                style = webText(TwSize.x10, FontWeight.Bold, Tw.slate400),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(12.dp))
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        val btnShape = RoundedCornerShape(6.dp)
                        Row(
                            Modifier
                                .height(32.dp)
                                .alpha(if (isRegisteringExcess) 0.5f else 1f)
                                .clip(btnShape)
                                .background(Tw.emerald500.copy(alpha = 0.10f))
                                .border(1.dp, Tw.emerald400.copy(alpha = 0.30f), btnShape)
                                .clickable(enabled = !isRegisteringExcess) { handleRegisterExcessBaseline() }
                                .padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LIcon(LR.drawable.lucide_ic_check, size = 13.dp, tint = Tw.emerald300)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                (if (isRegisteringExcess) "Registrando…" else "Registrar corte").uppercase(),
                                style = webText(TwSize.x9, FontWeight.Black, Tw.emerald300, Tracking.wide),
                            )
                        }
                    }
                }

                if (viewMode == "list") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (nothingToShare) {
                            StatsEmptyText(if (isExcess) "Sin excedentes" else "Sin ventas")
                        }
                        visibleChanceRows.forEachIndexed { index, row ->
                            val rowShape = RoundedCornerShape(8.dp)
                            val interaction = remember { MutableInteractionSource() }
                            val pressed by interaction.collectIsPressedAsState()
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(rowShape)
                                    .background(Color.White.copy(alpha = if (pressed) 0.10f else 0.05f))
                                    .border(1.dp, Color.White.copy(alpha = 0.05f), rowShape)
                                    .clickable(interactionSource = interaction, indication = null) { selectedNumber = row.number }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("${index + 1}", style = webText(TwSize.x10, FontWeight.Bold, Tw.slate500))
                                Text(
                                    row.number,
                                    style = webText(TwSize.sm, FontWeight.Black, Color.White),
                                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                                )
                                Text("${reportPieces(row.pieces)} pz", style = webText(TwSize.xs, FontWeight.Black, Color.White))
                            }
                        }
                        StatsCombinationsSection(visibleCombinations) { selectedCombination = it }
                    }
                } else {
                    if (showsChances) {
                        StatsNumberGrid(
                            drawId = draw.id,
                            salesByNumber = visibleChanceGrid,
                            results = if (isExcess) null else draw.results?.mapIndexed { index, result ->
                                getResultDigitsForPlay(draw, result, 2, PlayKind.CHANCE, index)
                            },
                            userId = reportScope.userId,
                        )
                        FlowRow(
                            Modifier.fillMaxWidth().padding(top = 16.dp).padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatsLegendItem(
                                if (isExcess) "Sin excedente" else "Sin ventas",
                                Color.White.copy(alpha = 0.10f), Color.White.copy(alpha = 0.15f),
                            )
                            StatsLegendItem(
                                if (isExcess) "Excedente bajo" else "Venta baja",
                                Color(22, 163, 74).copy(alpha = 0.35f), Tw.emerald300.copy(alpha = 0.30f),
                            )
                            StatsLegendItem(
                                if (isExcess) "Excedente alto" else "Venta alta",
                                Color(22, 163, 74).copy(alpha = 0.90f), Color(0xFFA7F3D0).copy(alpha = 0.50f),
                            )
                        }
                    }
                    if (nothingToShare) StatsEmptyText("Sin ventas")
                    StatsCombinationsSection(visibleCombinations) { selectedCombination = it }
                }
            }
        }
    }

    selectedNumber?.let { number ->
        TicketsForNumberModal(
            drawId = draw.id,
            number = number,
            userId = reportScope.userId,
            onClose = { selectedNumber = null },
        )
    }
    selectedCombination?.let { combo ->
        TicketsForNumberModal(
            drawId = draw.id,
            number = combo.number,
            entryType = combo.type,
            userId = reportScope.userId,
            onClose = { selectedCombination = null },
        )
    }
}

@Composable
private fun StatsSmallButton(
    label: String,
    enabled: Boolean,
    background: Color,
    border: Color,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(6.dp)
    WebClickable(
        modifier = Modifier
            .height(28.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .clip(shape)
            .background(background)
            .border(1.dp, border, shape),
        enabled = enabled,
        onClick = onClick,
    ) {
        Row(
            Modifier.align(Alignment.Center).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LIcon(LR.drawable.lucide_ic_share_2, size = 12.dp, tint = Color.White)
            Spacer(Modifier.width(4.dp))
            Text(label.uppercase(), style = webText(TwSize.x9, FontWeight.Black, Color.White, Tracking.wide))
        }
    }
}

@Composable
private fun StatsLegendItem(label: String, fill: Color, border: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val shape = RoundedCornerShape(2.dp)
        Box(Modifier.size(12.dp).clip(shape).background(fill).border(1.dp, border, shape))
        Spacer(Modifier.width(6.dp))
        Text(label.uppercase(), style = webText(TwSize.x9, FontWeight.Bold, Tw.slate200, Tracking.wide))
    }
}

@Composable
private fun StatsEmptyText(text: String) {
    Text(
        text.uppercase(),
        style = webText(TwSize.x10, FontWeight.Bold, Tw.slate500),
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
    )
}
