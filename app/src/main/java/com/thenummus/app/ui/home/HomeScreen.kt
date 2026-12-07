package com.thenummus.app.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.data.ai.DailySummary
import com.thenummus.app.ui.components.BarSegment
import com.thenummus.app.ui.components.CategoryBreakdown
import com.thenummus.app.ui.components.CoinMark
import com.thenummus.app.ui.components.CoinMeter
import com.thenummus.app.ui.components.HeaderFigure
import com.thenummus.app.ui.components.HeaderStrip
import com.thenummus.app.ui.components.IconAction
import com.thenummus.app.ui.components.IndigoHeader
import com.thenummus.app.ui.components.StatTile
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.Tab
import com.thenummus.app.ui.components.TileKind
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.ui.theme.categoryColor

@Composable
fun HomeScreen(
    onOpenSettings: () -> Unit,
    onOpenTab: (Tab) -> Unit,
    onOpenBalances: () -> Unit,
    viewModel: HomeViewModel = hiltViewModel(),
) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val trackingUi by viewModel.tracking.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    trackingUi?.let {
        TrackingHome(it, summary, onOpenSettings, onOpenTab, onRetrySummary = viewModel::refreshSummary)
        return
    }
    val home = ui ?: return
    val c = Nummus.colors

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        IndigoHeader {
            HomeTopRow(onOpenSettings)
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoinMeter(home.fraction, size = 132.dp)
                Spacer(Modifier.width(18.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(home.cycleLabel, style = NummusType.label, color = c.onPrimaryMuted)
                    if (home.isOverspent) {
                        Text("${home.overspent.formatRupees()} over", style = NummusType.amountLarge, color = Color(0xFFFFC2A8))
                        Text("spent ${home.spent.formatRupees()} of ${home.pool.formatRupees()}", style = NummusType.body, color = c.onPrimaryMuted)
                    } else {
                        Text(home.remaining.formatRupees(), style = NummusType.amountLarge, color = Color.White)
                        Text("left of ${home.pool.formatRupees()}", style = NummusType.body, color = c.onPrimaryMuted)
                        if (home.extraIncome.isPositive) {
                            Text("incl. ${home.extraIncome.formatRupees()} extra", style = NummusType.label, color = c.onPrimaryMuted)
                        }
                    }
                }
            }
            HeaderStrip {
                HeaderFigure("Spent", home.spent.formatRupees())
                HeaderFigure("Still due", home.committed.formatRupees(), valueColor = if (home.committed.isPositive) c.gold else Color.White)
                HeaderFigure("Days left", home.daysLeft.toString())
            }
        }

        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (home.isOverspent) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(c.debtBg).padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(NummusIcons.Alert, null, tint = c.debtText, modifier = Modifier.size(22.dp))
                    Text(
                        "If nothing changes, ${home.overspent.formatRupees()} moves to Debt on ${home.nextReset.dayMonth()}. Your next cycle still starts at 100%.",
                        style = NummusType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = c.debtText,
                    )
                }
            }

            summary?.let { SummaryCard(it, onRetry = viewModel::refreshSummary) }

            SurfaceCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Where it went", style = NummusType.title, color = c.ink, modifier = Modifier.weight(1f))
                    if (home.categories.isNotEmpty()) {
                        Text("${home.categoryTotal.formatRupees()} incl. cards", style = NummusType.chip, color = c.muted)
                    }
                }
                if (home.categories.isEmpty()) {
                    Text(
                        "Nothing spent yet this cycle. Tap the gold + to log your first spend.",
                        style = NummusType.body, color = c.muted,
                    )
                } else {
                    CategoryBreakdown(home.categories.map { BarSegment(it.label, it.amount, categoryColor(it.colorIndex)) })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Cards", home.cardSpent, TileKind.Neutral, Modifier.weight(1f)) { onOpenTab(Tab.Cards) }
                StatTile("Savings", home.savings, TileKind.Savings, Modifier.weight(1f), onOpenBalances)
                StatTile("Debt", home.debt, TileKind.Debt, Modifier.weight(1f), onOpenBalances)
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/** The brand name and the Settings button at the top of Home. */
@Composable
internal fun HomeTopRow(onOpenSettings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CoinMark(26.dp)
        Spacer(Modifier.width(8.dp))
        Text("thenummus", style = NummusType.title.copy(fontSize = 19.sp, fontWeight = FontWeight.ExtraBold), color = Color.White, modifier = Modifier.weight(1f))
        IconAction(NummusIcons.Profile, "Settings", onOpenSettings, tint = Color.White, background = Color.White.copy(alpha = 0.14f))
    }
}

@Composable
internal fun SummaryCard(summary: DailySummary, onRetry: () -> Unit) {
    val c = Nummus.colors
    SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(c.goldSoft), contentAlignment = Alignment.Center) {
                Icon(NummusIcons.Sparkle, null, tint = c.goldText, modifier = Modifier.size(18.dp))
            }
            when (summary) {
                is DailySummary.Ready -> Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("Yesterday: ") }
                        append(summary.text)
                    },
                    style = NummusType.body.copy(lineHeight = 20.sp), color = c.ink,
                )
                is DailySummary.Failed -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(summary.message, style = NummusType.body, color = c.muted)
                    if (summary.retryable) {
                        Text(
                            "Try again", style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = c.primary,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onRetry).padding(vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}