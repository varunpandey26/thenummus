package com.thenummus.app.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.domain.model.Money
import com.thenummus.app.ui.components.BarSegment
import com.thenummus.app.ui.components.CategoryBreakdown
import com.thenummus.app.ui.components.IndigoHeader
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.ui.history.EntryRow
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.ui.theme.categoryColor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

@HiltViewModel
class CardsViewModel @Inject constructor(repository: FinanceRepository) : ViewModel() {
    val ui: StateFlow<CardsUi?> = repository.state
        .map { (it as? FinanceState.Ready)?.data?.let(CardsUi::from) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@Composable
fun CardsScreen(onEditEntry: (String) -> Unit, onOpenSettings: () -> Unit, viewModel: CardsViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val cards = ui ?: return
    val c = Nummus.colors

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        IndigoHeader {
            com.thenummus.app.ui.components.TabTitle("Card dashboard", onOpenSettings)
            Row(verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text("Spent on cards · ${cards.rangeLabel}", style = NummusType.chip, color = c.onPrimaryMuted)
                    Text(cards.cardSpent.formatRupees(), style = NummusType.display.copy(fontSize = 36.sp), color = Color.White)
                }
                CardGlyph()
            }
            Text(
                if (cards.isTracking) "Card spends count in the month you swipe. Paying the bill doesn't count again."
                else "Card spends don't lower your salary %. Paying the card bill does.",
                style = NummusType.chip, color = c.onPrimaryMuted,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            )
        }

        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Figure("Bills paid this ${cards.unit}", cards.billsPaid, c.ink, Modifier.weight(1f))
                Figure("Refunds to card", cards.refundsToCard, c.savingsText, Modifier.weight(1f))
            }

            if (cards.categories.isNotEmpty()) {
                SurfaceCard(Modifier.fillMaxWidth()) {
                    Text("By category", style = NummusType.title, color = c.ink)
                    CategoryBreakdown(cards.categories.map { BarSegment(it.label, it.amount, categoryColor(it.colorIndex)) })
                }
            }

            if (cards.rows.isEmpty()) {
                Text(
                    "No card activity this ${cards.unit}. Spends you log with a credit card show up here.",
                    style = NummusType.body, color = c.muted,
                    modifier = Modifier.padding(top = 12.dp),
                )
            } else {
                SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
                    Column(Modifier.padding(vertical = 2.dp)) {
                        cards.rows.forEachIndexed { i, row ->
                            if (i > 0) HorizontalDivider(color = c.divider, modifier = Modifier.padding(horizontal = 14.dp))
                            EntryRow(row, onClick = { onEditEntry(row.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Figure(label: String, amount: Money, color: Color, modifier: Modifier) {
    SurfaceCard(modifier, padding = 14) {
        Column {
            Text(label, style = NummusType.label.copy(fontWeight = FontWeight.SemiBold), color = Nummus.colors.muted)
            Text(amount.formatRupees(), style = NummusType.amount, color = color, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/** The small gold card with its chip, from the design. */
@Composable
private fun CardGlyph() {
    Box(Modifier.size(64.dp, 44.dp).clip(RoundedCornerShape(10.dp)).background(Nummus.colors.gold)) {
        Box(
            Modifier.offset(10.dp, 12.dp).size(14.dp, 10.dp).clip(RoundedCornerShape(3.dp)).background(Color(0xFF8A6100)),
        )
    }
}
