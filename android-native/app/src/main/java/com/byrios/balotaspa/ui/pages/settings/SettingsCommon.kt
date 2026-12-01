package com.byrios.balotaspa.ui.pages.settings

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import com.byrios.balotaspa.core.UserRole
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.CircleIconButton
import com.byrios.balotaspa.ui.Divider
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.LocalStore
import com.byrios.balotaspa.ui.SelectOption
import com.byrios.balotaspa.ui.Tracking
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebButton
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebInput
import com.byrios.balotaspa.ui.WebModal
import com.byrios.balotaspa.ui.WebSelect
import com.byrios.balotaspa.ui.labelText
import com.byrios.balotaspa.ui.webText
import java.util.Locale
import kotlin.math.abs
import com.composables.icons.lucide.R as LR

internal val SettingsModalBg = Color(0xFF1E1434)
internal val SettingsLime300 = Color(0xFFBEF264)
internal val SettingsLime400 = Color(0xFFA3E635)
internal val SettingsOrange600 = Color(0xFFEA580C)

/** Port of PermissionGuard.tsx. */
@Composable
internal fun SettingsPermissionGuard(
    allowedRoles: List<UserRole>,
    fallback: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    val user = LocalStore.current.currentUser
    if (user == null || user.role !in allowedRoles) fallback() else content()
}

/** `.form-compact .form-group`: 10px black slate-200 label + control. */
@Composable
internal fun SettingsField(
    label: String,
    modifier: Modifier = Modifier,
    labelAlign: TextAlign = TextAlign.Start,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier) {
        Text(
            label.uppercase(),
            style = labelText(Tw.slate200),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            textAlign = labelAlign,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(2.dp))
        content()
    }
}

/** `.form-compact` input: py-1.5 border-white/20. */
@Composable
internal fun SettingsInput(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    enabled: Boolean = true,
    textAlign: TextAlign = TextAlign.Start,
) {
    WebInput(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = placeholder,
        keyboardType = keyboardType,
        password = password,
        enabled = enabled,
        textAlign = textAlign,
        borderColor = Color.White.copy(alpha = 0.20f),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
internal fun SettingsSelect(
    value: String,
    options: List<SelectOption>,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    WebSelect(
        value = value,
        options = options,
        onSelect = onSelect,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** Lucide ToggleRight / ToggleLeft icon button. */
@Composable
internal fun SettingsToggleIcon(
    checked: Boolean,
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onColor: Color = Brand.primary,
    offColor: Color = Tw.slate700,
) {
    WebClickable(modifier = modifier, pressedScale = 0.9f, onClick = onClick) {
        LIcon(
            if (checked) LR.drawable.lucide_ic_toggle_right else LR.drawable.lucide_ic_toggle_left,
            size = size,
            tint = if (checked) onColor else offColor,
        )
    }
}

/** `.form-compact .form-group-inline` containing a toggle. */
@Composable
internal fun SettingsInlineToggle(label: String, checked: Boolean, onToggle: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label.uppercase(),
            style = webText(TwSize.xs, FontWeight.Bold, Color.White, Tracking.wider),
            modifier = Modifier.weight(1f),
        )
        SettingsToggleIcon(checked, 32.dp, onToggle)
    }
}

/** Centered form modal (bg-[#1e1434] max-w-[368px] rounded-3xl) with the web header. */
@Composable
internal fun SettingsFormModal(
    title: String,
    icon: Int,
    onClose: () -> Unit,
    dismissOnScrim: Boolean = false,
    spacing: Dp = 10.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    WebModal(
        onDismiss = onClose,
        dismissOnScrim = dismissOnScrim,
        bottom = false,
        maxWidth = 368.dp,
        panelColor = SettingsModalBg,
        padding = PaddingValues(16.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.05f))
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LIcon(icon, size = 16.dp, tint = Brand.primary)
            Spacer(Modifier.width(12.dp))
            Text(
                title.uppercase(),
                style = webText(TwSize.sm, FontWeight.Black, Color.White, Tracking.wider),
                modifier = Modifier.weight(1f),
            )
            CircleIconButton(
                LR.drawable.lucide_ic_x,
                onClose,
                size = 28.dp,
                iconSize = 16.dp,
                background = Color.White.copy(alpha = 0.10f),
                tint = Tw.slate300,
            )
        }
        Divider(Color.White.copy(alpha = 0.10f))
        val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.7f).dp
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

/** Rose error box: gap-3 text-rose-400 bg-rose-400/10 p-3.5 rounded-2xl border-rose-400/20, uppercase tracking-tight. */
@Composable
internal fun SettingsErrorBox(text: String, icon: Int = LR.drawable.lucide_ic_circle_alert) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Tw.rose400.copy(alpha = 0.10f))
            .border(1.dp, Tw.rose400.copy(alpha = 0.20f), shape)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LIcon(icon, size = 18.dp, tint = Tw.rose400)
        Spacer(Modifier.width(12.dp))
        Text(text.uppercase(), style = webText(TwSize.xs, FontWeight.Bold, Tw.rose400, Tracking.tight))
    }
}

