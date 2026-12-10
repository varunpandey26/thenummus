package com.thenummus.app.ui.welcome

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thenummus.app.ui.components.CoinMeter
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import kotlinx.coroutines.launch

private enum class Art { METER, SHIELD, CALENDAR, PLUS }

private data class Slide(val art: Art, val title: String, val text: String)

/** IDEA 4.13. Keep these true of the app as built. */
private val slides = listOf(
    Slide(
        Art.METER, "Your salary, as a full tank",
        "Every payday starts at 100%. Spend through the cycle and always see what's left. What you save carries over to Savings; overspending is tracked honestly as Debt.",
    ),
    Slide(
        Art.SHIELD, "Private by design",
        "Your data stays on your phone and in your own Google Drive. We never read your SMS, emails or notifications, never ask for bank logins, and show no ads. We run no servers of our own.",
    ),
    Slide(
        Art.CALENDAR, "Nothing catches you off guard",
        "Credit card spends count when you spend. Rent, insurance, renewals and services remind you before they're due. A short daily coach note shows where money slips away.",
    ),
    Slide(
        Art.PLUS, "Log it in seconds, anywhere",
        "Add a spend from your home screen with the widgets, even offline. Travelling? See what's left in the local currency and log spends in it.",
    ),
)

/** The once-per-phone tour before Home. [onDone] is called by Skip and by Go to Home. */
@Composable
fun WelcomeScreen(onDone: () -> Unit) {
    StatusBarIcons(lightIcons = Nummus.colors.isDark)
    val c = Nummus.colors
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == slides.lastIndex

    BackHandler(enabled = pager.currentPage > 0) {
        scope.launch { pager.animateScrollToPage(pager.currentPage - 1) }
    }

    Column(
        Modifier.fillMaxSize().background(c.background).statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            if (!last) TextButton(onClick = onDone) { Text("Skip", style = NummusType.bodyStrong, color = c.muted) }
        }

        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { page ->
            val s = slides[page]
            Column(
                Modifier.fillMaxSize().padding(horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                SlideArt(s.art)
                Spacer(Modifier.height(36.dp))
                Text(s.title, style = NummusType.heading.copy(fontSize = 28.sp), color = c.ink, textAlign = TextAlign.Center)
                Spacer(Modifier.height(14.dp))
                Text(s.text, style = NummusType.body.copy(fontSize = 16.sp, lineHeight = 24.sp), color = c.muted, textAlign = TextAlign.Center)
            }
        }

        Row(
            Modifier.fillMaxWidth().padding(vertical = 20.dp)
                .semantics { contentDescription = "Slide ${pager.currentPage + 1} of ${slides.size}" },
            horizontalArrangement = Arrangement.Center,
        ) {
            repeat(slides.size) { i ->
                val on = i == pager.currentPage
                Box(
                    Modifier.padding(horizontal = 4.dp).height(8.dp).width(if (on) 24.dp else 8.dp)
                        .clip(RoundedCornerShape(4.dp)).background(if (on) c.primary else c.outline),
                )
            }
        }

        NummusButton(
            if (last) "Go to Home" else "Next",
            onClick = { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SlideArt(art: Art) {
    val c = Nummus.colors
    val (disc, inner) = when (art) {
        Art.METER -> c.primarySoft to Color.Transparent
        Art.SHIELD -> c.savingsBg to c.savingsText
        Art.CALENDAR -> c.goldSoft to c.primary
        Art.PLUS -> c.primarySoft to c.gold
    }
    Box(Modifier.size(220.dp).clip(CircleShape).background(disc), contentAlignment = Alignment.Center) {
        when (art) {
            Art.METER -> CoinMeter(1.0, size = 150.dp)
            Art.PLUS -> Box(Modifier.size(120.dp).clip(CircleShape).background(inner), contentAlignment = Alignment.Center) {
                Icon(NummusIcons.Plus, null, tint = c.onGold, modifier = Modifier.size(60.dp))
            }
            Art.SHIELD -> Icon(NummusIcons.Shield, null, tint = inner, modifier = Modifier.size(110.dp))
            Art.CALENDAR -> Icon(NummusIcons.Calendar, null, tint = inner, modifier = Modifier.size(104.dp))
        }
    }
}
