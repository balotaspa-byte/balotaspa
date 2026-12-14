package com.byrios.balotaspa.ui.pages.sales

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.Draw
import com.byrios.balotaspa.core.Ticket
import com.byrios.balotaspa.core.formatCurrency
import com.byrios.balotaspa.core.getCustomerDisplayName
import com.byrios.balotaspa.core.jsNumberToString
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebModal
import com.byrios.balotaspa.ui.webText
import com.byrios.balotaspa.ui.pages.ticket.TicketModal
import com.byrios.balotaspa.ui.pages.stats.NumberTicketSale
import com.composables.icons.lucide.R as LR
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val TicketsForNumberGradient = Brush.verticalGradient(listOf(Color(0xFF2A1C43), Color(0xFF170D2C)))

@Composable
internal fun TicketsForNumberModal(draw: Draw, number: String, items: List<NumberTicketSale>, onClose: () -> Unit) {
    var ticketToShow by remember(draw.id, number) { mutableStateOf<Ticket?>(null) }
    val maxPanelHeight = (LocalConfiguration.current.screenHeightDp * 0.8f).dp
    val timeFormat = remember { SimpleDateFormat("hh:mm a", Locale.US) }

    WebModal(
        onDismiss = onClose,
        dismissOnScrim = false,
        bottom = false,
        maxWidth = 448.dp,
        panelColor = Color.Transparent,
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxPanelHeight)
                .background(TicketsForNumberGradient),
        ) {
            // Header
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    val boxShape = RoundedCornerShape(12.dp)
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(boxShape)
                            .background(Brand.primary.copy(alpha = 0.10f))
                            .border(1.dp, Brand.primary.copy(alpha = 0.20f), boxShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            number,
                            style = webText(TwSize.xl, FontWeight.Black, Brand.primary),
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            "Detalle de Ventas",
                            style = webText(TwSize.lg, FontWeight.Bold, Color.White).copy(lineHeight = TwSize.lg * 1.25f),
                        )
                        Text(
                            "Clientes que compraron el $number",
                            style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400),
                        )
                    }
                }
                WebClickable(
                    modifier = Modifier.clip(CircleShape).padding(8.dp),
                    onClick = onClose,
                ) {
                    LIcon(LR.drawable.lucide_ic_x, size = 20.dp, tint = Tw.slate400)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.10f)))

            // List
            Column(
                Modifier
                    .weight(1f, fill = false)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (items.isNotEmpty()) {
                    items.forEach { info ->
                        val rowShape = RoundedCornerShape(12.dp)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .background(Color.White.copy(alpha = 0.05f))
                                .border(1.dp, Color.White.copy(alpha = 0.10f), rowShape)
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .background(Tw.slate700)
                                        .border(2.dp, Tw.slate500, CircleShape),
                                )
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(
                                        getCustomerDisplayName(info.ticket.customerName, null),
                                        style = webText(TwSize.sm, FontWeight.Bold, Tw.slate200),
                                    )
                                    Text(
                                        buildAnnotatedString {
                                            append(timeFormat.format(Date(info.ticket.timestamp)))
                                            append(" • ")
                                            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(draw.name) }
                                        },
                                        style = webText(TwSize.x10, FontWeight.Normal, Tw.slate400).copy(fontFamily = FontFamily.Monospace),
                                    )
                                }
                            }
                            Spacer(Modifier.width(16.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(formatCurrency(info.totalAmount), style = webText(TwSize.sm, FontWeight.Bold, Color.White))
                                    Text(
                                        "x${jsNumberToString(info.totalPieces)}",
                                        style = webText(TwSize.xs, FontWeight.Black, Color.White),
                                    )
                                }
                                Spacer(Modifier.width(16.dp))
                                WebClickable(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White.copy(alpha = 0.10f))
                                        .padding(12.dp),
                                    onClick = { ticketToShow = info.ticket },
                                ) {
                                    LIcon(LR.drawable.lucide_ic_receipt, size = 20.dp, tint = Tw.slate300)
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        "No se encontraron tickets para este número en el sorteo seleccionado.",
                        style = webText(TwSize.base, FontWeight.Normal, Tw.slate400),
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                    )
                }
            }
        }
    }

    ticketToShow?.let { ticket ->
        TicketModal(ticket = ticket, onClose = { ticketToShow = null })
    }
}
