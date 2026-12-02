package com.byrios.balotaspa.ui.pages.results

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.currentDrawDay
import com.byrios.balotaspa.core.formatAMPM
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.getDrawPrizeDigits
import com.byrios.balotaspa.core.getPrizePositionLabel
import com.byrios.balotaspa.core.jsToFixed
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebButton
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebModal
import com.byrios.balotaspa.ui.formatDrawDay
import com.byrios.balotaspa.ui.webText
import com.composables.icons.lucide.R as LR

internal data class ResultsStats(
    val sales: Double = 0.0,
    val prizes: Double = 0.0,
    val commission: Double = 0.0,
    val utility: Double = 0.0,
)

private val ResultsRed700 = Color(0xFFB91C1C)
private val ResultsRed950 = Color(0xFF450A0A)
private val ResultsPlaceholder = Color(0xFF9CA3AF)
private val ResultsWhite5 = Color.White.copy(alpha = 0.05f)

/** "Añadir Resultados" action card (CEO only). */
@Composable
internal fun ResultsActionCard(onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    WebClickable(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(8.dp, shape)
            .clip(shape)
            .background(Brand.primary)
            .padding(16.dp),
        pressedScale = 0.98f,
        onClick = onClick,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "AÑADIR RESULTADOS",
                    style = webText(TwSize.xs, FontWeight.Black, Color.White, Tracking.widest).copy(lineHeight = TwSize.xs),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "SELECCIONAR SORTEO PARA INGRESAR NÚMEROS",
                    style = webText(8.sp, FontWeight.Bold, Color.White.copy(alpha = 0.7f), Tracking.tight),
                )
            }
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(Color.White.copy(alpha = 0.2f)),
                contentAlignment = Alignment.Center,
            ) { LIcon(LR.drawable.lucide_ic_trophy, size = 16.dp, tint = Color.White) }
        }
    }
}

