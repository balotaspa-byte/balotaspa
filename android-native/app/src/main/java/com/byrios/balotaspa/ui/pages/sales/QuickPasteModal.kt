package com.byrios.balotaspa.ui.pages.sales

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.ChancePrice
import com.byrios.balotaspa.core.Entry
import com.byrios.balotaspa.core.GameType
import com.byrios.balotaspa.core.generateId
import com.byrios.balotaspa.core.jsNumber
import com.byrios.balotaspa.core.jsParseInt
import com.byrios.balotaspa.core.toFixed2
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.CircleIconButton
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebModal
import com.byrios.balotaspa.ui.WhiteButton
import com.byrios.balotaspa.ui.noRippleClick
import com.byrios.balotaspa.ui.webText
import com.composables.icons.lucide.R as LR

private val QuickPasteSeparators = Regex("[\\u2010-\\u2015\\u2212\\u2043_:;=*|\\\\~]")
private val QuickPasteSpacers = Regex("[\\n\\r\\t,]")
private val QuickPasteWhitespace = Regex("[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+")
private val QuickPastePaleNumber = Regex("^(\\d{2})[-/.](\\d{2})$")
private val QuickPasteFourDigits = Regex("^\\d{4}$")
private val QuickPasteTwoDigits = Regex("^\\d{2}$")
private val QuickPasteAmount = Regex("^(?:\\d+(?:\\.\\d+)?|\\.\\d+)$")
private val QuickPasteDottedPale = Regex("^(\\d{2})\\.(\\d{2})$")
private val QuickPasteNonDigits = Regex("\\D")
private val QuickPastePaleSplit = Regex("[-/]")
private val QuickPasteInternalSeparator = Regex("[/\\-.]")

private class QuickPasteError(message: String) : Exception(message)

