package com.thenummus.app.ui.home

import com.thenummus.app.domain.HomeCurrency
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import com.thenummus.app.ui.theme.Radius
import java.time.format.DateTimeFormatter
import java.util.Locale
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
import com.thenummus.app.ui.format.formatMoney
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
    onOpenRecurring: (String?) -> Unit,
    onOpenExchange: () -> Unit = {},
    onOpenUpdates: () -> Unit = {},
    viewModel: HomeViewModel = hiltViewModel(),
) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val trackingUi by viewModel.tracking.collectAsStateWithLifecycle()
    val summary by viewModel.summary.collectAsStateWithLifecycle()
    val comingUp by viewModel.comingUp.collectAsStateWithLifecycle()
    trackingUi?.let {
        TrackingHome(it, summary, comingUp, onOpenSettings, onOpenTab, onOpenRecurring, onRetrySummary = viewModel::refreshSummary, onOpenExchange = onOpenExchange, onOpenUpdates = onOpenUpdates)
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
                        Text("${home.overspent.formatMoney()} over", style = NummusType.amountLarge, color = Color(0xFFFFC2A8))
                        Text("spent ${home.spent.formatMoney()} of ${home.pool.formatMoney()}", style = NummusType.body, color = c.onPrimaryMuted)
                    } else {
                        Text(home.remaining.formatMoney(), style = NummusType.amountLarge, color = Color.White)
                        Text("left of ${home.pool.formatMoney()}", style = NummusType.body, color = c.onPrimaryMuted)
                        if (home.extraIncome.isPositive) {
                            Text("incl. ${home.extraIncome.formatMoney()} extra", style = NummusType.label, color = c.onPrimaryMuted)
                        }
                    }
                }
            }
            HeaderStrip {
                HeaderFigure("Spent", home.spent.formatMoney())
                HeaderFigure("Still due", home.committed.formatMoney(), valueColor = if (home.committed.isPositive) c.gold else Color.White)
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
                        "If nothing changes, ${home.overspent.formatMoney()} moves to Debt on ${home.nextReset.dayMonth()}. Your next cycle still starts at 100%.",
                        style = NummusType.body.copy(fontWeight = FontWeight.SemiBold),
                        color = c.debtText,
                    )
                }
            }

            com.thenummus.app.ui.update.UpdateCard(onOpenUpdates)

            AbroadCard(onOpenExchange)

            ComingUpCard(comingUp, onOpenRecurring)

            summary?.let { SummaryCard(it, onRetry = viewModel::refreshSummary) }

            SurfaceCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("Where it went", style = NummusType.title, color = c.ink, modifier = Modifier.weight(1f))
                    if (home.categories.isNotEmpty()) {
                        Text("${home.categoryTotal.formatMoney()} incl. cards", style = NummusType.chip, color = c.muted)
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
        Text("The Nummus", style = NummusType.title.copy(fontSize = 19.sp, fontWeight = FontWeight.ExtraBold), color = Color.White, modifier = Modifier.weight(1f))
        com.thenummus.app.ui.components.ProfileButton(onOpenSettings)
    }
}

@Composable
internal fun SummaryCard(summary: DailySummary, onRetry: () -> Unit) {
    val c = Nummus.colors
    val day = when (summary) {
        is DailySummary.Ready -> summary.day
        is DailySummary.Failed -> summary.day
    }
    val fromAi = summary is DailySummary.Ready && summary.fromAi
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(6.dp, Radius.l, ambientColor = Color(0x1417142E), spotColor = Color(0x1417142E))
            .clip(Radius.l)
            .background(c.surface)
            // A warm wash from the top-left corner, so the card reads as a note from someone, not a form.
            .background(Brush.linearGradient(listOf(c.goldSoft, c.goldSoft.copy(alpha = 0f)), end = Offset(900f, 500f)))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(c.gold), contentAlignment = Alignment.Center) {
                Icon(NummusIcons.Sparkle, null, tint = c.onGold, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("Yesterday", style = NummusType.title, color = c.ink)
                Text(day.format(SUMMARY_DAY), style = NummusType.label, color = c.muted)
            }
            if (fromAi) {
                Text(
                    "Gemini", style = NummusType.tiny.copy(fontWeight = FontWeight.Bold), color = c.goldText,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(c.goldSoft).padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
        when (summary) {
            is DailySummary.Ready -> Text(
                highlightFigures(summary.text, c.ink),
                style = NummusType.body.copy(fontSize = 15.sp, lineHeight = 23.sp), color = c.ink.copy(alpha = 0.86f),
            )
            is DailySummary.Failed -> {
                Text(summary.message, style = NummusType.body, color = c.muted)
                if (summary.retryable) {
                    Text(
                        "Try again", style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = c.onPrimarySoft,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(c.primarySoft)
                            .clickable(role = Role.Button, onClick = onRetry)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }
    }
}

private val SUMMARY_DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH)

/** Amounts (₹1,250) and percentages (89%) in bold, so the figures stand out as you skim. */
internal fun highlightFigures(text: String, color: Color): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in figurePattern(HomeCurrency.current.symbol).findAll(text)) {
        append(text, last, m.range.first)
        withStyle(SpanStyle(fontWeight = FontWeight.ExtraBold, color = color)) { append(m.value) }
        last = m.range.last + 1
    }
    append(text, last, text.length)
}

/** Rupee amounts as before, the home currency's symbol before or after a number, and percentages. */
private fun figurePattern(symbol: String): Regex {
    val number = """\d+([,.  ]\d+)*"""
    val s = Regex.escape(symbol)
    val rupee = Regex.escape("₹")
    return Regex("""[−-]?(?:$rupee|$s)\s?$number|$number\s?$s|\d+(\.\d+)?%""")
}