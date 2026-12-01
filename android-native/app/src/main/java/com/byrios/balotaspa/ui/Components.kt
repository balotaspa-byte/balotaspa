package com.byrios.balotaspa.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.byrios.balotaspa.R
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import kotlinx.coroutines.launch
import com.composables.icons.lucide.R as LR

/** Lucide icon (same set as lucide-react). Use resources like `LR.drawable.lucide_ic_ticket`. */
@Composable
fun LIcon(res: Int, modifier: Modifier = Modifier, size: Dp = 20.dp, tint: Color = Color.White) {
    Icon(painterResource(res), contentDescription = null, modifier = modifier.size(size), tint = tint)
}

fun Modifier.noRippleClick(enabled: Boolean = true, onClick: () -> Unit): Modifier =
    this.then(Modifier.clickable(enabled = enabled, indication = null, interactionSource = null, onClick = onClick))

/** Applies Tailwind `active:scale-95` like press feedback. */
@Composable
fun Modifier.pressScale(
    interaction: MutableInteractionSource,
    pressed: Float = 0.95f,
): Modifier {
    val isPressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) pressed else 1f, label = "press")
    return this.scale(scale)
}

@Composable
fun WebClickable(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    pressedScale: Float = 0.95f,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .pressScale(interaction, pressedScale)
            .clickable(enabled = enabled, interactionSource = interaction, indication = null, onClick = onClick),
        content = content,
    )
}

fun Modifier.webBorder(color: Color = Color.White.copy(alpha = 0.05f), shape: Shape, width: Dp = 1.dp): Modifier =
    this.border(width, color, shape)

/** `.glass-card`. */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .clip(shape)
            .background(GlassBrush, shape)
            .border(1.dp, Color.White.copy(alpha = 0.05f), shape)
            .padding(contentPadding),
        content = content,
    )
}

/** `.keypad-button`. */
@Composable
fun KeypadButton(
    modifier: Modifier = Modifier,
    active: Boolean = false,
    onClick: () -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .height(58.dp)
            .clip(shape)
            .then(if (active || pressed) Modifier.background(KeypadActive) else Modifier.background(KeypadBrush))
            .border(1.dp, Color.White.copy(alpha = 0.05f), shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** `.form-group`: rounded-xl border-white/10 bg-white/5 p-3 + label. */
@Composable
fun FormGroup(
    label: String?,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(12.dp),
    ) {
        if (label != null) {
            Text(label.uppercase(), style = labelText())
            Spacer(Modifier.height(8.dp))
        }
        content()
    }
}

/** `.form-group-inline`: rounded-2xl row with label on the left. */
@Composable
fun FormGroupInline(
    label: String,
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label.uppercase(), style = webText(TwSize.xs, FontWeight.Bold, Color.White, Tracking.wider), modifier = Modifier.weight(1f))
        content()
    }
}

/** Web form input: bg-dark-bg border-white/10 rounded-lg px-3 py-2.5 text-sm, focus border brand-primary/80. */
@Composable
fun WebInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    textStyle: TextStyle = webText(TwSize.sm, FontWeight.Normal, Color.White),
    textAlign: TextAlign = TextAlign.Start,
    background: Color = Brand.darkBg,
    borderColor: Color = Color.White.copy(alpha = 0.10f),
    focusColor: Color = Brand.primary.copy(alpha = 0.8f),
    shape: Shape = RoundedCornerShape(8.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    minLines: Int = 1,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onDone: (() -> Unit)? = null,
    placeholderColor: Color = Tw.slate500,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = singleLine,
        minLines = minLines,
        textStyle = textStyle.copy(textAlign = textAlign),
        cursorBrush = SolidColor(Brand.primary),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        keyboardActions = KeyboardActions(onDone = { onDone?.invoke() }),
        interactionSource = interaction,
        modifier = modifier,
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(background)
                    .border(1.dp, if (focused) focusColor else borderColor, shape)
                    .padding(contentPadding)
                    .then(if (enabled) Modifier else Modifier.graphicsLayer { alpha = 0.5f }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (leading != null) {
                    leading()
                    Spacer(Modifier.width(8.dp))
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(
                            placeholder,
                            style = textStyle.copy(color = placeholderColor, textAlign = textAlign),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    inner()
                }
                if (trailing != null) {
                    Spacer(Modifier.width(8.dp))
                    trailing()
                }
            }
        },
    )
}