/** Port of QuickPasteModal.handleProcess parsing. Throws [QuickPasteError] with the web message. */
private fun quickPasteParse(
    text: String,
    gameMode: GameType,
    requiredDigits: Int,
    unitPrice: Double?,
    chancePrice: ChancePrice?,
    isInverted: Boolean,
    billeteUnitPrice: Double,
    pricePerTime: Double,
): List<Entry> {
    val normalizedText = text.replace(QuickPasteSeparators, "-").replace(QuickPasteSpacers, " ")
    val tokens = normalizedText.split(QuickPasteWhitespace).filter { it.isNotEmpty() }

    val pricePerUnit = when (gameMode) {
        GameType.BILLETE, GameType.BILLETE_ESPECIAL -> billeteUnitPrice.takeIf { it != 0.0 && !it.isNaN() } ?: 1.0
        GameType.PALE -> 1.0
        GameType.CHANCE -> unitPrice ?: chancePrice?.value ?: pricePerTime.takeIf { it != 0.0 } ?: 1.0
    }

    fun isPaleNumber(value: String) = QuickPasteFourDigits.matches(value) || QuickPastePaleNumber.matches(value)
    fun isAmount(value: String) = QuickPasteAmount.matches(value)
    fun dottedPale(value: String): String? = QuickPasteDottedPale.find(value)?.let { "${it.groupValues[1]}${it.groupValues[2]}" }

    val newEntries = mutableListOf<Entry>()
    var i = 0
    while (i < tokens.size) {
        val token = tokens[i]
        var numStr: String
        var qtyStr: String

        if (gameMode == GameType.PALE) {
            val paleNumber = QuickPastePaleNumber.find(token)
            val tokenParts = token.split(QuickPastePaleSplit)

            if (isInverted && tokenParts.size == 3 && isAmount(tokenParts[0]) &&
                QuickPasteTwoDigits.matches(tokenParts[1]) && QuickPasteTwoDigits.matches(tokenParts[2])
            ) {
                qtyStr = tokenParts[0]
                numStr = "${tokenParts[1]}${tokenParts[2]}"
            } else if (isInverted && tokenParts.size == 2 && isAmount(tokenParts[0]) &&
                (QuickPasteFourDigits.matches(tokenParts[1]) || dottedPale(tokenParts[1]) != null)
            ) {
                qtyStr = tokenParts[0]
                numStr = dottedPale(tokenParts[1]) ?: tokenParts[1]
            } else if (!isInverted && tokenParts.size == 3 &&
                QuickPasteTwoDigits.matches(tokenParts[0]) && QuickPasteTwoDigits.matches(tokenParts[1]) && isAmount(tokenParts[2])
            ) {
                numStr = "${tokenParts[0]}${tokenParts[1]}"
                qtyStr = tokenParts[2]
            } else if (!isInverted && tokenParts.size == 2 &&
                (QuickPasteFourDigits.matches(tokenParts[0]) || dottedPale(tokenParts[0]) != null) && isAmount(tokenParts[1])
            ) {
                numStr = dottedPale(tokenParts[0]) ?: tokenParts[0]
                qtyStr = tokenParts[1]
            } else if (isInverted && isAmount(token) && i + 1 < tokens.size && isPaleNumber(tokens[i + 1])) {
                qtyStr = token
                i++
                numStr = tokens[i].replace(QuickPasteNonDigits, "")
            } else if (isInverted && i > 0 && isPaleNumber(token) && isAmount(tokens[i - 1])) {
                numStr = token.replace(QuickPasteNonDigits, "")
                qtyStr = tokens[i - 1]
            } else if (!isInverted && (paleNumber != null || QuickPasteFourDigits.matches(token))) {
                if (i + 1 >= tokens.size) throw QuickPasteError("Falta la cantidad para el Palé: \"$token\".")
                numStr = token.replace(QuickPasteNonDigits, "")
                i++
                qtyStr = tokens[i]
            } else {
                throw QuickPasteError(
                    "Formato inválido en \"$token\". Para Palé use 1234-2, 2112-0.10 o 12-34-2${if (isInverted) " (cantidad primero)" else ""}.",
                )
            }
        } else {
            if (QuickPasteInternalSeparator.containsMatchIn(token)) {
                val parts = token.split(QuickPasteInternalSeparator).filter { it.isNotEmpty() }
                if (parts.size != 2) throw QuickPasteError("Formato inválido en \"$token\". Use el formato número/cantidad.")
                numStr = if (isInverted) parts[1] else parts[0]
                qtyStr = if (isInverted) parts[0] else parts[1]
            } else {
                if (i + 1 >= tokens.size) throw QuickPasteError("Falta la cantidad para el número: \"$token\".")
                numStr = if (isInverted) tokens[i + 1] else tokens[i]
                qtyStr = if (isInverted) tokens[i] else tokens[i + 1]
                i++
            }
        }

        if (numStr.length != requiredDigits) {
            throw QuickPasteError("El número \"$numStr\" debe tener $requiredDigits cifras para el modo ${gameMode.wire}.")
        }

        val pieces = if (gameMode == GameType.PALE) jsNumber(qtyStr) else jsParseInt(qtyStr)?.toDouble() ?: Double.NaN
        if (!pieces.isFinite() || pieces <= 0) {
            throw QuickPasteError("La cantidad \"$qtyStr\" es inválida para el número \"$numStr\".")
        }

        newEntries.add(
            Entry(
                id = generateId(),
                number = numStr,
                amount = toFixed2(pieces * pricePerUnit),
                pieces = pieces,
                type = gameMode,
                priceId = if (gameMode == GameType.CHANCE && chancePrice != null) chancePrice.id else null,
                status = "pending",
            ),
        )
        i++
    }
    return newEntries
}

