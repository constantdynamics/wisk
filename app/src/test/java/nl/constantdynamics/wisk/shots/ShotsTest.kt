package nl.constantdynamics.wisk.shots

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasSetTextAction
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import nl.constantdynamics.wisk.data.Db
import nl.constantdynamics.wisk.data.FakeServer
import nl.constantdynamics.wisk.data.Look
import nl.constantdynamics.wisk.data.Settings
import nl.constantdynamics.wisk.data.WiskStore
import nl.constantdynamics.wisk.kern.AgeGroup
import nl.constantdynamics.wisk.kern.Asked
import nl.constantdynamics.wisk.kern.Catalog
import nl.constantdynamics.wisk.kern.Reader
import nl.constantdynamics.wisk.sync.TepLink
import nl.constantdynamics.wisk.ui.Outside
import nl.constantdynamics.wisk.ui.Wisk
import nl.constantdynamics.wisk.ui.WiskTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

/** Pictures of the real screens with the real facts, to look at: ./gradlew :app:testDebugUnitTest -Pshots. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w393dp-h852dp-xhdpi", application = android.app.Application::class)
class ShotsTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private var now = 1_798_700_000_000L
    private val random = Random(5)
    private val store by lazy {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), Db::class.java).allowMainThreadQueries().build()
        val server = FakeServer()
        WiskStore(db.dao(), null, Catalog.bundled, CoroutineScope(SupervisorJob()), TepLink(server) { now }, { now += 1000; now }, random, syncDelayMs = 86_400_000)
    }

    private fun shot(name: String) {
        step(900)
        val dir = File(System.getProperty("wisk.shots")!!).also { it.mkdirs() }
        val view = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File(dir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun step(ms: Long = 600) {
        rule.waitForIdle()
        Thread.sleep(60)
        rule.mainClock.advanceTimeBy(ms)
        rule.waitForIdle()
    }

    /** Numbers are counted in the background: go on when they are there. */
    private fun await(text: String) {
        repeat(100) { if (rule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()) return; step(50) }
        error("$text kwam niet")
    }

    private fun show(look: Look = Look.LIGHT, start: List<String> = emptyList()) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val state by store.state.collectAsState()
            val settings = Settings(look, reminder = 1170)
            WiskTheme(settings) { Wisk(store, state, settings, Outside("1.0.0"), start) }
        }
        step()
    }

    private fun reader(facts: Int, age: AgeGroup = AgeGroup.ADULT) = runBlocking {
        store.load(null).join()
        store.create("Robin", Reader(age)).join()
        repeat(facts) { i ->
            val r = store.state.value.reading!!
            val known = r.fact.difficulty < 3 && random.nextFloat() < 0.6
            if (known) store.knew(r.turn).join() else if (i % 7 == 0) store.deeper(r.turn).join() else store.other(r.turn).join()
            if (store.state.value.quizReady && i < facts - 2) {
                store.startQuiz().join()
                repeat(10) { store.answer(random.nextFloat() < 0.75).join(); now += 90_000_000 / 10; store.nextQuestion().join() }
                store.closeQuiz().join()
            }
        }
    }

    private fun trail(vararg steps: Char) = runBlocking {
        for (s in steps) store.state.value.reading!!.turn.let { if (s == 'd') store.deeper(it) else store.broader(it) }.join()
    }

    @Test fun start() {
        runBlocking { store.load(null).join() }
        show()
        shot("01-welkom")
        rule.onNode(hasSetTextAction()).performTextInput("Robin")
        rule.onNodeWithText("18 jaar en ouder").performClick()
        step()
        rule.onNodeWithText("Verder").performClick()
        step()
        listOf("Ruimte", "Natuur en aarde", "Taal").forEach { rule.onNodeWithText(it).performClick() }
        shot("02-onderwerpen")
        rule.onNodeWithText("Begin met 3 onderwerpen").performClick()
        shot("03-eerste-feitje")
    }

    @Test fun dieper() {
        reader(3); show(); trail('d'); shot("04-dieper"); trail('b'); shot("05-breder"); trail('d', 'd', 'b'); shot("06-lang-spoor")
    }

    @Test @Config(qualifiers = "+night") fun donker() { reader(20); trail('d'); show(Look.DARK); shot("07-donker") }

    @Test fun quiz() {
        reader(30); show()
        runBlocking { store.ask(store.state.value.reading!!.turn).join() }
        shot("08-vraag")
        var made = 0
        var tries = 0
        val done = HashSet<String>()
        while (done.size < 3 && tries++ < 12) runBlocking {
            store.state.value.quiz?.let { q ->
                q.steps.forEach { s ->
                    val kind = s.asked::class.simpleName!!
                    step()
                    when (val a = s.asked) {
                        is Asked.Choice -> rule.onAllNodes(hasText(a.options[if (made % 2 == 0) a.right else (a.right + 1) % 4]) and hasClickAction()).onFirst().performScrollTo().performClick()
                        is Asked.TrueFalse -> rule.onNode(hasText("Waar") and hasClickAction()).performClick()
                        is Asked.Estimate -> { rule.onNodeWithText("Dit is mijn schatting").performScrollTo(); if (done.add("open")) shot("09-schatting-open"); rule.onNodeWithText("Dit is mijn schatting").performClick() }
                    }
                    made++
                    step()
                    if (done.add(kind + (store.state.value.quiz!!.current!!.ok))) shot("09-$kind-${store.state.value.quiz!!.current!!.ok}")
                    store.nextQuestion().join()
                }
                shot("10-uitslag"); store.closeQuiz().join()
            }
            store.other(store.state.value.reading!!.turn).join()
            store.ask(store.state.value.reading!!.turn).join()
        }
    }

    @Test fun quizKlaar() { reader(99); show(); shot("11-quiz-klaar"); rule.onNodeWithText("Later").performClick(); shot("12-quiz-later") }
    @Test fun voortgang() { reader(260); show(start = listOf("voortgang")); await("Dieren"); shot("13-voortgang"); rule.mainClock.autoAdvance = true; rule.onNode(hasText("Dieren") and hasClickAction()).performScrollTo().performClick(); rule.mainClock.autoAdvance = false; await("Wat je hebt gezien"); shot("14-onderwerp") }
    @Test fun voortgangDonker() { reader(260); show(Look.DARK, listOf("voortgang")); await("Dieren"); shot("15-voortgang-donker") }
    @Test fun instellingen() { reader(5); show(start = listOf("instellingen")); shot("16-instellingen"); rule.onNodeWithText("Naam, leeftijd en onderwerpen").performClick(); step(); shot("17-profiel") }
    @Test fun tep() { reader(5); show(start = listOf("tep")); shot("18-tep"); rule.onNodeWithText("Toon de koppelcode").performClick(); step(); shot("19-tep-code") }
    @Test fun rest() { reader(40); show(start = listOf("waarom")); await("Kandidaten"); shot("20-waarom") }
    @Test fun over() { reader(1); show(start = listOf("over")); shot("21-over") }
    @Test fun profielen() { reader(1); show(start = listOf("profielen")); shot("22-profielen") }
    @Test @Config(qualifiers = "w852dp-h393dp-land-xhdpi") fun liggend() { reader(4); trail('d'); show(); shot("23-liggend") }
    @Test @Config(qualifiers = "w800dp-h1200dp-xhdpi") fun tablet() { reader(4); trail('d'); show(); shot("24-tablet") }
    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi", fontScale = 1.8f) fun groteLetters() { reader(4); trail('d'); show(); shot("25-grote-letters") }
}
