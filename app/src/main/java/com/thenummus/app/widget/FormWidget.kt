package com.thenummus.app.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.RowScope
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.thenummus.app.MainActivity
import com.thenummus.app.QuickAddActivity
import com.thenummus.app.R
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.ui.theme.categoryColor
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import java.time.LocalDate

/**
 * The full add-entry form on a home-screen page. Widgets can't hold a text box, so the amount is
 * typed on a keypad of widget buttons; every tap is stored in the widget's own state and redrawn.
 * It only adds entries and never shows a balance or anything already saved.
 */
class FormWidget : GlanceAppWidget() {

    override val stateDefinition = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val deps = widgetDeps(context)
        deps.finance().loadIfNeeded()
        val widgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent {
            val finance by deps.finance().state.collectAsState()
            val data = (finance as? FinanceState.Ready)?.data
            if (data == null) {
                NotReady(context, finance is FinanceState.Loading)
            } else {
                val prefs = currentState<Preferences>()
                val form = WidgetForm.resolve(prefs.input(), data, LocalDate.now(deps.clock()))
                Form(context, form, prefs[MESSAGE], prefs[MESSAGE_OK] == true, widgetId)
            }
        }
    }

    companion object {
        internal val TYPE = stringPreferencesKey("type")
        internal val AMOUNT = stringPreferencesKey("amount")
        internal val METHOD = stringPreferencesKey("method")
        internal val CATEGORY = stringPreferencesKey("category")
        internal val MESSAGE = stringPreferencesKey("message")
        internal val MESSAGE_OK = booleanPreferencesKey("messageOk")

        internal fun Preferences.input() = WidgetInput(
            type = this[TYPE]?.let { name -> EntryType.entries.firstOrNull { it.name == name } } ?: EntryType.EXPENSE,
            amountText = this[AMOUNT].orEmpty(),
            paymentMethodId = this[METHOD],
            categoryId = this[CATEGORY],
        )

        /** After a save from the Quick add sheet the widget's More opened: back to ₹0. */
        suspend fun reset(context: Context, appWidgetId: Int) {
            val id = runCatching { GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId) }.getOrNull() ?: return
            updateAppWidgetState(context, id) { it.remove(AMOUNT); it.remove(CATEGORY); it.remove(MESSAGE) }
            FormWidget().update(context, id)
        }

        /** Redraws every placed form widget, e.g. after categories or methods change in the app. */
        suspend fun refreshAll(context: Context) = FormWidget().updateAll(context)
    }
}

class FormWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = FormWidget()
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetDeps {
    fun finance(): FinanceRepository
    fun clock(): Clock
}

internal fun widgetDeps(context: Context): WidgetDeps =
    EntryPointAccessors.fromApplication(context.applicationContext, WidgetDeps::class.java)

// Colours: the app's light and dark palettes; widgets follow the phone's dark mode.
private object W {
    val background = ColorProvider(day = Color(0xFFF5F4FA), night = Color(0xFF100E1F))
    val surface = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF1B1830))
    val ink = ColorProvider(day = Color(0xFF17142E), night = Color(0xFFF1EFFF))
    val muted = ColorProvider(day = Color(0xFF5D5880), night = Color(0xFFA6A1C8))
    val primary = ColorProvider(day = Color(0xFF3B2BD9), night = Color(0xFF8B7FFF))
    val onPrimary = ColorProvider(day = Color.White, night = Color(0xFF100E1F))
    val primarySoft = ColorProvider(day = Color(0xFFE8E5FF), night = Color(0xFF2B2560))
    val onPrimarySoft = ColorProvider(day = Color(0xFF2A1EA8), night = Color(0xFFD6D1FF))
    val gold = ColorProvider(Color(0xFFFFC93C))
    val onGold = ColorProvider(Color(0xFF17142E))
    val error = ColorProvider(day = Color(0xFF7A2C0B), night = Color(0xFFFF9F7A))
    val ok = ColorProvider(day = Color(0xFF0B4F47), night = Color(0xFF5EDBC6))
}

private val typeLabels = listOf(
    EntryType.EXPENSE to "Expense",
    EntryType.INCOME to "Income",
    EntryType.REFUND to "Refund",
    EntryType.CARD_BILL_PAYMENT to "Card bill",
)