/** Port of src/components/Sales/QuickPasteModal.tsx ("Pegado Rápido"). */
@Composable
internal fun QuickPasteModal(
    isOpen: Boolean,
    onClose: () -> Unit,
    onConfirm: (List<Entry>) -> Unit,
    gameMode: GameType,
    requiredDigits: Int,
    unitPrice: Double?,
    chancePrice: ChancePrice?,
    isInverted: Boolean,
    setIsInverted: (Boolean) -> Unit,
) {
    val store = LocalStore.current
    var text by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    if (!isOpen) return

    fun handleProcess() {
        if (text.isBlank()) return
        val entries = try {
            quickPasteParse(
                text = text,
                gameMode = gameMode,
                requiredDigits = requiredDigits,
                unitPrice = unitPrice,
                chancePrice = chancePrice,
                isInverted = isInverted,
                billeteUnitPrice = store.settings.billete.unitPrice,
                pricePerTime = store.settings.pricePerTime,
            )
        } catch (parseError: QuickPasteError) {
            error = parseError.message
            return
        }
        onConfirm(entries)
        text = ""
        error = null
    }

    WebModal(onDismiss = onClose, dismissOnScrim = false, maxWidth = 512.dp) {
        // Header
        Row(
            Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Brand.primary.copy(alpha = 0.20f)),
                    contentAlignment = Alignment.Center,
                ) {
                    LIcon(LR.drawable.lucide_ic_zap, size = 22.dp, tint = Brand.primary)
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text("PEGADO RÁPIDO", style = webText(TwSize.base, FontWeight.Black, Color.White, Tracking.wider))
                    Text(
                        "MODO: ${gameMode.wire}",
                        style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400, Tracking.tight),
                    )
                }
            }
            CircleIconButton(
                LR.drawable.lucide_ic_x,
                onClose,
                size = 36.dp,
                iconSize = 20.dp,
                background = Color.White.copy(alpha = 0.05f),
                tint = Tw.slate400,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))

        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.05f))
                    .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    LIcon(LR.drawable.lucide_ic_arrow_left_right, size = 16.dp, tint = Brand.primary)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        "ORDEN: ${if (isInverted) "CANTIDAD / NÚMERO" else "NÚMERO / CANTIDAD"}",
                        style = webText(TwSize.xs, FontWeight.Bold, Tw.slate300, Tracking.wider),
                    )
                }
                Text(
                    "INVERTIR",
                    style = webText(TwSize.xs, FontWeight.Black, Color.White, Tracking.wider),
                    modifier = Modifier.noRippleClick { setIsInverted(!isInverted) },
                )
            }

            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val areaShape = RoundedCornerShape(12.dp)
            val areaStyle = webText(TwSize.base, FontWeight.Normal, Color.White).copy(fontFamily = FontFamily.Monospace)
            BasicTextField(
                value = text,
                onValueChange = {
                    text = it
                    error = null
                },
                textStyle = areaStyle,
                cursorBrush = SolidColor(Brand.primary),
                interactionSource = interaction,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp),
                decorationBox = { inner ->
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(areaShape)
                            .background(Color.Black.copy(alpha = 0.20f))
                            .border(2.dp, if (focused) Brand.primary.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.05f), areaShape)
                            .padding(16.dp),
                    ) {
                        if (text.isEmpty()) {
                            Text(
                                if (gameMode == GameType.PALE) {
                                    "Ej: 12-34-2 45-78-1.5 (Palé cantidad primero si invierte)"
                                } else {
                                    "Ej: 74-6 47-6 75-7 (o use espacios, comas, saltos de línea)"
                                },
                                style = areaStyle.copy(color = Tw.slate600),
                            )
                        }
                        inner()
                    }
                },
            )

            val currentError = error
            if (currentError != null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Tw.rose400.copy(alpha = 0.10f))
                        .border(1.dp, Tw.rose400.copy(alpha = 0.20f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    LIcon(LR.drawable.lucide_ic_circle_alert, size = 18.dp, tint = Tw.rose400)
                    Spacer(Modifier.width(12.dp))
                    Text(currentError.uppercase(), style = webText(TwSize.xs, FontWeight.Bold, Tw.rose400, Tracking.tight))
                }
            }

            Text(
                buildAnnotatedString {
                    append("Separe las jugadas con ")
                    withStyle(SpanStyle(color = Tw.slate300, fontWeight = FontWeight.Bold)) { append("espacios, comas o saltos de línea") }
                    append(". Puede usar ")
                    withStyle(SpanStyle(color = Tw.slate300, fontWeight = FontWeight.Bold)) { append("- / .") }
                    append(" para separar número y cantidad.")
                },
                style = webText(TwSize.xs, FontWeight.SemiBold, Tw.slate500).copy(lineHeight = TwSize.xs * 1.625f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
        Box(
            Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.20f))
                .padding(16.dp),
        ) {
            WhiteButton(
                text = "Procesar y Agregar",
                onClick = { handleProcess() },
                modifier = Modifier.fillMaxWidth(),
                enabled = text.isNotBlank(),
                height = 52.dp,
                shape = RoundedCornerShape(16.dp),
            )
        }
    }
}
