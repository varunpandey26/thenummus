package com.thenummus.app.ui.lists

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.ui.components.NummusButton
import com.thenummus.app.ui.components.TitleHeader
import com.thenummus.app.ui.settings.GroupLabel
import com.thenummus.app.ui.settings.SettingsGroup
import com.thenummus.app.ui.settings.TextFieldDialog
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.NummusIcons
import com.thenummus.app.ui.theme.NummusType
import com.thenummus.app.ui.theme.StatusBarIcons
import com.thenummus.app.ui.theme.categoryColor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class ListKind { Categories, PaymentMethods }

data class ListItem(val id: String, val name: String, val archived: Boolean, val colorIndex: Int?, val isCard: Boolean)

@HiltViewModel
class ListEditorViewModel @Inject constructor(
    private val repository: FinanceRepository,
    savedState: SavedStateHandle,
) : ViewModel() {

    val kind: ListKind = ListKind.valueOf(savedState[KIND] ?: ListKind.Categories.name)

    val items: StateFlow<List<ListItem>?> = repository.state
        .map { s ->
            val p = (s as? FinanceState.Ready)?.data?.profile ?: return@map null
            when (kind) {
                ListKind.Categories -> p.categories.mapIndexed { i, c -> ListItem(c.id, c.name, c.archived, i, false) }
                ListKind.PaymentMethods -> p.paymentMethods.map { m -> ListItem(m.id, m.name, m.archived, null, m.isCreditCard) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    fun clearError() {
        _error.value = null
    }

    fun add(name: String, isCard: Boolean, onDone: () -> Unit) = change(onDone) { p ->
        val id = repository.newId()
        if (kind == ListKind.Categories) ProfileLists.addCategory(p, id, name) else ProfileLists.addMethod(p, id, name, isCard)
    }

    fun rename(id: String, name: String, onDone: () -> Unit) = change(onDone) { p ->
        if (kind == ListKind.Categories) ProfileLists.renameCategory(p, id, name) else ProfileLists.renameMethod(p, id, name)
    }

    fun archive(id: String, onDone: () -> Unit) = change(onDone) { p ->
        if (kind == ListKind.Categories) ProfileLists.archiveCategory(p, id) else ProfileLists.archiveMethod(p, id)
    }

    fun restore(id: String) = change({}) { p ->
        if (kind == ListKind.Categories) ProfileLists.restoreCategory(p, id) else ProfileLists.restoreMethod(p, id)
    }

    /** Checks the rule against the current profile first, so a broken rule never reaches the repository. */
    private fun change(onDone: () -> Unit, transform: (Profile) -> Profile) {
        val profile = (repository.state.value as? FinanceState.Ready)?.data?.profile ?: return
        try {
            transform(profile)
        } catch (e: ListRuleException) {
            _error.value = e.message
            return
        }
        viewModelScope.launch {
            runCatching { repository.updateProfile(transform) }
                .onSuccess { _error.value = null; onDone() }
                .onFailure { _error.value = it.message ?: "Couldn't save. Try again." }
        }
    }

    companion object {
        /** Navigation argument; matches the field in ListEditorRoute. */
        const val KIND = "kind"
    }
}

@Composable
fun ListEditorScreen(onBack: () -> Unit, viewModel: ListEditorViewModel = hiltViewModel()) {
    StatusBarIcons(lightIcons = true)
    val items by viewModel.items.collectAsStateWithLifecycle()
    val error by viewModel.error.collectAsStateWithLifecycle()
    val list = items ?: return
    val c = Nummus.colors
    val isCategories = viewModel.kind == ListKind.Categories
    val noun = if (isCategories) "category" else "payment method"

    var adding by rememberSaveable { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    val active = list.filterNot { it.archived }
    val removed = list.filter { it.archived }

    Column(Modifier.fillMaxSize()) {
        TitleHeader(if (isCategories) "Categories" else "Payment methods", onBack = onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                if (isCategories) "What you spend on. Colours follow the order here and match Home." else
                    "How you pay. Credit cards are tracked on the Card dashboard, apart from your salary %.",
                style = NummusType.chip, color = c.muted, modifier = Modifier.padding(horizontal = 4.dp),
            )
            SettingsGroup(active.map { item -> { ItemRow(item, onClick = { viewModel.clearError(); editingId = item.id }) } })
            if (error != null && editingId == null && !adding) {
                Text(error!!, style = NummusType.body, color = c.debtText, modifier = Modifier.padding(horizontal = 4.dp))
            }
            if (removed.isNotEmpty()) {
                GroupLabel("Removed")
                SettingsGroup(removed.map { item -> { ItemRow(item, restore = { viewModel.restore(item.id) }) } })
            }
        }
        NummusButton(
            "Add a $noun", onClick = { viewModel.clearError(); adding = true }, icon = NummusIcons.Plus,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp),
        )
    }

    if (adding) {
        var isCard by rememberSaveable { mutableStateOf(false) }
        TextFieldDialog(
            title = "New $noun",
            initial = "",
            confirmLabel = "Add",
            error = error,
            onConfirm = { viewModel.add(it, isCard) { adding = false } },
            onDismiss = { adding = false; viewModel.clearError() },
        ) {
            if (!isCategories) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("It's a credit card", style = NummusType.bodyStrong, color = c.ink, modifier = Modifier.weight(1f))
                    Switch(
                        checked = isCard, onCheckedChange = { isCard = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = c.primary, checkedThumbColor = Color.White),
                    )
                }
                Text("This can't be changed later.", style = NummusType.label, color = c.muted)
            }
        }
    }

    editingId?.let { id ->
        val item = list.firstOrNull { it.id == id } ?: return@let
        TextFieldDialog(
            title = "Rename $noun",
            initial = item.name,
            error = error,
            onConfirm = { viewModel.rename(id, it) { editingId = null } },
            onDismiss = { editingId = null; viewModel.clearError() },
        ) {
            Text(
                "Remove $noun",
                style = NummusType.bodyStrong, color = c.debtText,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { viewModel.archive(id) { editingId = null } }
                    .padding(vertical = 8.dp),
            )
            Text("Past entries keep this name. You can bring it back later.", style = NummusType.label, color = c.muted)
        }
    }
}

@Composable
private fun ItemRow(item: ListItem, onClick: (() -> Unit)? = null, restore: (() -> Unit)? = null) {
    val c = Nummus.colors
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when {
            item.colorIndex != null ->
                Box(Modifier.size(12.dp).clip(CircleShape).background(if (item.archived) c.outline else categoryColor(item.colorIndex)))
            item.isCard -> Icon(NummusIcons.Card, null, tint = c.muted, modifier = Modifier.size(18.dp))
            else -> Icon(NummusIcons.Transfer, null, tint = c.muted, modifier = Modifier.size(18.dp))
        }
        Text(
            item.name, style = NummusType.bodyStrong.copy(fontWeight = FontWeight.SemiBold),
            color = if (item.archived) c.muted else c.ink, modifier = Modifier.weight(1f),
        )
        if (item.isCard && !item.archived) Text("Credit card", style = NummusType.label, color = c.muted)
        if (restore != null) {
            Text(
                "Restore", style = NummusType.chip.copy(fontWeight = FontWeight.Bold), color = c.primary,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = restore).padding(8.dp),
            )
        } else {
            Icon(NummusIcons.Chevron, null, tint = c.muted, modifier = Modifier.size(18.dp))
        }
    }
}
