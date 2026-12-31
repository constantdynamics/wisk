package nl.constantdynamics.wisk.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import nl.constantdynamics.wisk.R
import nl.constantdynamics.wisk.data.Look
import nl.constantdynamics.wisk.data.Settings
import nl.constantdynamics.wisk.data.TepState
import nl.constantdynamics.wisk.data.WiskState
import nl.constantdynamics.wisk.kern.Pick

class SettingsActions(
    val editProfile: () -> Unit = {},
    val profiles: () -> Unit = {},
    val quizEvery: (Int) -> Unit = {},
    val change: ((Settings) -> Settings) -> Unit = {},
    val reminder: (Int?) -> Unit = {},
    val tep: () -> Unit = {},
    val export: () -> Unit = {},
    val import: () -> Unit = {},
    val about: () -> Unit = {},
)

fun clock(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(state: WiskState, settings: Settings, version: String, back: () -> Unit, act: SettingsActions) {
    var ask by rememberSaveable { mutableStateOf<String?>(null) }
    val profile = state.active ?: return
    Page("Instellingen", back) {
        Group("Profiel") {
            Item(profile.name, "Naam, leeftijd en onderwerpen", leading = { Initial(profile.name, 40.dp) }, onClick = act.editProfile)
            Item("Wisselen of iemand toevoegen", icon = R.drawable.ic_users, onClick = act.profiles)
        }
        Group("Lezen") {
            Item("Quiz", if (profile.reader.quizEvery == 0) "Alleen als je erom vraagt" else "Na elke ${profile.reader.quizEvery} feitjes", R.drawable.ic_quiz, { ask = "quiz" })
            Item("Herinnering", settings.reminder?.let { "Elke dag om ${clock(it)}, als je nog niets las" } ?: "Uit", R.drawable.ic_bell, { ask = "tijd" })
        }
        Group("Weergave") {
            Item("Licht of donker", settings.look.label, R.drawable.ic_palette, { ask = "look" })
            if (Build.VERSION.SDK_INT >= 31) Toggle("Kleuren van je telefoon", "Voor alles om de feitjes heen", settings.phoneColors) { on -> act.change { it.copy(phoneColors = on) } }
        }
        Group("Tep") {
            Item("Delen met Tep", tepLine(state.tep, profile.name), R.drawable.ic_tablet, act.tep)
        }
        Group("Back-up") {
            Item("Back-up maken", "Alle profielen en alles wat ze deden, in één bestand", R.drawable.ic_export, act.export)
            Item("Back-up terugzetten", "Vult aan wat hier al staat", R.drawable.ic_import, act.import)
        }
        Group("Over") { Item("Over Wisk", "Versie $version", R.drawable.ic_info, act.about) }
    }
    when (ask) {
        "quiz" -> Choose("Quiz", listOf(25, 50, 100, 200, 0), profile.reader.quizEvery, { if (it == 0) "Alleen als ik erom vraag" else "Na elke $it feitjes" }, { ask = null }) { act.quizEvery(it) }
        "look" -> Choose("Licht of donker", Look.entries, settings.look, Look::label, { ask = null }) { l -> act.change { it.copy(look = l) } }
        "tijd" -> {
            val time = rememberTimePickerState((settings.reminder ?: 1170) / 60, (settings.reminder ?: 1170) % 60, true)
            AlertDialog(
                { ask = null }, { TextButton({ act.reminder(time.hour * 60 + time.minute); ask = null }) { Text("Zet aan") } },
                dismissButton = { TextButton({ act.reminder(null); ask = null }) { Text(if (settings.reminder == null) "Annuleren" else "Zet uit") } },
                title = { Text("Elke dag een herinnering") }, text = { TimePicker(time) },
            )
        }
    }
}

private fun tepLine(t: TepState, name: String) = when {
    !t.paired -> "Lees op je tablet verder als $name"
    t.error != null -> t.error
    !t.joined -> "Wacht tot Tep de code scant"
    else -> "Gekoppeld"
}

@Composable
private fun Toggle(title: String, detail: String, on: Boolean, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = change).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(on, null)
    }
}

