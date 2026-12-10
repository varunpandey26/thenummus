package com.thenummus.app.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.Radius

/** The indigo block at the top of most screens, with rounded bottom corners. */
@Composable
fun IndigoHeader(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(Radius.header)
            .background(Nummus.colors.header)
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

/** Header with a back button and a title. */
@Composable
fun TitleHeader(title: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit = {}) {
    IndigoHeader {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconAction(NummusIcons.Back, "Back", onBack, tint = Color.White, background = Color.Transparent)
                Spacer(Modifier.width(4.dp))
            }
            Text(title, style = NummusType.screenTitle, color = Color.White)
        }
        content()
    }
}

@Composable
fun IconAction(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    tint: Color,
    background: Color,
) {
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(background)
            .clickable(onClickLabel = description, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** White card with the brand's soft shadow. */
@Composable
fun SurfaceCard(
    modifier: Modifier = Modifier,
    padding: Int = 16,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .shadow(6.dp, Radius.l, ambientColor = Color(0x1417142E), spotColor = Color(0x1417142E))
            .clip(Radius.l)
            .background(Nummus.colors.surface)
            .padding(padding.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

enum class TileKind { Neutral, Savings, Debt }

@Composable
fun StatTile(
    label: String,
    amount: Money,
    kind: TileKind,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    val c = Nummus.colors
    val (bg, labelColor, valueColor) = when (kind) {
        TileKind.Neutral -> Triple(c.surface, c.muted, c.ink)
        TileKind.Savings -> Triple(c.savingsBg, c.savingsText, c.savingsText)
        TileKind.Debt -> Triple(c.debtBg, c.debtText, c.debtText)
    }
    Column(
        modifier
            .clip(Radius.m)
            .background(bg)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, tint = labelColor, modifier = Modifier.size(13.dp))
                Spacer(Modifier.width(5.dp))
            }
            Text(label, style = NummusType.label, color = labelColor)
        }
        Spacer(Modifier.height(4.dp))
        Text(amount.formatMoney(), style = NummusType.amount, color = valueColor, maxLines = 1)
    }
}

/** A card's heading with a small, quiet icon the size of the text. */
@Composable
fun CardTitle(text: String, icon: ImageVector, modifier: Modifier = Modifier) {
    val c = Nummus.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = c.muted, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, style = NummusType.title, color = c.ink)
    }
}

/** A selectable chip for payment methods and categories. */
@Composable
fun ChoiceChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    dot: Color? = null,
    icon: ImageVector? = null,
) {
    val c = Nummus.colors
    val shape = RoundedCornerShape(12.dp)
    val bg = when {
        selected && dot != null -> dot.copy(alpha = 0.16f)
        selected -> c.primary
        else -> c.surface
    }
    val fg = if (selected && dot == null) c.onPrimary else c.ink
    val border = when {
        selected && dot != null -> dot
        selected -> c.primary
        else -> c.outline
    }
    Row(
        Modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(bg)
            .border(1.5.dp, border, shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (dot != null) Box(Modifier.size(10.dp).clip(CircleShape).background(dot))
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(16.dp))
        Text(text, style = NummusType.chip.copy(fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.Bold else androidx.compose.ui.text.font.FontWeight.SemiBold), color = fg)
    }
}

@Composable
fun ChipGroup(content: @Composable () -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        content()
    }
}

enum class ButtonStyle { Primary, Soft, Outline, Danger }

@Composable
fun NummusButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: ButtonStyle = ButtonStyle.Primary,
    enabled: Boolean = true,
    icon: ImageVector? = null,
) {
    val c = Nummus.colors
    val (bg, fg) = when (style) {
        ButtonStyle.Primary -> c.primary to c.onPrimary
        ButtonStyle.Soft -> c.primarySoft to c.onPrimarySoft
        ButtonStyle.Outline -> c.surface to c.ink
        ButtonStyle.Danger -> c.debtBg to c.debtText
    }
    val shape = RoundedCornerShape(18.dp)
    Row(
        modifier
            .heightIn(min = 54.dp)
            .clip(shape)
            .background(if (enabled) bg else bg.copy(alpha = 0.4f))
            .then(if (style == ButtonStyle.Outline) Modifier.border(1.5.dp, c.outline, shape) else Modifier)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = NummusType.title, color = if (enabled) fg else fg.copy(alpha = 0.7f), textAlign = TextAlign.Center)
    }
}