/** Section header used by every tab: title (sm black widest) + subtitle (xs bold slate-500 wider). */
@Composable
internal fun SettingsSectionHeader(
    title: String,
    subtitle: String?,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title.uppercase(), style = webText(TwSize.sm, FontWeight.Black, Color.White, Tracking.widest))
            if (subtitle != null) {
                Text(subtitle.uppercase(), style = webText(TwSize.xs, FontWeight.Bold, Tw.slate500, Tracking.wider))
            }
        }
        if (action != null) {
            Spacer(Modifier.width(8.dp))
            action()
        }
    }
}

/** bg-white text-violet-950 px-4 h-10 rounded-xl font-bold text-xs uppercase tracking-wider gap-2 + 16px icon. */
@Composable
internal fun SettingsHeaderButton(text: String, icon: Int, onClick: () -> Unit, enabled: Boolean = true) {
    WebButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
        height = 40.dp,
        shape = RoundedCornerShape(12.dp),
        background = Color.White,
        contentColor = Tw.violet950,
        textSize = TwSize.xs,
        icon = icon,
        weight = FontWeight.Bold,
        tracking = Tracking.wider,
        iconSize = 16.dp,
    )
}

/** Generic modal footer button. */
@Composable
internal fun SettingsModalButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean,
    enabled: Boolean = true,
    icon: Int? = null,
    height: Dp = 40.dp,
    textSize: TextUnit = TwSize.sm,
) {
    WebButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        height = height,
        shape = RoundedCornerShape(16.dp),
        background = if (primary) Color.White else Color.White.copy(alpha = 0.10f),
        contentColor = if (primary) Tw.violet950 else Color.White.copy(alpha = 0.80f),
        textSize = textSize,
        icon = icon,
        iconSize = 16.dp,
    )
}

/** Spinning LoaderCircle (animate-spin). */
@Composable
internal fun SettingsSpinner(size: Dp, tint: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "settings-spin")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1000, easing = LinearEasing)),
        label = "settings-spin",
    )
    LIcon(LR.drawable.lucide_ic_loader_circle, modifier.rotate(angle), size, tint)
}

private val SETTINGS_FLOAT = Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)([eE][+-]?\\d+)?")
private val SETTINGS_INT = Regex("^[+-]?\\d+")

/** JS parseFloat (null = NaN). */
internal fun settingsParseFloat(text: String): Double? =
    SETTINGS_FLOAT.find(text.trim())?.value?.toDoubleOrNull()?.takeIf { it.isFinite() }

/** JS parseInt(text, 10) (null = NaN). */
internal fun settingsParseInt(text: String): Long? =
    SETTINGS_INT.find(text.trim())?.value?.toLongOrNull()

/** JS String(number). */
internal fun settingsJsNumber(value: Double): String =
    if (value.isFinite() && value == Math.rint(value) && abs(value) < 1e15) value.toLong().toString()
    else value.toString()

/** JS number.toFixed(2). */
internal fun settingsFixed2(value: Double): String = String.format(Locale.US, "%.2f", value)

/**
 * `<input type="number" value={n} onChange={e => set(parse(e.target.value) || 0)}>`: keeps the typed text while it
 * still represents the same number (so "0." or "" can be typed) and resyncs when the value changes elsewhere.
 */
@Composable
internal fun SettingsNumberInput(
    value: Double,
    onValue: (Double) -> Unit,
    modifier: Modifier = Modifier,
    integer: Boolean = false,
    enabled: Boolean = true,
    textAlign: TextAlign = TextAlign.Start,
) {
    fun parse(text: String): Double =
        if (integer) settingsParseInt(text)?.toDouble() ?: 0.0 else settingsParseFloat(text) ?: 0.0
    var text by remember { mutableStateOf(settingsJsNumber(value)) }
    val shown = if (parse(text) == value) text else settingsJsNumber(value)
    SettingsInput(
        value = shown,
        onValueChange = {
            text = it
            onValue(parse(it))
        },
        modifier = modifier,
        keyboardType = if (integer) KeyboardType.Number else KeyboardType.Decimal,
        enabled = enabled,
        textAlign = textAlign,
    )
}

/** `fixed bottom-5 right-5` lime "Configuración guardada." toast. */
@Composable
internal fun SettingsSavedToast(visible: Boolean, text: String = "Configuración guardada.") {
    if (!visible) return
    val margin = with(LocalDensity.current) { 20.dp.roundToPx() }
    val provider = remember(margin) {
        object : PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: IntRect,
                windowSize: IntSize,
                layoutDirection: LayoutDirection,
                popupContentSize: IntSize,
            ): IntOffset = IntOffset(
                (windowSize.width - popupContentSize.width - margin).coerceAtLeast(0),
                (windowSize.height - popupContentSize.height - margin).coerceAtLeast(0),
            )
        }
    }
    Popup(popupPositionProvider = provider) {
        val shape = RoundedCornerShape(16.dp)
        Row(
            Modifier
                .clip(shape)
                .background(Brand.darkBg)
                .background(SettingsLime400.copy(alpha = 0.10f))
                .border(1.dp, SettingsLime400.copy(alpha = 0.20f), shape)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LIcon(LR.drawable.lucide_ic_circle_alert, size = 18.dp, tint = SettingsLime400)
            Spacer(Modifier.width(12.dp))
            Text(text, style = webText(TwSize.sm, FontWeight.Bold, SettingsLime400))
        }
    }
}