@Composable
private fun <T> Choose(title: String, options: List<T>, now: T, label: (T) -> String, close: () -> Unit, choose: (T) -> Unit) = AlertDialog(
    close, { TextButton(close) { Text("Annuleren") } }, title = { Text(title) },
    text = {
        Column(Modifier.selectableGroup()) {
            options.forEach { o ->
                Row(Modifier.fillMaxWidth().selectable(o == now, role = Role.RadioButton) { choose(o); close() }.heightIn(min = 52.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    RadioButton(o == now, null)
                    Text(label(o), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    },
)

@Composable
fun Confirm(title: String, text: String, yes: String, close: () -> Unit, act: () -> Unit) = AlertDialog(
    close, { TextButton({ close(); act() }) { Text(yes) } }, dismissButton = { TextButton(close) { Text("Annuleren") } }, title = { Text(title) }, text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
)

// ---- Tep ----------------------------------------------------------------------------------------

/** Sharing one profile with Tep. The code contains the key, so it only shows after a tap, for two minutes. */
@Composable
fun TepScreen(state: WiskState, back: () -> Unit, code: suspend () -> String, unpair: () -> Unit) {
    var show by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var ask by rememberSaveable { mutableStateOf(false) }
    val name = state.active?.name.orEmpty()
    LaunchedEffect(show) {
        if (show == 0) return@LaunchedEffect
        failed = false
        text = runCatching { code() }.getOrNull()
        failed = text == null
        delay(120_000)
        text = null
    }
    // Tep scanned it: nobody else has to.
    LaunchedEffect(state.tep.joined) { if (state.tep.joined) text = null }
    if (text != null) Secret()
    Page("Delen met Tep", back) {
        if (state.tep.joined) {
            Text("Tep leest mee als $name.", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            Text("Wat je op de tablet doet, telt hier mee, en andersom. De quiz na een reeks feitjes krijg je op je telefoon.", Modifier.padding(top = 8.dp, bottom = 24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
        } else {
            Text("Lees op je tablet verder als $name.", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            Text(
                "Laat Tep de code scannen: tik daar op het tandwiel en dan op Koppelen met QR-code. Vanaf dan houden de twee samen bij wat je weet. Je voortgang gaat versleuteld over internet; alleen deze telefoon en Tep kunnen hem lezen.",
                Modifier.padding(top = 8.dp, bottom = 24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground,
            )
        }
        val t = text
        if (t != null) {
            Box(Modifier.align(Alignment.CenterHorizontally).widthIn(max = 340.dp).clip(MaterialTheme.shapes.extraLarge).background(Color.White).padding(28.dp)) {
                QrCode(t, Modifier.fillMaxWidth().semantics { contentDescription = "Koppelcode voor Tep" })
            }
            Text("Wie deze code heeft, kan je voortgang lezen. Hij verdwijnt na twee minuten.", Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (state.tep.joined) QuietButton("Toon de code opnieuw", { show++ }, icon = R.drawable.ic_qr)
        else BigButton("Toon de koppelcode", { show++ }, icon = R.drawable.ic_qr)
        val problem = if (failed) "Het lukte niet om een code te maken. Heb je internet?" else state.tep.error
        if (problem != null) Text(problem, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        if (state.tep.paired) Group(" ") { Item("Stoppen met delen", icon = R.drawable.ic_close, titleColor = MaterialTheme.colorScheme.error, onClick = { ask = true }) }
    }
    if (ask) Confirm("Stoppen met delen?", "Alles wat je weet, blijft op deze telefoon staan, ook wat je op Tep hebt gedaan. Tep krijgt niets meer van hier.", "Stoppen", { ask = false }, { text = null; unpair() })
}

/** No screenshots and no thumbnail in the list of apps while a key is on screen. */
@Composable
private fun Secret() {
    val window = LocalContext.current.activity()?.window ?: return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

// ---- about and debug ------------------------------------------------------------------------------

@Composable
fun AboutScreen(version: String, facts: Int, back: () -> Unit, debug: () -> Unit) {
    var taps by remember { mutableIntStateOf(0) }
    val open = LocalUriHandler.current
    Page("Over Wisk", back) {
        Text("$facts feitjes, elk met een bron.", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
        Text(
            "Elk feitje is nagezocht. Klopt er toch iets niet, volg dan de bron onder het feitje; die is leidend. Wisk heeft geen reclame en houdt je niet in de gaten. Internet is er alleen voor als je iets deelt met Tep.",
            Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground,
        )
        Group("Met dank aan") {
            Item("Wikipedia", "De bronnen van de feitjes", onClick = { open.go("https://nl.wikipedia.org") })
            Item("Gabarito en Figtree", "Letters, SIL Open Font License 1.1")
            Item("Phosphor Icons", "Pictogrammen, MIT-licentie")
        }
        // Seven taps on the version: why facts are chosen.
        Group("Versie") { Item(version, onClick = { if (++taps >= 7) debug() }, end = {}) }
    }
}

/** For who wants to know why this fact came: all numbers behind the last choice. */
@Composable
fun DebugScreen(pick: Pick?, levels: List<Triple<String, Int, String>>, back: () -> Unit) = Page("Waarom dit feitje", back) {
    val small = MaterialTheme.typography.bodySmall
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    if (pick == null) Text("Er is nog niets gekozen sinds de app openging.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
    else {
        Text(pick.fact.text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onBackground)
        Text("Reden: ${pick.why}, uit ${pick.scores.size} kandidaten. Score = past × smaak × afwisseling × diepte.", Modifier.padding(top = 4.dp), style = small, color = quiet)
        Group("Kandidaten") {
            (pick.scores.filter { it.fact.id == pick.fact.id } + pick.scores.filter { it.fact.id != pick.fact.id }.sortedByDescending { it.total }.take(24)).forEach { s ->
                Item(
                    (if (s.fact.id == pick.fact.id) "Gekozen: " else "") + s.fact.text,
                    "%.2f = %.2f × %.2f × %.2f × %.2f\n%s, moeilijkheid %d, kans dat je het weet %.0f%%".format(s.total, s.fit, s.taste, s.variety, s.depth, s.fact.category, s.fact.difficulty, s.chance * 100),
                )
            }
        }
    }
    Group("Per onderwerp") { levels.forEach { (name, level, detail) -> Item("$name: $level", detail) } }
}
