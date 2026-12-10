package com.thenummus.app.ui.exchange

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thenummus.app.ui.components.CurrencyChip
import com.thenummus.app.ui.components.CurrencyPickerDialog
import com.thenummus.app.ui.components.SurfaceCard
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.settings.GroupLabel
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons

/** Settings → Currency exchange (IDEA 4.11). */
@Composable
fun ExchangeScreen(onBack: () -> Unit, viewModel: ExchangeViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val ui by viewModel.ui.collectAsStateWithLifecycle()
    val s = ui ?: return
    val c = Nummus.colors
    var pickingHere by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize()) {
        TitleHeader("Currency exchange", onBack = onBack)
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Where you are
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button) { pickingHere = true }
                    .padding(vertical = 6.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(NummusIcons.Globe, null, tint = c.muted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    when {
                        !s.here.known -> "Where you are: not detected"
                        s.here.manual -> "You're in ${s.here.currency.flag} ${s.here.currency.country} (set by you)"
                        else -> "You're in ${s.here.currency.flag} ${s.here.currency.country}"
                    },
                    style = NummusType.body, color = c.ink, modifier = Modifier.weight(1f),
                )
                Text("Change", style = NummusType.bodyStrong, color = c.primary)
            }

            val offerLocation by viewModel.offerLocation.collectAsStateWithLifecycle()
            if (offerLocation && !s.here.known) LocationOffer(viewModel::locationAnswered)

            AmountCard(s, viewModel)

            if (s.error != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.error, style = NummusType.label, color = c.debtText, modifier = Modifier.weight(1f))
                    TextButton(onClick = viewModel::refresh) { Text("Try again") }
                }
            }
            s.ratesLine?.let { Text(it, style = NummusType.label, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp)) }

            if (s.favourites.isNotEmpty()) {
                GroupLabel("Favourites")
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.favourites.forEach { FavouriteCard(it, onStar = { viewModel.toggleFavourite(it.currency.code) }, modifier = Modifier.weight(1f)) }
                    repeat(ExchangeViewModel.MAX_FAVOURITES - s.favourites.size) { Spacer(Modifier.weight(1f)) }
                }
            } else {
                Text("Tap ☆ on up to 3 currencies to keep them at the top.", style = NummusType.label, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp))
            }

            GroupLabel("All currencies")
            SurfaceCard(Modifier.fillMaxWidth(), padding = 0) {
                Column(Modifier.padding(horizontal = 14.dp)) {
                    s.rows.forEachIndexed { i, row ->
                        if (i > 0) HorizontalDivider(color = c.outline.copy(alpha = 0.5f))
                        CurrencyRow(row, onStar = { viewModel.toggleFavourite(row.currency.code) })
                    }
                }
            }
        }
    }

    if (pickingHere) {
        CurrencyPickerDialog(
            selected = s.here.currency.code.takeIf { s.here.manual },
            title = "Where are you?",
            onPick = { pickingHere = false; viewModel.setHere(it.code) },
            onAutomatic = { pickingHere = false; viewModel.setHere(null) },
            onDismiss = { pickingHere = false },
        )
    }
    s.replacing?.let { new ->
        AlertDialog(
            onDismissRequest = viewModel::cancelReplace,
            title = { Text("Replace a favourite?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("You can keep 3. Which one should ${new.flag} ${new.code} replace?", style = NummusType.body, color = c.muted)
                    s.favourites.forEach { f ->
                        TextButton(onClick = { viewModel.replaceFavourite(f.currency.code) }) {
                            Text("${f.currency.flag} ${f.currency.name}")
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = viewModel::cancelReplace) { Text("Cancel") } },
        )
    }
}

/** Asks once to use approximate location, when the phone has no mobile network to tell the country. */
@Composable
private fun LocationOffer(onAnswered: () -> Unit) {
    val c = Nummus.colors
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onAnswered() }
    SurfaceCard(Modifier.fillMaxWidth(), padding = 16) {
        Text("Which country are you in?", style = NummusType.bodyStrong, color = c.ink)
        Text(
            "Your phone isn't on a mobile network, so The Nummus can't tell. Allow approximate location and it will use it only to find the country, on your phone. Or tap Change to pick it yourself.",
            style = NummusType.body, color = c.muted,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { ask.launch(android.Manifest.permission.ACCESS_COARSE_LOCATION) }) { Text("Allow approximate location") }
            TextButton(onClick = onAnswered) { Text("Not now") }
        }
    }
}

