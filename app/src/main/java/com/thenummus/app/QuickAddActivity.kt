package com.thenummus.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.device.DeviceSettings
import com.thenummus.app.data.json.Appearance
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.ui.entry.AddEntryScreen
import com.thenummus.app.ui.entry.AddEntryViewModel
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.ui.theme.Nummus
import com.thenummus.app.ui.theme.ThenummusTheme
import com.thenummus.app.widget.FormWidget
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The add-entry form as a sheet over the home screen, opened from the widgets. It doesn't open the
 * app and doesn't ask for the app lock: it only adds an entry and shows nothing already saved.
 */
@AndroidEntryPoint
class QuickAddActivity : ComponentActivity() {

    @Inject lateinit var deviceSettings: DeviceSettings
    @Inject lateinit var repository: FinanceRepository

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widgetId = intent.getIntExtra(EXTRA_WIDGET_ID, 0)

        setContent {
            val device by deviceSettings.state.collectAsStateWithLifecycle()
            val finance by repository.state.collectAsStateWithLifecycle()
            // Not set up yet (or the data can't be read): the app itself explains what to do.
            LaunchedEffect(finance) {
                if (finance is FinanceState.NeedsSetup || finance is FinanceState.Failed) openApp()
            }
            ThenummusTheme(darkTheme = Appearance.isDark(device.appearance, isSystemInDarkTheme())) {
                val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
                val scope = rememberCoroutineScope()
                val close: () -> Unit = { scope.launch { sheetState.hide() }.invokeOnCompletion { finish() } }
                ModalBottomSheet(
                    onDismissRequest = ::finish,
                    sheetState = sheetState,
                    containerColor = Nummus.colors.background,
                ) {
                    AddEntryScreen(
                        onDone = close,
                        sheet = true,
                        onSaved = { amount ->
                            Toast.makeText(this@QuickAddActivity, "${amount.formatRupees()} added", Toast.LENGTH_SHORT).show()
                            // Saved from the full-page widget's More: start that widget afresh.
                            if (widgetId != 0) lifecycleScope.launch { FormWidget.reset(applicationContext, widgetId) }
                        },
                    )
                }
            }
        }
    }

    private fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        finish()
    }

    companion object {
        private const val EXTRA_WIDGET_ID = "widgetId"

        /** Opens the sheet, optionally carrying over what the full-page widget had filled in. */
        fun intent(
            context: Context,
            type: EntryType? = null,
            amountText: String? = null,
            paymentMethodId: String? = null,
            categoryId: String? = null,
            widgetId: Int = 0,
        ): Intent = Intent(context, QuickAddActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .apply {
                type?.let { putExtra(AddEntryViewModel.PREFILL_TYPE, it.name) }
                amountText?.takeIf { it.isNotEmpty() }?.let { putExtra(AddEntryViewModel.PREFILL_AMOUNT, it) }
                paymentMethodId?.let { putExtra(AddEntryViewModel.PREFILL_METHOD, it) }
                categoryId?.let { putExtra(AddEntryViewModel.PREFILL_CATEGORY, it) }
                if (widgetId != 0) putExtra(EXTRA_WIDGET_ID, widgetId)
            }
    }
}