@Composable
private fun NotReady(context: Context, loading: Boolean) {
    val open = actionStartActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    Box(
        GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(W.background).padding(20.dp).clickable(open),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (loading) "Loading…" else "Open thenummus to set it up, then add entries from here.",
            style = TextStyle(color = W.muted, fontSize = 14.sp, textAlign = TextAlign.Center),
        )
    }
}

@Composable
private fun Form(context: Context, w: WidgetForm, message: String?, messageOk: Boolean, widgetId: Int) {
    val f = w.form
    Column(GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(W.background).padding(12.dp)) {
        // Type
        Row(GlanceModifier.fillMaxWidth().cornerRadius(14.dp).background(W.primarySoft).padding(3.dp)) {
            typeLabels.forEach { (type, label) ->
                val on = f.type == type
                Box(
                    GlanceModifier.defaultWeight().height(34.dp).cornerRadius(11.dp)
                        .background(if (on) W.surface else W.primarySoft)
                        .clickable(run(TypeAction::class.java, TypeAction.TYPE to type.name)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(label, maxLines = 1, style = TextStyle(color = if (on) W.ink else W.onPrimarySoft, fontSize = 13.sp, fontWeight = FontWeight.Bold))
                }
            }
        }

        // Amount, and what happened last
        Column(GlanceModifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                Keypad.display(f.amountText), maxLines = 1,
                style = TextStyle(color = if (f.amountText.isEmpty()) W.muted else W.ink, fontSize = 40.sp, fontWeight = FontWeight.Bold),
            )
            Text(
                message ?: " ", maxLines = 1,
                style = TextStyle(color = if (messageOk) W.ok else W.error, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            )
        }

        // Chips
        Column(GlanceModifier.fillMaxWidth()) {
            if (f.needsPaymentMethod) {
                Label(if (f.type == EntryType.CARD_BILL_PAYMENT) "Paid the bill from" else "How did you pay?")
                w.methods.chunked(3).forEach { row ->
                    ChipRow(row.size) {
                        row.forEach { m -> Chip(m.name, f.paymentMethodId == m.id, null, run(MethodAction::class.java, MethodAction.ID to m.id)) }
                    }
                }
            }
            if (f.needsCategory) {
                Label(if (f.type == EntryType.REFUND) "Refund for" else "What was it for?")
                w.categories.chunked(3).forEach { row ->
                    ChipRow(row.size) {
                        row.forEach { cat ->
                            Chip(cat.name, f.categoryId == cat.id, categoryColor(w.categoryColors[cat.id] ?: -1), run(CategoryAction::class.java, CategoryAction.ID to cat.id))
                        }
                    }
                }
            }
        }

        // Keypad: takes the rest of the page
        Column(GlanceModifier.fillMaxWidth().defaultWeight().padding(top = 8.dp)) {
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(Keypad.POINT, "0", Keypad.DELETE)).forEach { keys ->
                Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                    keys.forEachIndexed { i, key ->
                        if (i > 0) Spacer(GlanceModifier.width(6.dp))
                        Key(key)
                    }
                }
            }
        }

        // More and Save
        Row(GlanceModifier.fillMaxWidth().padding(top = 8.dp)) {
            val more = actionStartActivity(
                QuickAddActivity.intent(context, f.type, f.amountText, f.paymentMethodId, f.categoryId, widgetId),
            )
            Box(
                GlanceModifier.defaultWeight().height(52.dp).cornerRadius(16.dp).background(W.surface).clickable(more),
                contentAlignment = Alignment.Center,
            ) {
                Text("More", style = TextStyle(color = W.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold))
            }
            Spacer(GlanceModifier.width(8.dp))
            Box(
                GlanceModifier.defaultWeight().height(52.dp).cornerRadius(16.dp).background(W.gold)
                    .clickable(actionRunCallback<SaveAction>()),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    f.amount?.let { "Save ${it.formatRupees()}" } ?: "Save", maxLines = 1,
                    style = TextStyle(color = W.onGold, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                )
            }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, style = TextStyle(color = W.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold), modifier = GlanceModifier.padding(top = 6.dp, bottom = 4.dp))
}

/** Three chips a row; a short last row is padded so its chips stay the same width. */
@Composable
private fun ChipRow(count: Int, content: @Composable RowScope.() -> Unit) {
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
        content()
        repeat(3 - count) { Spacer(GlanceModifier.defaultWeight()) }
    }
}