data class SelectOption(val value: String, val label: String)

/** Native-looking `<select>` with the same box as [WebInput]. */
@Composable
fun WebSelect(
    value: String,
    options: List<SelectOption>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = webText(TwSize.sm, FontWeight.Normal, Color.White),
    background: Color = Brand.darkBg,
    shape: Shape = RoundedCornerShape(8.dp),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
    enabled: Boolean = true,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape)
                .background(background)
                .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                .clickable(enabled = enabled) { open = true }
                .padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                options.firstOrNull { it.value == value }?.label ?: "",
                style = textStyle,
                modifier = Modifier.weight(1f),
                maxLines = 1,
            )
            LIcon(LR.drawable.lucide_ic_chevron_down, size = 16.dp, tint = Tw.slate400)
        }
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            containerColor = Brand.cardBg,
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            option.label,
                            style = webText(TwSize.sm, if (option.value == value) FontWeight.Bold else FontWeight.Normal,
                                if (option.value == value) Brand.strong else Color.White),
                        )
                    },
                    onClick = {
                        open = false
                        onSelect(option.value)
                    },
                )
            }
        }
    }
}

/** White primary button: bg-white text-violet-950 font-black uppercase tracking-widest rounded-xl. */
@Composable
fun WhiteButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    shape: Shape = RoundedCornerShape(12.dp),
    textSize: androidx.compose.ui.unit.TextUnit = TwSize.sm,
    icon: Int? = null,
) {
    WebButton(text, onClick, modifier, enabled, height, shape, Color.White, Tw.violet950, textSize, icon)
}

@Composable
fun BrandButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    shape: Shape = RoundedCornerShape(12.dp),
    textSize: androidx.compose.ui.unit.TextUnit = TwSize.sm,
    icon: Int? = null,
) {
    WebButton(text, onClick, modifier, enabled, height, shape, Brand.primary, Color.White, textSize, icon)
}

@Composable
fun WebButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    shape: Shape = RoundedCornerShape(12.dp),
    background: Color = Color.White.copy(alpha = 0.05f),
    contentColor: Color = Color.White,
    textSize: androidx.compose.ui.unit.TextUnit = TwSize.sm,
    icon: Int? = null,
    border: Color? = null,
    weight: FontWeight = FontWeight.Black,
    tracking: androidx.compose.ui.unit.TextUnit = Tracking.widest,
    uppercase: Boolean = true,
    iconSize: Dp = 18.dp,
) {
    WebClickable(
        modifier = modifier
            .height(height)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .clip(shape)
            .background(background, shape)
            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier),
        enabled = enabled,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                LIcon(icon, size = iconSize, tint = contentColor)
                if (text.isNotEmpty()) Spacer(Modifier.width(8.dp))
            }
            if (text.isNotEmpty()) {
                Text(
                    if (uppercase) text.uppercase() else text,
                    style = webText(textSize, weight, contentColor, tracking),
                    maxLines = 1,
                )
            }
        }
    }
}

/** Rounded icon button (e.g. modal close button). */
@Composable
fun CircleIconButton(
    icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    iconSize: Dp = 18.dp,
    background: Color = Color.Black.copy(alpha = 0.30f),
    tint: Color = Color.White.copy(alpha = 0.7f),
) {
    WebClickable(
        modifier = modifier.size(size).clip(CircleShape).background(background),
        onClick = onClick,
    ) {
        LIcon(icon, Modifier.align(Alignment.Center), iconSize, tint)
    }
}

