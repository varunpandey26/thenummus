package com.thenummus.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.deductions.icon
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType

private const val SHOWN = 3

/** Recurring items due soon or overdue. Tapping one opens it to mark it done; hidden when there are none. */
@Composable
internal fun ComingUpCard(items: List<ComingUpItem>, onOpen: (String?) -> Unit) {
    if (items.isEmpty()) return
    val c = Nummus.colors
    SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Coming up", style = NummusType.title, color = c.ink, modifier = Modifier.weight(1f))
            Text(
                if (items.size > SHOWN) "All ${items.size}" else "See all",
                style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = c.primary,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { onOpen(null) }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        Column(Modifier.padding(bottom = 6.dp)) {
            items.take(SHOWN).forEach { item ->
                Row(
                    Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(item.id) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val (bg, fg) = if (item.overdue) c.debtBg to c.debtText else c.goldSoft to c.goldText
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(bg), contentAlignment = Alignment.Center) {
                        Icon(item.kind.icon(), item.kind.label, tint = fg, modifier = Modifier.size(18.dp))
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(item.name, style = NummusType.bodyStrong, color = c.ink)
                        Text(item.detail, style = NummusType.label, color = if (item.overdue) c.debtText else c.muted)
                    }
                    item.amount?.let { Text(it.formatRupees(), style = NummusType.bodyStrong.copy(fontWeight = FontWeight.ExtraBold), color = c.ink) }
                }
            }
        }
    }
}
