package nl.constantdynamics.wisk

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import nl.constantdynamics.wisk.data.Backup
import nl.constantdynamics.wisk.data.Settings
import nl.constantdynamics.wisk.ui.Outside
import nl.constantdynamics.wisk.ui.Wisk
import nl.constantdynamics.wisk.ui.WiskTheme
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as WiskApp
        setContent {
            val settings by app.settings.flow.collectAsStateWithLifecycle(Settings())
            val state by app.store.state.collectAsStateWithLifecycle()
            var message by remember { mutableStateOf<String?>(null) }
            val scope = rememberCoroutineScope()

            val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                if (uri != null) scope.launch {
                    message = try {
                        val text = app.store.export()
                        withContext(Dispatchers.IO) { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) } }
                        "De back-up is gemaakt."
                    } catch (e: Exception) {
                        "De back-up kon niet worden opgeslagen."
                    }
                }
            }
            val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) scope.launch {
                    message = try {
                        val text = withContext(Dispatchers.IO) { contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) } }
                        val n = app.store.import(text)
                        if (n == 0) "Alles uit deze back-up stond er al." else "De back-up is teruggezet."
                    } catch (e: Backup.Unreadable) {
                        e.message
                    } catch (e: Exception) {
                        "Dit bestand kon niet worden gelezen."
                    }
                }
            }
            val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
                if (!ok) message = "Wisk mag geen meldingen geven. Zet dat aan bij de instellingen van je telefoon."
            }

            WiskTheme(settings) {
                Wisk(
                    app.store, state, settings,
                    Outside(
                        version = BuildConfig.VERSION_NAME,
                        change = { f -> scope.launch { app.settings.update(f) } },
                        reminder = { minutes ->
                            scope.launch { app.settings.update { it.copy(reminder = minutes) } }
                            Reminder.set(this, minutes)
                            if (minutes != null && !Reminder.allowed(this) && Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        },
                        export = { export.launch("wisk-back-up-${LocalDate.now()}.json") },
                        import = { import.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                        message = message, clearMessage = { message = null },
                    ),
                )
            }
        }
    }

    /** What happened on Tep in the meantime. */
    override fun onStart() {
        super.onStart()
        val store = (application as WiskApp).store
        store.returned()
        lifecycleScope.launch { store.sync() }
    }
}