/** Pill filters used in History/Stats (active: white bg + violet border). */
@Composable
fun PillTabs(
    options: List<SelectOption>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val active = option.value == selected
            val shape = RoundedCornerShape(50)
            WebClickable(
                modifier = Modifier
                    .clip(shape)
                    .background(if (active) Color.White else Color.White.copy(alpha = 0.05f))
                    .border(1.dp, if (active) Tw.violet400 else Color.White.copy(alpha = 0.10f), shape)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                onClick = { onSelect(option.value) },
            ) {
                Text(
                    option.label.uppercase(),
                    style = webText(TwSize.x10, FontWeight.Black, if (active) Tw.violet950 else Tw.slate400, Tracking.widest),
                )
            }
        }
    }
}

/** Simple switch: w-11 h-6 rounded-full, on = brand-primary. */
@Composable
fun WebToggle(checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean = true, onColor: Color = Brand.primary) {
    val offset by animateFloatAsState(if (checked) 1f else 0f, spring(stiffness = Spring.StiffnessMedium), label = "toggle")
    Box(
        modifier = Modifier
            .width(44.dp)
            .height(24.dp)
            .clip(RoundedCornerShape(50))
            .background(if (checked) onColor else Tw.slate700)
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .clickable(enabled = enabled) { onCheckedChange(!checked) }
            .padding(2.dp),
    ) {
        Box(
            Modifier
                .graphicsLayer { translationX = offset * 20.dp.toPx() }
                .size(20.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

/** Empty state used by History/Stats: round icon + uppercase title + subtitle. */
@Composable
fun EmptyState(
    icon: Int,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    dashed: Boolean = false,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (dashed) Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .dashedBorder(Color.White.copy(alpha = 0.10f), 16.dp)
                else Modifier,
            )
            .padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(64.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.05f)),
            contentAlignment = Alignment.Center,
        ) { LIcon(icon, size = 28.dp, tint = Tw.slate600) }
        Spacer(Modifier.height(16.dp))
        Text(title.uppercase(), style = webText(TwSize.xs, FontWeight.Black, Tw.slate500, Tracking.widest), textAlign = TextAlign.Center)
        if (subtitle != null) {
            Spacer(Modifier.height(6.dp))
            Text(subtitle, style = webText(TwSize.xs, FontWeight.Medium, Tw.slate600), textAlign = TextAlign.Center)
        }
    }
}

fun Modifier.dashedBorder(color: Color, radius: Dp, strokeWidth: Dp = 2.dp, dash: Dp = 8.dp): Modifier =
    this.then(
        Modifier.drawWithContent {
            drawContent()
            val stroke = androidx.compose.ui.graphics.drawscope.Stroke(
                width = strokeWidth.toPx(),
                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), dash.toPx() / 2)),
            )
            drawRoundRect(color = color, style = stroke, cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius.toPx()))
        },
    )

/**
 * Web modal: fixed overlay bg-black/80 + panel bg-[#170d2c] rounded-3xl border-white/10 that springs up.
 * [bottom] = items-end on mobile (web `items-end sm:items-center`).
 */
@Composable
fun WebModal(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    dismissOnScrim: Boolean = true,
    bottom: Boolean = true,
    maxWidth: Dp = 384.dp,
    panelColor: Color = Brand.darkBg,
    shape: Shape = RoundedCornerShape(24.dp),
    padding: PaddingValues = PaddingValues(16.dp),
    scrim: Color = Color.Black.copy(alpha = 0.80f),
    content: @Composable ColumnScope.() -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnClickOutside = dismissOnScrim),
    ) {
        var shown by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { shown = true }
        val progress by animateFloatAsState(if (shown) 1f else 0f, spring(dampingRatio = 0.9f, stiffness = 250f), label = "modal")
        Box(
            Modifier
                .fillMaxSize()
                .background(scrim.copy(alpha = scrim.alpha * progress))
                .noRippleClick(enabled = dismissOnScrim, onClick = onDismiss)
                .imePadding()
                .padding(padding),
            contentAlignment = if (bottom) Alignment.BottomCenter else Alignment.Center,
        ) {
            Column(
                modifier = modifier
                    .widthIn(max = maxWidth)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = progress
                        translationY = (1f - progress) * 50.dp.toPx()
                    }
                    .clip(shape)
                    .background(panelColor)
                    .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                    .noRippleClick { },
                content = content,
            )
        }
    }
}

