package com.thenummus.app.ui.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.deductions.icon
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType

/** Pages in the looping carousel; the start sits in the middle so it can be swiped either way. */
private const val LOOP_PAGES = 10_000

/**
 * Recurring items due soon or overdue, one at a time in a carousel that loops round, most urgent
 * first, with a dot per item. Tapping one opens it to mark it done; hidden when there are none.
 */
@Composable
internal fun ComingUpCard(items: List<ComingUpItem>, onOpen: (String?) -> Unit) {
    if (items.isEmpty()) return
    val c = Nummus.colors
    val n = items.size
    SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
        Row(Modifier.padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            com.thenummus.app.ui.components.CardTitle("Coming up", com.thenummus.app.ui.theme.NummusIcons.Calendar, Modifier.weight(1f))
            // A small button, not a bare link.
            Row(
                Modifier.padding(end = 6.dp).clip(RoundedCornerShape(10.dp)).background(c.primary.copy(alpha = 0.14f))
                    .clickable(role = Role.Button) { onOpen(null) }
                    .padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(if (n > 1) "All $n" else "See all", style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = c.primary)
                Icon(com.thenummus.app.ui.theme.NummusIcons.Chevron, null, tint = c.primary, modifier = Modifier.size(14.dp))
            }
        }
        if (n == 1) {
            ComingUpRow(items.single(), onOpen)
            Box(Modifier.height(6.dp))
            return@SurfaceCard
        }
        val start = LOOP_PAGES / 2 - (LOOP_PAGES / 2) % n
        val pager = rememberPagerState(initialPage = start) { LOOP_PAGES }
        // Back to the most urgent item whenever the list changes (or first arrives).
        LaunchedEffect(items.map { it.id }) { pager.scrollToPage(start) }
        HorizontalPager(pager, Modifier.fillMaxWidth(), key = { it }) { page ->
            ComingUpRow(items[page % n], onOpen)
        }
        val current = pager.currentPage % n
        Row(
            Modifier.fillMaxWidth().padding(bottom = 12.dp, top = 2.dp)
                .semantics { contentDescription = "Item ${current + 1} of $n, swipe for more" },
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(n) { i ->
                val selected = i == current
                val width by animateDpAsState(if (selected) 18.dp else 6.dp, label = "dot")
                Box(
                    Modifier.height(6.dp).width(width).clip(CircleShape)
                        .background(if (selected) c.primary else c.outline),
                )
            }
        }
    }
}

@Composable
private fun ComingUpRow(item: ComingUpItem, onOpen: (String?) -> Unit) {
    val c = Nummus.colors
    // Each slide is its own tinted panel, so a swipe moves a whole box.
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp)).background(c.primary.copy(alpha = 0.14f))
            .clickable(role = Role.Button) { onOpen(item.id) }.padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val (bg, fg) = if (item.overdue) c.debtBg to c.debtText else c.goldSoft to c.goldText
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) {
            Icon(item.kind.icon(), item.kind.label, tint = fg, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(item.name, style = NummusType.bodyStrong, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(item.detail, style = NummusType.label, color = if (item.overdue) c.debtText else c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        item.amount?.let { Text(it.formatMoney(), style = NummusType.bodyStrong.copy(fontWeight = FontWeight.ExtraBold), color = c.ink) }
    }
}