@Composable
private fun RowScope.Chip(label: String, selected: Boolean, dot: Color?, onClick: Action) {
    Row(
        GlanceModifier.defaultWeight().height(36.dp).padding(end = 6.dp).clickable(onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            GlanceModifier.fillMaxSize().cornerRadius(12.dp).background(if (selected) W.primary else W.surface).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (dot != null) {
                Box(GlanceModifier.size(8.dp).cornerRadius(4.dp).background(dot)) {}
                Spacer(GlanceModifier.width(5.dp))
            }
            Text(label, maxLines = 1, style = TextStyle(color = if (selected) W.onPrimary else W.ink, fontSize = 12.sp, fontWeight = FontWeight.Medium))
        }
    }
}

@Composable
private fun RowScope.Key(key: String) {
    Box(
        GlanceModifier.defaultWeight().fillMaxHeight().padding(vertical = 3.dp).clickable(run(KeyAction::class.java, KeyAction.KEY to key)),
        contentAlignment = Alignment.Center,
    ) {
        Box(GlanceModifier.fillMaxSize().cornerRadius(14.dp).background(W.surface), contentAlignment = Alignment.Center) {
            if (key == Keypad.DELETE) {
                Image(ImageProvider(R.drawable.ic_widget_backspace), contentDescription = "Delete", colorFilter = androidx.glance.ColorFilter.tint(W.ink), modifier = GlanceModifier.size(22.dp))
            } else {
                Text(key, style = TextStyle(color = W.ink, fontSize = 22.sp, fontWeight = FontWeight.Bold))
            }
        }
    }
}

private fun <T : ActionCallback> run(callback: Class<T>, param: ActionParameters.Pair<String>): Action =
    actionRunCallback(callback, actionParametersOf(param))

// Taps. Each changes the widget's stored state and redraws it; any message from the last save goes.

private suspend fun change(context: Context, id: GlanceId, edit: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
    updateAppWidgetState(context, id) { it.remove(FormWidget.MESSAGE); edit(it) }
    FormWidget().update(context, id)
}

class KeyAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val key = parameters[KEY] ?: return
        change(context, glanceId) { it[FormWidget.AMOUNT] = Keypad.press(it[FormWidget.AMOUNT].orEmpty(), key) }
    }
    companion object { val KEY = ActionParameters.Key<String>("key") }
}

class TypeAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val type = parameters[TYPE] ?: return
        // The method and category are checked against the new type when the widget is drawn.
        change(context, glanceId) { it[FormWidget.TYPE] = type }
    }
    companion object { val TYPE = ActionParameters.Key<String>("type") }
}

class MethodAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ID] ?: return
        change(context, glanceId) { it[FormWidget.METHOD] = id }
    }
    companion object { val ID = ActionParameters.Key<String>("id") }
}

class CategoryAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ID] ?: return
        change(context, glanceId) { it[FormWidget.CATEGORY] = id }
    }
    companion object { val ID = ActionParameters.Key<String>("id") }
}

class SaveAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val deps = widgetDeps(context)
        val finance = deps.finance()
        finance.loadIfNeeded()
        val data = (finance.state.value as? FinanceState.Ready)?.data ?: return
        val prefs = getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
        with(FormWidget) {
            val w = WidgetForm.resolve(prefs.input(), data, LocalDate.now(deps.clock()))
            val f = w.form
            val amount = f.amount
            val problem = w.missing ?: runCatching {
                finance.addEntry(
                    f.type, amount!!, f.date,
                    categoryId = if (f.needsCategory) f.categoryId else null,
                    paymentMethodId = if (f.needsPaymentMethod) f.paymentMethodId else null,
                )
            }.exceptionOrNull()?.let { it.message ?: "Couldn't save. Try again." }
            updateAppWidgetState(context, glanceId) {
                if (problem == null) {
                    // Saved: back to ₹0, keeping the type and method for the next one.
                    it.remove(AMOUNT)
                    it.remove(CATEGORY)
                    it[MESSAGE] = "${amount!!.formatRupees()} added"
                    it[MESSAGE_OK] = true
                } else {
                    it[MESSAGE] = problem
                    it[MESSAGE_OK] = false
                }
            }
        }
        FormWidget().update(context, glanceId)
    }
}
