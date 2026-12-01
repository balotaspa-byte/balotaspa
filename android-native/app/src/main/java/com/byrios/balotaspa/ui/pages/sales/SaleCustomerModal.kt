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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.byrios.balotaspa.core.DrawEntryGroup
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.formatPlayNumberForDisplay
import com.byrios.balotaspa.core.getPlayTypeAbbreviation
import com.byrios.balotaspa.core.jsNumberToString
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.CircleIconButton
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebModal
import com.byrios.balotaspa.ui.webText
import com.composables.icons.lucide.R as LR
import kotlinx.coroutines.launch

/** Port of src/components/Sales/SaleCustomerModal.tsx. */
@Composable
internal fun SaleCustomerModal(
    isOpen: Boolean,
    onClose: () -> Unit,
    onConfirm: suspend (String) -> Unit,
    isSubmitting: Boolean,
    initialName: String,
    previewGroups: List<DrawEntryGroup>,
    totalAmount: Double,
    isEditing: Boolean,
    isDrawOpen: Boolean,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(initialName) }
    var isConfirming by remember { mutableStateOf(false) }

    LaunchedEffect(isOpen, initialName) {
        if (isOpen) name = initialName
    }

    if (!isOpen) return

    val totalLines = previewGroups.sumOf { it.entries.size }
    val loading = isSubmitting || isConfirming
    val canSubmit = !loading && isDrawOpen

    fun handleSubmit() {
        if (isSubmitting || isConfirming || !isDrawOpen) return
        isConfirming = true
        scope.launch {
            try {
                onConfirm(name.trim())
            } finally {
                isConfirming = false
            }
        }
    }

    WebModal(
        onDismiss = { if (!loading) onClose() },
        dismissOnScrim = !loading,
        padding = androidx.compose.foundation.layout.PaddingValues(12.dp),
    ) {
        Box {
            Column {
                // Header
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Brand.primary.copy(alpha = 0.10f))
                        .padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LIcon(LR.drawable.lucide_ic_user_plus, size = 40.dp, tint = Brand.primary)
                    Spacer(Modifier.height(12.dp))
                    Text(
                        if (isEditing) "Actualizar Venta" else "Finalizar Venta",
                        style = webText(TwSize.lg, FontWeight.Black, Color.White),
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "Revisa los detalles y asigna un cliente antes de confirmar.",
                        style = webText(TwSize.xs, FontWeight.Medium, Tw.slate300),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 300.dp),
                    )
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.primary.copy(alpha = 0.20f)))

                // Body
                Column(
                    Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (!isDrawOpen) {
                        val closedShape = RoundedCornerShape(12.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(closedShape)
                                .background(Tw.rose500.copy(alpha = 0.10f))
                                .border(1.dp, Tw.rose500.copy(alpha = 0.30f), closedShape)
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            LIcon(LR.drawable.lucide_ic_lock, size = 16.dp, tint = Tw.rose300)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "El sorteo cerró. Esta venta ya no se puede registrar ni modificar.",
                                style = webText(TwSize.xs, FontWeight.Bold, Tw.rose300),
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "NOMBRE DEL CLIENTE (OPCIONAL)",
                            style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400, Tracking.wider),
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        val focusRequester = remember { FocusRequester() }
                        val interaction = remember { MutableInteractionSource() }
                        val focused by interaction.collectIsFocusedAsState()
                        val inputShape = RoundedCornerShape(12.dp)
                        val inputStyle = webText(TwSize.base, FontWeight.Bold, Color.White)
                        LaunchedEffect(Unit) {
                            runCatching { focusRequester.requestFocus() }
                        }
                        BasicTextField(
                            value = name,
                            onValueChange = { name = it },
                            singleLine = true,
                            textStyle = inputStyle,
                            cursorBrush = SolidColor(Brand.primary),
                            interactionSource = interaction,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { handleSubmit() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester),
                            decorationBox = { inner ->
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(inputShape)
                                        .background(Color.Black.copy(alpha = 0.20f))
                                        .border(
                                            2.dp,
                                            if (focused) Brand.primary.copy(alpha = 0.5f) else Color.White.copy(alpha = 0.10f),
                                            inputShape,
                                        )
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                ) {
                                    if (name.isEmpty()) {
                                        Text("Cliente General", style = inputStyle.copy(color = Tw.slate600))
                                    }
                                    inner()
                                }
                            },
                        )
                    }

                    // Summary
                    val summaryShape = RoundedCornerShape(16.dp)
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(summaryShape)
                            .background(Color.Black.copy(alpha = 0.20f))
                            .border(1.dp, Color.White.copy(alpha = 0.05f), summaryShape)
                            .padding(12.dp),
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("RESUMEN DEL TICKET", style = webText(TwSize.xs, FontWeight.Bold, Tw.slate400, Tracking.wider))
                            Text("$totalLines JUGADAS", style = webText(TwSize.xs, FontWeight.Bold, Color.White, Tracking.wider))
                        }
                        Spacer(Modifier.height(12.dp))
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .verticalScroll(rememberScrollState())
                                .padding(end = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            previewGroups.forEach { group ->
                                val groupShape = RoundedCornerShape(12.dp)
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(groupShape)
                                        .background(Brand.darkBg)
                                        .border(1.dp, Color.White.copy(alpha = 0.05f), groupShape)
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            group.drawName.uppercase(),
                                            style = webText(11.sp, FontWeight.Black, Color.White, Tracking.wider),
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text("$${formatCurrency(group.subtotal)}", style = webText(TwSize.xs, FontWeight.Black, Color.White))
                                    }
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        group.entries.forEach { entry ->
                                            Row(
                                                Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        formatPlayNumberForDisplay(entry.number, entry.type),
                                                        style = webText(TwSize.xs, FontWeight.Bold, Color.White, Tracking.widest),
                                                    )
                                                    Spacer(Modifier.width(8.dp))
                                                    Text(
                                                        getPlayTypeAbbreviation(entry.type),
                                                        style = webText(TwSize.xs, FontWeight.SemiBold, Tw.slate500),
                                                    )
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        "x${jsNumberToString(entry.pieces)}",
                                                        style = webText(TwSize.xs, FontWeight.SemiBold, Tw.slate400),
                                                    )
                                                    Spacer(Modifier.width(12.dp))
                                                    Text(
                                                        "$${formatCurrency(entry.amount)}",
                                                        style = webText(TwSize.xs, FontWeight.Bold, Tw.slate200),
                                                        textAlign = TextAlign.End,
                                                        modifier = Modifier.widthIn(min = 48.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Box(Modifier.fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.05f)))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("TOTAL GENERAL", style = webText(TwSize.sm, FontWeight.Bold, Tw.slate300, Tracking.wider))
                            Text("$${formatCurrency(totalAmount)}", style = webText(TwSize.lg, FontWeight.Black, Color.White))
                        }
                    }
                }

                // Footer
                Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.05f)))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.20f))
                        .padding(16.dp),
                ) {
                    val btnShape = RoundedCornerShape(16.dp)
                    WebClickable(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .alpha(if (canSubmit) 1f else 0.4f)
                            .clip(btnShape)
                            .background(Color.White, btnShape),
                        enabled = canSubmit,
                        onClick = { handleSubmit() },
                    ) {
                        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                when {
                                    loading -> "PROCESANDO..."
                                    !isDrawOpen -> "SORTEO CERRADO"
                                    isEditing -> "CONFIRMAR CAMBIOS"
                                    else -> "REGISTRAR VENTA"
                                },
                                style = webText(TwSize.sm, FontWeight.Black, Tw.violet950, Tracking.widest),
                                maxLines = 1,
                            )
                            if (!loading) {
                                Spacer(Modifier.width(8.dp))
                                LIcon(
                                    if (isDrawOpen) LR.drawable.lucide_ic_arrow_right else LR.drawable.lucide_ic_lock,
                                    size = 18.dp,
                                    tint = Tw.violet950,
                                )
                            }
                        }
                    }
                }
            }

            CircleIconButton(
                LR.drawable.lucide_ic_x,
                { if (!loading) onClose() },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(12.dp)
                    .alpha(if (loading) 0.3f else 1f),
            )
        }
    }
}
