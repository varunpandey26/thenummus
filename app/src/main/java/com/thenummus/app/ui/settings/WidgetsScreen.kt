package com.thenummus.app.ui.settings

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.widget.FormWidgetReceiver
import com.thenummus.app.widget.QuickAddWidgetReceiver

/** How many widgets the app has, for the Settings row. */
const val WIDGET_COUNT = 2

/** Settings → Widgets: what the two home-screen widgets do and how to add them (IDEA 4.14). */
@Composable
fun WidgetsScreen(onBack: () -> Unit) {
    StatusBarIcons(lightIcons = true)
    val c = Nummus.colors
    val context = LocalContext.current
    // Some launchers can place a widget for the app; others need it added by hand.
    val canPin = remember { context.getSystemService(AppWidgetManager::class.java)?.isRequestPinAppWidgetSupported == true }

    Column(Modifier.fillMaxSize()) {
        TitleHeader("Widgets", onBack = onBack)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Log a spend straight from your home screen, without opening the app.",
                style = NummusType.body, color = c.muted,
            )

            WidgetCard(
                icon = NummusIcons.Plus, gold = true,
                name = "Quick add", size = "Small · 1 tile",
                text = "The gold + on your home screen. Tap it and the add-entry form opens over your home screen; the app itself doesn't open. Save, and you're back where you were.",
                canPin = canPin, onAdd = { pin(context, QuickAddWidgetReceiver::class.java) },
            )
            WidgetCard(
                icon = NummusIcons.Document, gold = false,
                name = "Add entry (full page)", size = "Large · a whole page",
                text = "The whole form with a keypad, on its own home-screen page. Swipe to it, type the amount, pick how you paid and what it was for, and Save. More opens the full form for a note or another date.",
                canPin = canPin, onAdd = { pin(context, FormWidgetReceiver::class.java) },
            )

            Text("How to add one yourself", style = NummusType.title, color = c.ink, modifier = Modifier.padding(top = 8.dp).semantics { heading() })
            SurfaceCard(Modifier.fillMaxWidth()) {
                listOf(
                    "Touch and hold an empty spot on your home screen.",
                    "Tap Widgets.",
                    "Find The Nummus.",
                    "Drag Quick add or Add entry where you want it.",
                ).forEachIndexed { i, step ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(26.dp).clip(CircleShape).background(c.primarySoft), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", style = NummusType.label, color = c.onPrimarySoft)
                        }
                        Text(step, style = NummusType.body, color = c.ink)
                    }
                }
                Text("Tip: give the full-page form its own page, so one swipe brings it up.", style = NummusType.label, color = c.muted)
            }

            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.savingsBg).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(NummusIcons.Shield, null, tint = c.savingsText, modifier = Modifier.size(20.dp))
                Text(
                    "Widgets only add entries. They never show your balance or past spends, so your numbers stay behind the app lock.",
                    style = NummusType.body, color = c.savingsText,
                )
            }
        }
    }
}

@Composable
private fun WidgetCard(
    icon: ImageVector,
    gold: Boolean,
    name: String,
    size: String,
    text: String,
    canPin: Boolean,
    onAdd: () -> Unit,
) {
    val c = Nummus.colors
    SurfaceCard(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(52.dp).clip(if (gold) CircleShape else RoundedCornerShape(14.dp))
                    .background(if (gold) c.gold else c.primarySoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, null, tint = if (gold) c.onGold else c.onPrimarySoft, modifier = Modifier.size(26.dp))
            }
            Column {
                Text(name, style = NummusType.bodyStrong, color = c.ink)
                Text(size, style = NummusType.label, color = c.muted)
            }
        }
        Text(text, style = NummusType.body, color = c.muted)
        if (canPin) {
            NummusButton("Add to home screen", onClick = onAdd, modifier = Modifier.fillMaxWidth(), style = com.thenummus.app.ui.components.ButtonStyle.Soft, icon = NummusIcons.Plus)
        }
    }
}

/** Asks the launcher to place the widget; Android shows its own confirm. */
private fun pin(context: Context, receiver: Class<*>) {
    val manager = context.getSystemService(AppWidgetManager::class.java) ?: return
    runCatching { manager.requestPinAppWidget(ComponentName(context, receiver), null, null) }
}