/** Small section heading above a card. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = NummusType.title, color = Nummus.colors.ink, modifier = modifier)
}

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", NummusIcons.Home),
    Cards("Cards", NummusIcons.Card),
    Trends("Trends", NummusIcons.Trends),
    History("History", NummusIcons.History),
}

/** Bottom bar: four tabs with the gold Add button raised in the middle. */
@Composable
fun BottomBar(current: Tab, onSelect: (Tab) -> Unit, onAdd: () -> Unit) {
    val c = Nummus.colors
    Box(Modifier.fillMaxWidth()) {
        Row(
            Modifier
                .fillMaxWidth()
                .shadow(10.dp, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp), ambientColor = Color(0x1F17142E), spotColor = Color(0x1F17142E))
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                .background(c.surface)
                .navigationBarsPadding()
                .height(72.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TabItem(Tab.Home, current, onSelect, Modifier.weight(1f))
            TabItem(Tab.Cards, current, onSelect, Modifier.weight(1f))
            Spacer(Modifier.weight(1f))
            TabItem(Tab.Trends, current, onSelect, Modifier.weight(1f))
            TabItem(Tab.History, current, onSelect, Modifier.weight(1f))
        }
        // Slide up on the + to open Add entry: the button lifts with the thumb, and opens once pulled far enough.
        val lift = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        val density = LocalDensity.current
        val opensAt = with(density) { 44.dp.toPx() }
        val maxLift = with(density) { 14.dp.toPx() }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-26).dp)
                .graphicsLayer { translationY = -lift.value }
                .pointerInput(onAdd) {
                    var pulled = 0f
                    var opened = false
                    detectVerticalDragGestures(
                        onDragStart = { pulled = 0f; opened = false },
                        onDragEnd = { scope.launch { lift.animateTo(0f, spring(dampingRatio = 0.5f)) } },
                        onDragCancel = { scope.launch { lift.animateTo(0f) } },
                    ) { change, dy ->
                        change.consume()
                        pulled = (pulled - dy).coerceAtLeast(0f)
                        scope.launch { lift.snapTo(maxLift * (pulled / opensAt).coerceAtMost(1f)) }
                        if (!opened && pulled >= opensAt) { opened = true; onAdd() }
                    }
                }
                .size(62.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(c.background)
                .padding(4.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(c.gold)
                .clickable(onClickLabel = "Add entry", role = Role.Button, onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(NummusIcons.Plus, contentDescription = "Add entry", tint = c.onGold, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun TabItem(tab: Tab, current: Tab, onSelect: (Tab) -> Unit, modifier: Modifier) {
    val selected = tab == current
    val color = if (selected) Nummus.colors.primary else Nummus.colors.muted
    Column(
        modifier
            .heightIn(min = 56.dp)
            .selectable(selected = selected, role = Role.Tab) { onSelect(tab) },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(tab.icon, null, tint = color, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(tab.label, style = NummusType.tiny, color = color)
    }
}

/** A translucent strip inside the indigo header, e.g. three figures side by side. */
@Composable
fun HeaderStrip(content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(Color.White.copy(alpha = 0.12f))
            .padding(vertical = 10.dp, horizontal = 4.dp),
        content = content,
    )
}

@Composable
fun RowScope.HeaderFigure(label: String, value: String, valueColor: Color = Color.White) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = NummusType.tiny, color = Nummus.colors.onPrimaryMuted)
        Text(value, style = NummusType.bodyStrong.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold), color = valueColor)
    }
}
