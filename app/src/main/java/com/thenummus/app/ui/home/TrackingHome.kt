package com.thenummus.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.thenummus.app.data.ai.DailySummary
import com.thenummus.app.ui.components.BarSegment
import com.thenummus.app.ui.components.CategoryBreakdown
import com.thenummus.app.ui.components.CoinMark
import com.thenummus.app.ui.components.CoinMeter
import com.thenummus.app.ui.components.HeaderFigure
import com.thenummus.app.ui.components.HeaderStrip
import com.thenummus.app.ui.components.IndigoHeader
import com.thenummus.app.ui.components.StatTile
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.Tab
import com.thenummus.app.ui.components.TileKind
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatMoney
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.categoryColor

/** Home in tracking mode: what this month has cost so far, against the limit if there is one. */
@Composable
internal fun TrackingHome(
    home: TrackingHomeUi,
    summary: DailySummary?,
    comingUp: List<ComingUpItem>,
    onOpenSettings: () -> Unit,
    onOpenTab: (Tab) -> Unit,
    onOpenRecurring: (String?) -> Unit,
    onRetrySummary: () -> Unit,
    onOpenExchange: () -> Unit = {},
    onOpenUpdates: () -> Unit = {},
) {
    val c = Nummus.colors
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        IndigoHeader {
            HomeTopRow(onOpenSettings)
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (home.fraction != null) CoinMeter(home.fraction, size = 132.dp) else CoinMark(112.dp)
                Spacer(Modifier.width(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(home.monthLabel, style = NummusType.label, color = c.onPrimaryMuted)
                    when {
                        home.limit == null -> {
                            Text(home.spent.formatMoney(), style = NummusType.amountLarge, color = Color.White)
                            Text("spent this month", style = NummusType.body, color = c.onPrimaryMuted)
                        }
                        home.isOverLimit -> {
                            Text("${home.overBy.formatMoney()} over", style = NummusType.amountLarge, color = Color(0xFFFFC2A8))
                            Text("spent ${home.spent.formatMoney()} of ${home.limit.formatMoney()}", style = NummusType.body, color = c.onPrimaryMuted)
                        }
                        else -> {
                            Text(home.left!!.formatMoney(), style = NummusType.amountLarge, color = Color.White)
                            Text("left of your ${home.limit.formatMoney()} limit", style = NummusType.body, color = c.onPrimaryMuted)
                        }
                    }
                    if (home.moneyIn.isPositive) {
                        Text("${home.moneyIn.formatMoney()} came in", style = NummusType.label, color = c.onPrimaryMuted)
                    }
                }
            }
            HeaderStrip {
                if (home.limit != null) HeaderFigure("Spent", home.spent.formatMoney())
                HeaderFigure("Last month", home.lastMonth.formatMoney())
                HeaderFigure("Still due", home.committed.formatMoney(), valueColor = if (home.committed.isPositive) c.gold else Color.White)
                HeaderFigure("Days left", home.daysLeft.toString())
            }
        }

        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (home.isOverLimit) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.debtBg).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(NummusIcons.Alert, null, tint = c.debtText, modifier = Modifier.size(22.dp))
                    Text(
                        "You're ${home.overBy.formatMoney()} over this month's limit. It starts fresh on ${home.nextMonth.dayMonth()}.",
                        style = NummusType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = c.debtText,
                    )
                }
            }

            com.thenummus.app.ui.update.UpdateCard(onOpenUpdates)

            AbroadCard(onOpenExchange)

            ComingUpCard(comingUp, onOpenRecurring)

            summary?.let { SummaryCard(it, onRetry = onRetrySummary) }

            SurfaceCard(Modifier.fillMaxWidth()) {
                Text("Where it went", style = NummusType.title, color = c.ink)
                if (home.categories.isEmpty()) {
                    Text("Nothing spent yet this month. Tap the gold + to log your first spend.", style = NummusType.body, color = c.muted)
                } else {
                    CategoryBreakdown(home.categories.map { BarSegment(it.label, it.amount, categoryColor(it.colorIndex)) })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("On cards", home.cardSpent, TileKind.Neutral, Modifier.weight(1f)) { onOpenTab(Tab.Cards) }
                StatTile("Money in", home.moneyIn, TileKind.Neutral, Modifier.weight(1f)) { onOpenTab(Tab.History) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