/** Port of PinValidationModal.tsx. */
@Composable
fun PinValidationModal(
    expectedPin: String?,
    onClose: () -> Unit,
    onSuccess: () -> Unit,
    title: String = "Requiere Autorización",
    description: String = "Para continuar, por favor ingresa tu PIN de seguridad.",
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf("") }
    WebModal(onDismiss = onClose) {
        Box {
            Column {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Brand.primary.copy(alpha = 0.10f))
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LIcon(LR.drawable.lucide_ic_shield_check, size = 40.dp, tint = Brand.primary)
                    Spacer(Modifier.height(12.dp))
                    Text(title, style = webText(TwSize.lg, FontWeight.Black), textAlign = TextAlign.Center)
                    Text(description, style = webText(TwSize.xs, FontWeight.Medium, Tw.slate300), textAlign = TextAlign.Center)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Brand.primary.copy(alpha = 0.20f)))
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    WebInput(
                        value = pin,
                        onValueChange = { pin = it },
                        placeholder = "Ingresa tu PIN de seguridad",
                        password = true,
                        keyboardType = KeyboardType.NumberPassword,
                        textAlign = TextAlign.Center,
                        textStyle = webText(TwSize.lg, FontWeight.Bold, Color.White, Tracking.widest),
                        background = Color.Black.copy(alpha = 0.20f),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        focusColor = Brand.primary.copy(alpha = 0.5f),
                        leading = { LIcon(LR.drawable.lucide_ic_lock, size = 20.dp, tint = Tw.slate500) },
                    )
                    if (error.isNotEmpty()) {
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
                            Text(error.uppercase(), style = webText(TwSize.xs, FontWeight.Bold, Tw.rose400, Tracking.tight))
                        }
                    }
                    WhiteButton(
                        text = "Validar y Confirmar",
                        enabled = pin.isNotEmpty(),
                        height = 56.dp,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            if (expectedPin.isNullOrEmpty()) {
                                error = "No se ha configurado un PIN para el usuario actual."
                            } else if (pin == expectedPin) {
                                onSuccess()
                            } else {
                                error = "El PIN ingresado es incorrecto. Inténtalo de nuevo."
                                pin = ""
                            }
                        },
                    )
                }
            }
            CircleIconButton(LR.drawable.lucide_ic_x, onClose, Modifier.align(Alignment.TopEnd).padding(12.dp))
        }
    }
}

/** Port of PullToRefresh.tsx (brand circle with RefreshCw icon). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebPullToRefresh(
    onRefresh: suspend () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    var refreshing by remember { mutableStateOf(false) }
    val state = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            refreshing = true
            scope.launch {
                try { onRefresh() } finally { refreshing = false }
            }
        },
        state = state,
        modifier = modifier,
        indicator = {
            val fraction = if (refreshing) 1f else state.distanceFraction.coerceIn(0f, 1.5f)
            Box(
                Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        translationY = fraction * 100.dp.toPx() - 40.dp.toPx()
                        alpha = fraction.coerceAtMost(1f)
                    }
                    .clip(CircleShape)
                    .background(Brand.primary)
                    .padding(8.dp),
            ) {
                val infinite = androidx.compose.animation.core.rememberInfiniteTransition(label = "spin")
                val spin by infinite.animateFloat(
                    0f, 360f,
                    androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(900, easing = androidx.compose.animation.core.LinearEasing)),
                    label = "spin",
                )
                LIcon(
                    LR.drawable.lucide_ic_refresh_cw,
                    Modifier.rotate(if (refreshing) spin else fraction * 200f),
                    20.dp,
                    Color.Black,
                )
            }
        },
        content = content,
    )
}

/** Global `alert()` / `confirm()` replacement rendered by the app shell. */
object Dialogs {
    data class Request(val message: String, val confirm: Boolean, val onResult: (Boolean) -> Unit)