@Composable
private fun AmountCard(s: ExchangeUi, viewModel: ExchangeViewModel) {
    val c = Nummus.colors
    SurfaceCard(Modifier.fillMaxWidth(), padding = 18) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(s.amountLabel ?: "Amount", style = NummusType.label, color = c.muted, modifier = Modifier.weight(1f))
            if (s.amountLabel == null) {
                Text(
                    "Reset", style = NummusType.bodyStrong, color = c.primary,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = viewModel::reset).padding(6.dp),
                )
                Spacer(Modifier.width(6.dp))
            }
            CurrencyChip(s.amountCurrency, onPick = { viewModel.setAmountCurrency(it.code) })
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(s.amountCurrency.symbol, style = NummusType.amountLarge.copy(fontSize = 26.sp), color = c.muted)
            Spacer(Modifier.width(6.dp))
            Box(Modifier.weight(1f)) {
                BasicTextField(
                    value = s.amountText,
                    onValueChange = viewModel::type,
                    textStyle = NummusType.display.copy(fontSize = 34.sp, color = c.ink),
                    cursorBrush = SolidColor(c.primary),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Amount in ${s.amountCurrency.name}" },
                )
            }
        }
        Box(Modifier.fillMaxWidth().height(2.dp).background(c.primary))
        s.homeEquivalent?.let { Text(it, style = NummusType.body, color = c.muted, modifier = Modifier.padding(top = 6.dp)) }
    }
}

@Composable
private fun FavouriteCard(row: ExchangeRow, onStar: () -> Unit, modifier: Modifier = Modifier) {
    val c = Nummus.colors
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(c.primarySoft)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("${row.currency.flag} ${row.currency.code}", style = NummusType.bodyStrong, color = c.onPrimarySoft, modifier = Modifier.weight(1f))
            Icon(
                NummusIcons.StarFilled, "Remove from favourites", tint = c.gold,
                modifier = Modifier.size(18.dp).clip(RoundedCornerShape(9.dp)).clickable(role = Role.Button, onClick = onStar),
            )
        }
        Text(
            row.amountText ?: "—",
            style = NummusType.bodyStrong.copy(fontSize = if ((row.amountText?.length ?: 0) > 9) 14.sp else 17.sp),
            color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        row.rateText?.let { Text(it, style = NummusType.label.copy(fontSize = 11.sp), color = c.muted, maxLines = 2) }
    }
}

@Composable
private fun CurrencyRow(row: ExchangeRow, onStar: () -> Unit) {
    val c = Nummus.colors
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(row.currency.flag, style = NummusType.heading)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(row.currency.name, style = NummusType.bodyStrong, color = c.ink)
            Text(row.rateText ?: row.currency.country, style = NummusType.label, color = c.muted)
        }
        Text(row.amountText ?: "—", style = NummusType.bodyStrong, color = c.ink)
        Spacer(Modifier.width(10.dp))
        Icon(
            if (row.favourite) NummusIcons.StarFilled else NummusIcons.Star,
            if (row.favourite) "Remove from favourites" else "Add to favourites",
            tint = if (row.favourite) c.gold else c.muted,
            modifier = Modifier.size(22.dp).clip(RoundedCornerShape(11.dp)).clickable(role = Role.Button, onClick = onStar).padding(1.dp),
        )
    }
}