/** A row of the "Sorteos de Hoy" list. */
@Composable
internal fun ResultsDrawCard(
    draw: Draw,
    hasResults: Boolean,
    prizesExceedSales: Boolean,
    selected: Boolean,
    canEdit: Boolean,
    onOpenEditor: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    val background = if (prizesExceedSales) ResultsRed700 else Brand.cardBg
    val border = when {
        prizesExceedSales -> Tw.red400
        selected -> Brand.primary.copy(alpha = 0.4f)
        else -> ResultsWhite5
    }
    WebClickable(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(4.dp, shape)
            .clip(shape)
            .background(background)
            .border(1.dp, border, shape)
            .padding(12.dp),
        enabled = canEdit && !hasResults,
        pressedScale = 1f,
        onClick = onOpenEditor,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    draw.name,
                    style = webText(13.sp, FontWeight.Black, Color.White).copy(lineHeight = 15.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    formatAMPM(draw.drawTime).uppercase(),
                    style = webText(TwSize.x10, FontWeight.Bold, if (prizesExceedSales) Color.White else Tw.slate400, Tracking.wide),
                    maxLines = 1,
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (hasResults) {
                    Row(
                        Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        draw.results.orEmpty().forEach { result ->
                            val long = result.length > 6
                            Box(
                                Modifier
                                    .height(32.dp)
                                    .defaultMinSize(minWidth = if (long) 58.dp else 32.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.White)
                                    .border(1.dp, Color.White, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    result,
                                    style = webText(if (long) TwSize.x9 else TwSize.xs, FontWeight.Black, Tw.slate900),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                    if (canEdit) {
                        Spacer(Modifier.width(6.dp))
                        ResultsSmallIconButton(
                            icon = LR.drawable.lucide_ic_pen,
                            background = if (prizesExceedSales) Color.White else ResultsWhite5,
                            tint = if (prizesExceedSales) Tw.slate900 else Tw.slate300,
                            onClick = onOpenEditor,
                        )
                        Spacer(Modifier.width(6.dp))
                        ResultsSmallIconButton(
                            icon = LR.drawable.lucide_ic_trash_2,
                            background = if (prizesExceedSales) ResultsRed950 else Tw.rose500.copy(alpha = 0.1f),
                            tint = if (prizesExceedSales) Color.White else Tw.rose400,
                            onClick = onDelete,
                        )
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                    Text("PENDIENTE", style = webText(8.sp, FontWeight.Black, Tw.slate400, Tracking.widest))
                }
            }
        }
    }
}

@Composable
private fun ResultsSmallIconButton(icon: Int, background: Color, tint: Color, onClick: () -> Unit) {
    WebClickable(
        modifier = Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(background),
        onClick = onClick,
    ) { LIcon(icon, Modifier.align(Alignment.Center), 14.dp, tint) }
}

private fun resultsPositionColor(index: Int): Color = when (index) {
    0 -> Tw.yellow400
    1 -> Tw.blue500
    2 -> Tw.orange500
    else -> Tw.emerald400
}

/** Modal to enter / edit the results of [draw]. */
@Composable
internal fun ResultsEditorModal(
    draw: Draw,
    canPublish: Boolean,
    resultValues: List<String>,
    resultCount: Int,
    totalPieces: Double,
    stats: ResultsStats,
    focusRequesters: List<FocusRequester>,
    onValueChange: (index: Int, value: String) -> Unit,
    onClose: () -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.92f).dp
    WebModal(
        onDismiss = onClose,
        dismissOnScrim = false,
        bottom = false,
        maxWidth = 448.dp,
        shape = RoundedCornerShape(16.dp),
        padding = PaddingValues(12.dp),
    ) {
        Column(
            Modifier
                .heightIn(max = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ResultsEditorHeader(draw, totalPieces, stats.utility < 0, onClose)
            ResultsEditorInputs(draw, canPublish, resultValues, resultCount, focusRequesters, onValueChange, onSave, onDelete)
            ResultsStatsGrid(stats)
        }
    }
}

@Composable
private fun ResultsEditorHeader(draw: Draw, totalPieces: Double, negative: Boolean, onClose: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (negative) Tw.rose500.copy(alpha = 0.1f) else Brand.cardBg)
            .border(1.dp, if (negative) Tw.rose500.copy(alpha = 0.2f) else ResultsWhite5, shape)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(ResultsWhite5),
                contentAlignment = Alignment.Center,
            ) { LIcon(LR.drawable.lucide_ic_clock, size = 16.dp, tint = Tw.slate400) }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(draw.name.uppercase(), style = webText(TwSize.xs, FontWeight.Black, Color.White, Tracking.tight))
                Text(formatAMPM(draw.drawTime).uppercase(), style = webText(8.sp, FontWeight.Bold, Tw.slate500, Tracking.widest))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(horizontalAlignment = Alignment.End) {
                Text("FRACCIONES", style = webText(7.sp, FontWeight.Black, Tw.slate500, Tracking.widest))
                val pieces = if (totalPieces == Math.rint(totalPieces)) totalPieces.toLong().toString() else jsToFixed(totalPieces, 2)
                Text(pieces, style = webText(TwSize.base, FontWeight.Black, Color.White).copy(lineHeight = TwSize.base))
            }
            Spacer(Modifier.width(16.dp))
            ResultsSmallIconButton(LR.drawable.lucide_ic_x, ResultsWhite5, Tw.slate500, onClose)
        }
    }
}