    internal val queue = mutableStateListOf<Request>()

    fun alert(message: String, onClose: () -> Unit = {}) {
        queue.add(Request(message, false) { onClose() })
    }

    fun confirm(message: String, onResult: (Boolean) -> Unit) {
        queue.add(Request(message, true, onResult))
    }
}

@Composable
fun DialogHost() {
    val request = Dialogs.queue.firstOrNull() ?: return
    fun finish(result: Boolean) {
        Dialogs.queue.remove(request)
        request.onResult(result)
    }
    AlertDialog(
        onDismissRequest = { finish(false) },
        containerColor = Brand.cardBg,
        text = { Text(request.message, style = webText(TwSize.base, FontWeight.Normal, Color.White)) },
        confirmButton = {
            TextButton(onClick = { finish(true) }) { Text("Aceptar", style = webText(TwSize.sm, FontWeight.Bold, Brand.strong)) }
        },
        dismissButton = if (request.confirm) {
            { TextButton(onClick = { finish(false) }) { Text("Cancelar", style = webText(TwSize.sm, FontWeight.Bold, Tw.slate300)) } }
        } else null,
    )
}

/** Generates a QR code bitmap (black on white) like react-qr-code / qrcode. */
fun qrBitmap(value: String, sizePx: Int, level: ErrorCorrectionLevel = ErrorCorrectionLevel.H, margin: Int = 0): Bitmap {
    val hints = mapOf(EncodeHintType.ERROR_CORRECTION to level, EncodeHintType.MARGIN to margin)
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
    val pixels = IntArray(matrix.width * matrix.height) { index ->
        if (matrix.get(index % matrix.width, index / matrix.width)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}

@Composable
fun QrCodeImage(value: String, size: Dp, modifier: Modifier = Modifier, level: ErrorCorrectionLevel = ErrorCorrectionLevel.H) {
    val bitmap = remember(value, level) { qrBitmap(value, 512, level).asImageBitmap() }
    Image(bitmap, contentDescription = null, modifier = modifier.size(size), contentScale = ContentScale.FillBounds)
}

@Composable
fun AppLogo(size: Dp, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(size * 0.28f)) {
    Image(painterResource(R.drawable.balotaspa_logo), contentDescription = "BalotasPa", modifier = modifier.size(size).clip(shape))
}

/** Records a composable into a bitmap (used to share/print graphic receipts and reports). */
class CaptureController internal constructor(internal val layer: GraphicsLayer) {
    suspend fun capture(): Bitmap = layer.toImageBitmap().asAndroidBitmap()
}

@Composable
fun rememberCaptureController(): CaptureController {
    val layer = rememberGraphicsLayer()
    return remember(layer) { CaptureController(layer) }
}

/** Marks content to capture. With [visible] = false the content is recorded but not drawn (hidden share images). */
fun Modifier.capturable(controller: CaptureController, visible: Boolean = true): Modifier =
    this.drawWithContent {
        controller.layer.record { this@drawWithContent.drawContent() }
        if (visible) drawLayer(controller.layer)
    }

/** Horizontal 1dp divider. */
@Composable
fun Divider(color: Color = Color.White.copy(alpha = 0.05f), modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(color))
}

/** Small uppercase badge. */
@Composable
fun Badge(text: String, color: Color, modifier: Modifier = Modifier, background: Color = color.copy(alpha = 0.10f)) {
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .border(1.dp, color.copy(alpha = 0.20f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) { Text(text.uppercase(), style = webText(TwSize.x9, FontWeight.Black, color, Tracking.wider)) }
}

fun Modifier.minTouch(): Modifier = this.heightIn(min = 40.dp)

val BrandGradient: Brush = Brush.linearGradient(listOf(Brand.primary, Tw.violet600))
