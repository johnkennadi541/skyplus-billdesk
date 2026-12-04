package com.skyplus.billdesk

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.skyplus.billdesk.auth.LandingProfile
import com.skyplus.billdesk.data.db.AppDatabase
import com.skyplus.billdesk.data.db.DatabasePassphraseProvider
import com.skyplus.billdesk.ui.billing.BillingScreen
import com.skyplus.billdesk.ui.billing.BillingViewModel
import com.skyplus.billdesk.ui.history.BillHistoryScreen
import com.skyplus.billdesk.ui.history.BillHistoryViewModel
import com.skyplus.billdesk.printing.BluetoothPrinter
import com.skyplus.billdesk.ui.inventory.InventoryScreen
import com.skyplus.billdesk.ui.khata.KhataScreen
import com.skyplus.billdesk.ui.khata.KhataViewModel
import com.skyplus.billdesk.ui.reports.ReportsScreen
import com.skyplus.billdesk.ui.menu.MenuScreen
import com.skyplus.billdesk.ui.menu.MenuViewModel
import com.skyplus.billdesk.ui.settings.SettingsScreen
import com.skyplus.billdesk.ui.settings.SettingsViewModel
import com.skyplus.billdesk.ui.reports.ReportsViewModel
import com.skyplus.billdesk.ui.inventory.InventoryViewModel
import com.skyplus.billdesk.ui.login.LoginRoute
import com.skyplus.billdesk.ui.theme.SkyPlusBillDeskTheme
import com.skyplus.billdesk.ui.theme.SkyPlusTabBar
import com.skyplus.billdesk.ui.theme.SkyPlusWordmark
import com.skyplus.billdesk.ui.theme.TillTab

/**
 * Entry point.
 *
 * The screens are wired to a placeholder session: the PIN check and the Supabase
 * email sign-in arrive with the session store. Until then the placeholder says so
 * plainly instead of pretending to work.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            SkyPlusBillDeskTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppEntry()
                }
            }
        }
    }
}

@Composable
private fun AppEntry() {
    var unlocked by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    if (unlocked) {
        val context = LocalContext.current
        val database = remember {
            AppDatabase.build(context, DatabasePassphraseProvider(context).passphrase())
        }
        var tab by remember { mutableStateOf(0) }
        val billingViewModel: BillingViewModel =
            viewModel(factory = BillingViewModel.factory(database))
        val inventoryViewModel: InventoryViewModel =
            viewModel(factory = InventoryViewModel.factory(database))
        val historyViewModel: BillHistoryViewModel =
            viewModel(factory = BillHistoryViewModel.factory(database, BluetoothPrinter(context)))
        val reportsViewModel: ReportsViewModel =
            viewModel(factory = ReportsViewModel.factory(database))
        val khataViewModel: KhataViewModel =
            viewModel(factory = KhataViewModel.factory(database))
        val settingsViewModel: SettingsViewModel =
            viewModel(factory = SettingsViewModel.factory(database))
        var showSettings by remember { mutableStateOf(false) }
        var showMenu by remember { mutableStateOf(false) }
        val menuViewModel: MenuViewModel =
            viewModel(factory = MenuViewModel.factory(database))

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, top = 10.dp, end = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SkyPlusWordmark(compact = true)
                OutlinedButton(onClick = { showSettings = true }) { Text("Shop") }
            }
            Box(modifier = Modifier.weight(1f)) {
                if (showSettings) {
                    SettingsScreen(viewModel = settingsViewModel, onClose = { showSettings = false })
                } else if (showMenu) {
                    MenuScreen(viewModel = menuViewModel, onClose = { showMenu = false })
                } else when (tab) {
                    0 ->
                      BillingScreen(
                        viewModel = billingViewModel,
                        onSignOut = { unlocked = false },
                        onOpenMenu = { showMenu = true },
                      )
                    1 -> InventoryScreen(viewModel = inventoryViewModel)
                    2 -> BillHistoryScreen(viewModel = historyViewModel)
                    3 -> ReportsScreen(viewModel = reportsViewModel)
                    else -> KhataScreen(viewModel = khataViewModel)
                }
            }
            SkyPlusTabBar(
                tabs = listOf(TillTab("Till"), TillTab("Stock"), TillTab("Bills"), TillTab("Reports"), TillTab("Khata")),
                selectedIndex = tab,
                onSelect = { index -> tab = index },
            )
        }
        return
    }

    LoginRoute(
        role = LandingProfile.DEFAULT,
        onPinSubmit = { pin ->
            error = if (pin.isEmpty()) {
                "PIN entry is not connected yet."
            } else {
                "PIN check is not connected yet - it arrives with the session store."
            }
        },
        onEmailSubmit = { _, _ ->
            error = "Supabase sign-in is not connected yet - it needs the project URL and key."
        },
        onForgotPassword = {
            error = "Password reset needs the Supabase project too."
        },
        errorText = error
    )
}