@Composable
private fun ResultsEditorInputs(
    draw: Draw,
    canPublish: Boolean,
    resultValues: List<String>,
    resultCount: Int,
    focusRequesters: List<FocusRequester>,
    onValueChange: (index: Int, value: String) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val current = resultValues.take(resultCount)
    val canSave = current.size == resultCount &&
        current.withIndex().all { (index, value) -> value.length == getDrawPrizeDigits(draw, index) }
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(8.dp, shape)
            .clip(shape)
            .background(Brand.cardBg)
            .border(1.dp, ResultsWhite5, shape)
            .padding(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            resultValues.withIndex().chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { (index, value) ->
                        Column(
                            Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                getPrizePositionLabel(index).uppercase(),
                                style = webText(7.sp, FontWeight.Black, Tw.slate300, Tracking.widest),
                            )
                            ResultsDigitInput(
                                value = value,
                                digits = getDrawPrizeDigits(draw, index),
                                color = resultsPositionColor(index),
                                focusRequester = focusRequesters.getOrNull(index),
                                onValueChange = { onValueChange(index, it) },
                            )
                        }
                    }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        if (!canPublish) {
            val date = draw.currentDrawDay()?.let { " del ${formatDrawDay(it)}" }.orEmpty()
            Text(
                "Guardar se habilita al cierre del sorteo$date. Si sales antes de guardar, se descartan los números.",
                style = webText(TwSize.xs, FontWeight.Bold, Tw.slate300),
            )
            Spacer(Modifier.height(8.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            WebButton(
                text = if (draw.results != null) "Actualizar" else "Guardar",
                onClick = onSave,
                enabled = canPublish && canSave,
                modifier = Modifier.weight(1f),
                height = 40.dp,
                background = Color.White,
                contentColor = Tw.violet950,
                textSize = TwSize.x10,
                icon = LR.drawable.lucide_ic_save,
                iconSize = 14.dp,
            )
            if (draw.results != null && canPublish) {
                val deleteShape = RoundedCornerShape(12.dp)
                WebClickable(
                    modifier = Modifier
                        .width(48.dp)
                        .height(40.dp)
                        .clip(deleteShape)
                        .background(Tw.rose500.copy(alpha = 0.1f))
                        .border(1.dp, Tw.rose500.copy(alpha = 0.2f), deleteShape),
                    pressedScale = 0.98f,
                    onClick = onDelete,
                ) { LIcon(LR.drawable.lucide_ic_trash_2, Modifier.align(Alignment.Center), 16.dp, Tw.rose500) }
            }
        }
    }
}

@Composable
private fun ResultsDigitInput(
    value: String,
    digits: Int,
    color: Color,
    focusRequester: FocusRequester?,
    onValueChange: (String) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val filled = value.isNotEmpty()
    val shape = RoundedCornerShape(12.dp)
    val size = when {
        digits > 6 -> TwSize.xs
        digits > 4 -> TwSize.sm
        else -> TwSize.lg
    }
    val style = webText(size, FontWeight.Black, if (filled) Color.Black else Tw.slate500).copy(textAlign = TextAlign.Center)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = style,
        cursorBrush = SolidColor(if (filled) Color.Black else color),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier),
        decorationBox = { inner ->
            Box(
                Modifier
                    .fillMaxSize()
                    .clip(shape)
                    .background(if (filled) color else Brand.darkBg)
                    .border(
                        2.dp,
                        when {
                            filled -> color
                            focused -> color.copy(alpha = 0.5f)
                            else -> ResultsWhite5
                        },
                        shape,
                    )
                    .padding(horizontal = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (value.isEmpty()) {
                    Text(
                        "-".repeat(digits),
                        style = style.copy(color = ResultsPlaceholder),
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                inner()
            }
        },
    )
}

@Composable
private fun ResultsStatsGrid(stats: ResultsStats) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ResultsStatCell("VENTAS", stats.sales, Color.White, Brand.cardBg, ResultsWhite5, Modifier.weight(1f))
        ResultsStatCell("COMIS", stats.commission, Tw.blue400, Brand.cardBg, ResultsWhite5, Modifier.weight(1f))
        ResultsStatCell("PREMIOS", stats.prizes, Tw.rose400, Brand.cardBg, ResultsWhite5, Modifier.weight(1f))
        val positive = stats.utility >= 0
        ResultsStatCell(
            "UTIL",
            stats.utility,
            if (positive) Tw.emerald400 else Tw.rose400,
            if (positive) Tw.emerald500.copy(alpha = 0.1f) else Tw.rose500.copy(alpha = 0.1f),
            if (positive) Tw.emerald500.copy(alpha = 0.2f) else Tw.rose500.copy(alpha = 0.2f),
            Modifier.weight(1f),
        )
    }
}

