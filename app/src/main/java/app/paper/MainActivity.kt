package app.paper

import android.content.Intent
import android.os.Bundle
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import app.paper.core.theme.PaperTheme
import app.paper.navigation.PaperNav
import app.paper.notes.HomeViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class MainActivity : FragmentActivity() {
    private fun handleLaunch(i: Intent?) {
        if (i?.action == "app.paper.LAUNCH") {
            (application as PaperApp).launch.value = LaunchRequest(i.getStringExtra("act") ?: "DASH", i.getStringExtra("noteId"))
            i.action = null
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleLaunch(intent) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as PaperApp
        val vm = ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST") override fun <T : ViewModel> create(c: Class<T>) = HomeViewModel(app.notes, app.db) as T
        })[HomeViewModel::class.java]
        if (savedInstanceState == null) handleLaunch(intent)
        // housekeeping: empty the trash after 30 days and re-arm reminders
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch { runCatching { app.notes.purgeOldTrash(); app.reminders() } }
        val initial = runBlocking { app.themeRepo.flow.first() } // avoids a flash of the default theme
        setContent {
            val settings by app.themeRepo.flow.collectAsState(initial)
            val scope = rememberCoroutineScope()
            PaperTheme(settings) {
                val bgc = androidx.compose.material3.MaterialTheme.colorScheme.background
                LaunchedEffect(bgc) { window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(bgc.toArgb())) }
                CrashDialog()
                PaperNav(vm, settings) { scope.launch { app.themeRepo.save(it) } }
            }
        }
    }
}
