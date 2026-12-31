package nl.constantdynamics.wisk.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlinx.coroutines.launch
import nl.constantdynamics.wisk.data.Settings
import nl.constantdynamics.wisk.data.WiskState
import nl.constantdynamics.wisk.data.WiskStore

/** What the phone does for the screens: files, notifications, and settings of the whole app. */
class Outside(
    val version: String,
    val change: ((Settings) -> Settings) -> Unit = {},
    val reminder: (Int?) -> Unit = {},
    val export: () -> Unit = {},
    val import: () -> Unit = {},
    val message: String? = null,
    val clearMessage: () -> Unit = {},
)

private const val PROGRESS = "voortgang"
private const val CATEGORY = "onderwerp/"
private const val LOOK = "feitje/"
private const val SETTINGS = "instellingen"
private const val PROFILES = "profielen"
private const val NEW = "nieuw"
private const val EDIT = "profiel/"
private const val TEP = "tep"
private const val ABOUT = "over"
private const val DEBUG = "waarom"

/** Which screen is on. Under everything is the fact; the other screens lie on top of it, as a list of names. */
@Composable
fun Wisk(store: WiskStore, state: WiskState, settings: Settings, out: Outside, start: List<String> = emptyList()) {
    var stack by rememberSaveable { mutableStateOf(start) }
    val push: (String) -> Unit = { if (stack.lastOrNull() != it) stack = stack + it }
    val back: () -> Unit = { stack = stack.dropLast(1) }
    val scope = rememberCoroutineScope()
    val keep = rememberSaveableStateHolder()
    val top = stack.lastOrNull()
    val quiz = state.quiz
    val dark = extra.dark

    if (!state.loaded) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }
    val catalog = store.catalog

    // Only on a field of colour are the letters of the status bar always white.
    val onField = state.active != null && (top?.startsWith(LOOK) == true || (top == null && quiz == null && state.reading != null))
    val activity = LocalContext.current.activity()
    val view = LocalView.current
    SideEffect {
        activity?.window?.let { w ->
            WindowCompat.getInsetsController(w, view).run {
                isAppearanceLightStatusBars = !onField && !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    BackHandler(top != null || quiz != null || (state.reading?.trail?.size ?: 0) > 1) {
        when {
            top != null -> back()
            quiz != null -> store.closeQuiz()
            else -> store.backTo(state.reading!!.trail.size - 2)
        }
    }

    val look: (String) -> Unit = { store.lookedAt(it); push(LOOK + it) }
    keep.SaveableStateProvider(top ?: if (quiz != null) "quiz" else "lezen") {
        when {
            state.active == null -> NewProfile(catalog, null, out.import) { name, reader -> store.create(name, reader) }
            top == null && quiz != null -> QuizScreen(quiz, catalog, state.active.reader.age, { store.answer(it) }, { store.nextQuestion() }, { store.closeQuiz() }, look)
            top == null -> FactScreen(
                state, catalog,
                FactActions(
                    { store.knew(it) }, { store.deeper(it) }, { store.broader(it) }, { store.ask(it) }, { store.other(it) }, { store.undo() }, { store.backTo(it) },
                    { store.startQuiz() }, { store.postponeQuiz() }, { push(PROFILES) }, { push(PROGRESS) }, { push(SETTINGS) },
                ),
            )
            top == PROGRESS -> ProgressScreen(loaded(state.version, null) { store.insight() }, state.active.reader.quizEvery, back) { push(CATEGORY + it) }
            top.startsWith(CATEGORY) -> {
                val id = top.removePrefix(CATEGORY)
                val insight = loaded(state.version, null) { store.insight() }
                CategoryScreen(insight?.categories?.firstOrNull { it.category.id == id }, loaded(state.version, emptyList()) { store.seenIn(id) }, back, look)
            }
            top.startsWith(LOOK) -> LookScreen(top.removePrefix(LOOK), catalog, back)
            top == SETTINGS -> SettingsScreen(
                state, settings, out.version, back,
                SettingsActions(
                    { push(EDIT + state.active.id) }, { push(PROFILES) },
                    { n -> store.change(state.active.id, state.active.name, state.active.reader.copy(quizEvery = n)) },
                    out.change, out.reminder, { push(TEP) }, out.export, out.import, { push(ABOUT) },
                ),
            )
            top == PROFILES -> ProfilesScreen(state.profiles, state.active.id, back, { store.switchTo(it); stack = emptyList() }, { push(EDIT + it) }, { push(NEW) })
            top == NEW -> NewProfile(catalog, back, null) { name, reader ->
                store.create(name, reader)
                stack = emptyList()
            }
            top.startsWith(EDIT) -> {
                val profile = state.profiles.firstOrNull { it.id == top.removePrefix(EDIT) }
                var ask by rememberSaveable { mutableStateOf(false) }
                if (profile != null) {
                    EditProfile(profile, catalog, back, { name, reader -> store.change(profile.id, name, reader) }, { ask = true })
                    if (ask) Confirm(
                        "${profile.name} verwijderen?", "Alles wat ${profile.name} heeft gezien en geleerd, gaat weg. Maak eerst een back-up als je het misschien nog wilt hebben.", "Verwijderen", { ask = false },
                    ) {
                        store.delete(profile.id)
                        stack = emptyList()
                    }
                }
            }
            top == TEP -> TepScreen(state, back, { store.pairText() }, { scope.launch { store.unpair() } })
            top == ABOUT -> AboutScreen(out.version, catalog.facts.size, back) { push(DEBUG) }
            top == DEBUG -> DebugScreen(loaded(state.version, null) { store.lastPick() }, loaded(state.version, emptyList()) { store.levels() }, back)
        }
    }

    if (out.message != null) AlertDialog(out.clearMessage, { TextButton(out.clearMessage) { Text("Oké") } }, text = { Text(out.message, style = MaterialTheme.typography.bodyMedium) })
}
