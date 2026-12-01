package com.byrios.balotaspa.ui.pages.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.byrios.balotaspa.core.jsNumberToString
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.pages.reports.RptColor
import com.byrios.balotaspa.ui.webText

/** Port of StatsGridCell.tsx. */
@Composable
internal fun StatsGridCell(
    number: String,
    amount: Double,
    isWinner: Boolean,
    position: String?,
    maxAmount: Double,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val intensity = if (maxAmount > 0) amount / maxAmount else 0.0
    val background = when {
        amount > 0 && isWinner -> Color(34, 197, 94).copy(alpha = 0.95f)
        amount > 0 -> Color(22, 163, 74).copy(alpha = (0.25 + intensity * 0.7).toFloat().coerceIn(0f, 1f))
        else -> Color.White.copy(alpha = 0.05f)
    }
    val bright = isWinner || intensity > 0.45
    val disabled = amount == 0.0
    val shape = RoundedCornerShape(4.dp)
    Box(
        modifier
            .aspectRatio(1f)
            .then(if (position != null || (isWinner && amount > 0)) Modifier.zIndex(1f) else Modifier)
            .alpha(if (disabled && !isWinner) 0.5f else 1f),
    ) {
        WebClickable(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .background(background)
                .then(
                    when {
                        isWinner && amount > 0 -> Modifier.border(2.dp, Color.White, shape)
                        isWinner -> Modifier.border(1.dp, RptColor.yellow300.copy(alpha = 0.8f), shape)
                        else -> Modifier
                    },
                ),
            enabled = !disabled,
            pressedScale = 1f,
            onClick = onClick,
        ) {
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    number,
                    style = webText(TwSize.x10, FontWeight.Black, if (bright) Color.White else Tw.slate300, Tracking.tight)
                        .copy(lineHeight = TwSize.x10),
                )
                if (amount > 0) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        "x${jsNumberToString(amount)}",
                        style = webText(7.sp, FontWeight.Bold, if (bright) Color.White.copy(alpha = 0.75f) else Tw.slate300)
                            .copy(lineHeight = 7.sp),
                        maxLines = 1,
                    )
                }
            }
        }
        if (position != null) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 2.dp, y = (-2).dp)
                    .zIndex(2f)
                    .wrapContentSize(unbounded = true)
                    .clip(RoundedCornerShape(50))
                    .background(RptColor.yellow300)
                    .border(1.dp, Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50))
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            ) {
                Text(position, style = webText(7.sp, FontWeight.Black, Color.Black).copy(lineHeight = 7.sp), maxLines = 1)
            }
        }
    }
}