@Composable
private fun ResultsStatCell(label: String, amount: Double, color: Color, background: Color, border: Color, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .clip(shape)
            .background(background)
            .border(1.dp, border, shape)
            .padding(8.dp),
    ) {
        Text(label, style = webText(7.sp, FontWeight.Black, Tw.slate500, Tracking.widest))
        Spacer(Modifier.height(2.dp))
        Text("$" + formatCurrency(amount), style = webText(TwSize.x10, FontWeight.Black, color))
    }
}

/** "Seleccionar Sorteo" bottom sheet with active draws pending results. */
@Composable
internal fun ResultsDrawPickerModal(
    draws: List<Draw>,
    selectedDrawId: String?,
    onSelect: (Draw) -> Unit,
    onClose: () -> Unit,
) {
    val maxListHeight = (LocalConfiguration.current.screenHeightDp * 0.6f).dp
    WebModal(
        onDismiss = onClose,
        bottom = true,
        maxWidth = 448.dp,
        panelColor = Brand.cardBg,
        shape = RoundedCornerShape(topStart = 40.dp, topEnd = 40.dp),
        padding = PaddingValues(0.dp),
    ) {
        Column(Modifier.padding(24.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("SELECCIONAR SORTEO", style = webText(TwSize.sm, FontWeight.Black, Color.White, 0.2.em))
                WebClickable(onClick = onClose) { LIcon(LR.drawable.lucide_ic_x, size = 24.dp, tint = Tw.slate500) }
            }
            Spacer(Modifier.height(24.dp))
            Column(
                Modifier.heightIn(max = maxListHeight).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                draws.forEach { draw ->
                    ResultsPickerItem(draw, draw.id == selectedDrawId) { onSelect(draw) }
                }
                if (draws.isEmpty()) {
                    Text(
                        "No hay sorteos activos pendientes de resultados.",
                        style = webText(TwSize.xs, FontWeight.Bold, Tw.slate500),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ResultsPickerItem(draw: Draw, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    WebClickable(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (selected) Brand.primary.copy(alpha = 0.1f) else ResultsWhite5)
            .border(1.dp, if (selected) Brand.primary.copy(alpha = 0.3f) else ResultsWhite5, shape)
            .padding(16.dp),
        pressedScale = 1f,
        onClick = onClick,
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            val results = draw.results
            Row(Modifier.weight(1f, fill = false), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (results != null) Brand.primary.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center,
                ) { LIcon(LR.drawable.lucide_ic_clock, size = 20.dp, tint = if (results != null) Brand.primary else Tw.slate500) }
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(draw.name, style = webText(TwSize.sm, FontWeight.Black, Color.White))
                    Spacer(Modifier.height(2.dp))
                    Text(formatAMPM(draw.drawTime).uppercase(), style = webText(TwSize.x10, FontWeight.Bold, Tw.slate500, Tracking.widest))
                }
            }
            if (results != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    results.forEach { result ->
                        Box(
                            Modifier
                                .defaultMinSize(minWidth = 24.dp, minHeight = 24.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Brand.primary.copy(alpha = 0.2f))
                                .border(1.dp, Brand.primary.copy(alpha = 0.2f), RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) { Text(result, style = webText(TwSize.x10, FontWeight.Black, Color.White), maxLines = 1) }
                    }
                }
            }
        }
    }
}

/** Success toast; the web places it at bottom-24 of the viewport (43dp above the 53dp bottom nav). */
@Composable
internal fun ResultsSuccessToast(visible: Boolean, message: String, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = slideInVertically { it } + fadeIn(),
        exit = slideOutVertically { it } + fadeOut(),
    ) {
        Row(
            Modifier
                .shadow(24.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(Brand.primary)
                .padding(horizontal = 24.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LIcon(LR.drawable.lucide_ic_circle_check, size = 18.dp, tint = Color.White)
            Spacer(Modifier.width(12.dp))
            Text(message.uppercase(), style = webText(TwSize.xs, FontWeight.Black, Color.White, Tracking.widest))
        }
    }
}
