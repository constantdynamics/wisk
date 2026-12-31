package nl.constantdynamics.wisk.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import nl.constantdynamics.wisk.kern.AgeGroup
import nl.constantdynamics.wisk.kern.Broader
import nl.constantdynamics.wisk.kern.Catalog
import nl.constantdynamics.wisk.kern.Category
import nl.constantdynamics.wisk.kern.Context
import nl.constantdynamics.wisk.kern.Docs
import nl.constantdynamics.wisk.kern.Event
import nl.constantdynamics.wisk.kern.Fact
import nl.constantdynamics.wisk.kern.Kind
import nl.constantdynamics.wisk.kern.Knowledge
import nl.constantdynamics.wisk.kern.Question
import nl.constantdynamics.wisk.kern.Reader
import nl.constantdynamics.wisk.sync.DocCodec
import nl.constantdynamics.wisk.sync.Opened
import nl.constantdynamics.wisk.sync.SpaceKeys
import nl.constantdynamics.wisk.sync.TepLink
import nl.constantdynamics.wisk.sync.WireDoc
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.random.Random

/** The app without its screens: what a tap does, what is kept, and what goes to Tep. */
@RunWith(RobolectricTestRunner::class)
class StoreTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val server = FakeServer()
    private val scopes = ArrayList<CoroutineScope>()
    private val dbs = ArrayList<Db>()
    private var now = 1_780_000_000_000L

    private val catalog = run {
        val cats = List(4) { Category("c$it", "Cat $it", listOf("a", "b")) }
        val mains = 160
        fun fact(id: String, n: Int, d: Int, deeper: List<String>) = Fact(
            id, "c${n % 4}", if (n % 8 < 4) "a" else "b", d, if (n % 10 == 9) 16 else 6, "Feitje $id.", "Omdat.", "Bron", "https://example.org", "2026-12-31", deeper,
            listOf(Broader("${1 + (n + 1) % mains}", "de buurman"), Broader("${1 + (n + 2) % mains}", "de buurman van de buurman")),
            listOf(Question.Choice("Vraag $id?", "ja", listOf("nee", "misschien", "nooit"), null), Question.TrueFalse("Klopt $id?", true, "Uitleg.")),
        )
        Catalog(cats, (1..mains).flatMap { n -> listOf(fact("$n", n, 1 + n % 4, listOf("${n}a", "${n}b")), fact("${n}a", n, 3, listOf("${n}b")), fact("${n}b", n, 4, listOf("${n}a"))) })
    }

    private fun db(name: String? = null): Db =
        (if (name == null) Room.inMemoryDatabaseBuilder(context, Db::class.java) else Room.databaseBuilder(context, Db::class.java, name)).allowMainThreadQueries().build().also { dbs += it }

    private fun store(db: Db = db()): WiskStore {
        val scope = CoroutineScope(SupervisorJob()).also { scopes += it }
        // Syncing by itself is a day away: the tests do it when they want.
        return WiskStore(db.dao(), null, { catalog }, scope, TepLink(server) { now }, { now++ }, Random(1), syncDelayMs = 86_400_000)
    }

    private fun WiskStore.started(name: String = "Sam", reader: Reader = Reader()) = apply { runBlocking { load(null).join(); if (state.value.active == null) create(name, reader).join() } }
    private val WiskStore.reading get() = state.value.reading!!
    private fun WiskStore.tap(f: WiskStore.(Int) -> kotlinx.coroutines.Job) = runBlocking { f(reading.turn).join() }
    private fun WiskStore.row(id: String) = runBlocking { seenIn(catalog[id]!!.category).firstOrNull { it.fact.id == id } }

    @After fun close() {
        scopes.forEach { it.cancel() }
        dbs.forEach { it.close() }
    }

    @Test fun `opens on a fact, and that fact counts as seen at once`() = runBlocking {
        val db = db()
        val s = store(db).started()
        assertEquals(1, s.reading.trail.size)
        assertEquals(Knowledge.SEEN, s.row(s.reading.fact.id)!!.knowledge)
        assertEquals(listOf("seen"), db.dao().events(s.state.value.active!!.id).map { it.kind })
    }

    @Test fun `progress and the place survive a restart`() {
        val db = db("herstart.db")
        val s = store(db).started()
        s.tap { knew(it) }
        s.tap { deeper(it) }
        val trail = s.reading.trail.map { it.second.id }
        val seen = runBlocking { s.insight()!!.seen }
        db.close()
        val again = store(db("herstart.db")).started()
        assertEquals("Sam", again.state.value.active!!.name)
        assertEquals(trail, again.reading.trail.map { it.second.id })
        assertEquals(seen, runBlocking { again.insight()!!.seen })
    }

    @Test fun `every choice leaves its own mark, and leads to a clean screen`() = runBlocking {
        val db = db()
        val s = store(db).started()
        val first = s.reading.fact
        s.tap { deeper(it) }
        assertEquals(listOf(first.id, "${first.id}a"), s.reading.trail.map { it.second.id })
        s.tap { broader(it) }
        assertEquals(3, s.reading.trail.size)
        assertEquals("de buurman", s.reading.trail.last().first.via!!.take(10))
        s.tap { other(it) }
        // Nothing of the old trail is left.
        assertEquals(1, s.reading.trail.size)
        s.tap { knew(it) }
        val kinds = db.dao().events(s.state.value.active!!.id).map { it.kind }
        assertEquals(listOf("seen", "deeper", "seen", "broader", "seen", "other", "seen", "knew", "seen"), kinds)
    }

    @Test fun `a second tap does not hit the next fact`() = runBlocking {
        val db = db()
        val s = store(db).started()
        val turn = s.reading.turn
        s.knew(turn)
        s.knew(turn).join()
        assertEquals(1, db.dao().events(s.state.value.active!!.id).count { it.kind == "knew" })
    }

    @Test fun `back along the trail, and back after a tap by mistake`() {
        val s = store().started()
        val first = s.reading.fact.id
        s.tap { deeper(it) }
        s.tap { deeper(it) }
        runBlocking { s.backTo(0).join() }
        assertEquals(listOf(first), s.reading.trail.map { it.second.id })
        s.tap { knew(it) }
        assertNotEquals(first, s.reading.fact.id)
        assertTrue(s.reading.canGoBack)
        s.tap { previous(it) }
        assertEquals(first, s.reading.fact.id)
        assertEquals(Knowledge.SEEN, s.row(first)!!.knowledge)
        assertFalse(s.reading.canGoBack)
    }

    @Test fun `back goes as far as you came, and only takes back what was about the fact`() = runBlocking {
        val db = db()
        val s = store(db).started()
        val seen = ArrayList<List<String>>()
        fun trail() = s.reading.trail.map { it.second.id }
        for (choice in listOf<WiskStore.(Int) -> kotlinx.coroutines.Job>({ deeper(it) }, { broader(it) }, { knew(it) }, { deeper(it) }, { other(it) })) {
            seen += trail()
            s.tap(choice)
        }
        for (was in seen.reversed()) {
            assertTrue(s.reading.canGoBack)
            s.tap { previous(it) }
            assertEquals(was, trail())
        }
        assertFalse(s.reading.canGoBack)
        val events = db.dao().events(s.state.value.active!!.id)
        assertEquals(events.filter { it.kind == "knew" || it.kind == "other" }.map { it.id }.toSet(), events.filter { it.kind == "undo" }.map { it.ref }.toSet())
    }

    @Test fun `opened again deeper on a trail, there is still a way back`() = runBlocking {
        val db = db()
        val s = store(db).started()
        val first = s.reading.fact.id
        s.tap { deeper(it) }
        val again = store(db)
        again.load(s.state.value.active!!.id).join()
        assertEquals(2, again.reading.trail.size)
        assertTrue(again.reading.canGoBack)
        again.tap { previous(it) }
        assertEquals(first, again.reading.fact.id)
        assertFalse(again.reading.canGoBack)
    }

    @Test fun `the quiz after so many facts can wait, and comes back`() = runBlocking {
        val s = store().started(reader = Reader(quizEvery = 25))
        repeat(24) { s.tap { knew(it) } }
        assertTrue(s.state.value.quizReady)
        s.postponeQuiz().join()
        assertTrue(s.state.value.quizReady && s.state.value.quizPostponed)
        // Straight back: still a quiet line. After a while away it is offered again.
        s.returned().join()
        assertTrue(s.state.value.quizPostponed)
        now += 3_600_000
        s.returned().join()
        assertTrue(s.state.value.quizReady && !s.state.value.quizPostponed)
        s.startQuiz().join()
        val quiz = s.state.value.quiz!!
        assertEquals(10, quiz.steps.size)
        assertEquals(Context.AUTO, quiz.context)
        quiz.steps.forEach { assertNotNull(s.row(it.fact.id)) }
        repeat(10) {
            s.answer(true).join()
            // Answering twice changes nothing.
            s.answer(false).join()
            s.nextQuestion().join()
        }
        assertTrue(s.state.value.quiz!!.done)
        assertEquals(10, s.state.value.quiz!!.right)
        s.closeQuiz().join()
        assertNull(s.state.value.quiz)
        assertFalse(s.state.value.quizReady)
        val insight = s.insight()!!
        assertEquals(10, insight.answers)
        assertEquals(insight.claimsTested, insight.claimsRight)
        assertTrue(insight.mastered > 0)
    }

    @Test fun `leaving the quiz halfway keeps the answers and the quiz`() = runBlocking {
        val s = store().started(reader = Reader(quizEvery = 25))
        repeat(24) { s.tap { other(it) } }
        s.startQuiz().join()
        s.answer(false).join()
        s.closeQuiz().join()
        assertTrue(s.state.value.quizReady && s.state.value.quizPostponed)
        assertEquals(1, s.insight()!!.answers)
    }

    @Test fun `questions about a fact, then another one, with a way back`() = runBlocking {
        val s = store().started()
        s.tap { deeper(it) }
        val fact = s.reading.fact.id
        s.tap { ask(it) }
        val quiz = s.state.value.quiz!!
        assertTrue(quiz.steps.size in 3..5)
        assertEquals(fact, quiz.steps.first().fact.id)
        repeat(quiz.steps.size) { s.answer(true).join(); s.nextQuestion().join() }
        s.closeQuiz().join()
        assertNotEquals(fact, s.reading.fact.id)
        s.tap { previous(it) }
        assertEquals(fact, s.reading.fact.id)
        // Stopped halfway: still the same fact.
        s.tap { ask(it) }
        s.closeQuiz().join()
        assertEquals(fact, s.reading.fact.id)
    }

    @Test fun `everybody keeps their own progress`() = runBlocking {
        val s = store().started("Sam")
        val sam = s.state.value.active!!.id
        repeat(5) { s.tap { knew(it) } }
        val place = s.reading.fact.id
        s.create("Noor", Reader(AgeGroup.CHILD)).join()
        assertEquals("Noor", s.state.value.active!!.name)
        assertEquals(1, s.insight()!!.seen)
        repeat(40) { s.tap { other(it) }; assertTrue(s.reading.fact.minAge <= 11) }
        s.switchTo(sam).join()
        assertEquals(6, s.insight()!!.seen)
        assertEquals(place, s.reading.fact.id)
        s.delete(sam).join()
        assertEquals(listOf("Noor"), s.state.value.profiles.map { it.name })
        assertEquals("Noor", s.state.value.active!!.name)
    }

    @Test fun `other categories change what comes, not what is known`() = runBlocking {
        val s = store().started()
        repeat(10) { s.tap { knew(it) } }
        val seen = s.insight()!!.seen
        val p = s.state.value.active!!
        s.change(p.id, "Sam", Reader(categories = setOf("c2"))).join()
        repeat(10) { s.tap { other(it) }; assertEquals("c2", s.reading.fact.category) }
        assertTrue(s.insight()!!.seen in seen + 10..seen + 11)
    }

    // ---- backup --------------------------------------------------------------------------------

    @Test fun `a backup brings everything back, and only once`() = runBlocking {
        val s = store().started()
        repeat(12) { s.tap { if (it % 2 == 0) knew(it) else deeper(it) } }
        val text = s.export()
        val before = s.insight()!!

        val other = store()
        other.load(null).join()
        val n = other.import(text)
        assertTrue(n > 20)
        assertEquals("Sam", other.state.value.active!!.name)
        val after = other.insight()!!
        assertEquals(before.claimed, after.claimed)
        assertEquals(before.answers, after.answers)
        // The first fact on the new phone is new, and that is the only difference.
        assertTrue(after.seen - before.seen in 0..1)
        assertEquals(0, other.import(text))
    }

    @Test fun `a backup never contains the key of the space with Tep`() = runBlocking {
        val db = db()
        val s = store(db).started()
        val code = s.pairText()
        val row = db.dao().link(s.state.value.active!!.id)!!
        assertTrue(code.contains(row.master))
        assertFalse(s.export().contains(row.master))
        assertFalse(s.export().contains(row.space))
    }

    @Test fun `something else is not a backup`() = runBlocking {
        val s = store().started()
        for (text in listOf("", "hallo", "[]", "{}", """{"app":"wisk","format":2}""")) {
            assertTrue(text, runCatching { s.import(text) }.exceptionOrNull() is Backup.Unreadable)
        }
        assertEquals(1, s.insight()!!.seen)
    }

    // ---- Tep -----------------------------------------------------------------------------------

    @Test fun `Tep reads along, and what happens there comes back`() = runBlocking {
        val db = db()
        val s = store(db).started("Sam", Reader(AgeGroup.TEEN, setOf("c1", "c2"), 50))
        repeat(5) { s.tap { knew(it) } }
        val code = s.pairText()
        assertTrue(code.startsWith("tep://koppel?v=1&app=wisk&s="))
        assertTrue(s.sync())
        val row = db.dao().link(s.state.value.active!!.id)!!
        assertEquals("wisk", server.spaces[row.space]!!.app)

        // What Tep sees: who it is, and everything that happened.
        val keys = SpaceKeys.derive(row.master)
        fun docs() = server.spaces[row.space]!!.rows.values.map { DocCodec.open(keys, WireDoc(it.k, it.updatedAt, it.blob)) as Opened.Ok }
        val me = docs().single { it.coll == Docs.PROFILE }.doc
        assertEquals(Reader(AgeGroup.TEEN, setOf("c1", "c2"), 50), Docs.reader(me))
        assertEquals(11, Docs.events(docs().filter { it.coll == Docs.DAYS }.map { it.doc }).size)

        // Tep joins and does something of its own, before the last thing on the phone.
        val fact = catalog.facts.first { it.category == "c1" && s.row(it.id) == null }
        val events = listOf(Event("tep1", now - 100, Kind.SEEN, fact.id, context = Context.PICKED, via = Event.TEP), Event("tep2", now - 99, Kind.KNEW, fact.id, via = Event.TEP))
        val stamp = "2026-12-31T10:00:00.000Z"
        val fromTep: List<WireDoc> = Docs.days("tep-x1", Event.TEP, events, 0) { stamp }.map { DocCodec.seal(keys, Docs.DAYS, it) } + DocCodec.seal(keys, Docs.META, Docs.meta("tep", stamp))
        server.push(row.space, keys.auth, fromTep)
        assertTrue(s.sync())
        assertTrue(s.state.value.tep.joined)
        assertEquals(Knowledge.CLAIMED, s.row(fact.id)!!.knowledge)
        assertEquals(setOf("phone", "tep"), db.dao().events(s.state.value.active!!.id).map { it.via }.toSet())

        // Nothing new: nothing is sent.
        val rev = server.rev
        assertTrue(s.sync())
        assertEquals(rev, server.rev)
    }

    @Test fun `without internet everything goes on, and later it catches up`() = runBlocking {
        val s = store().started()
        s.pairText()
        server.offline = true
        s.tap { knew(it) }
        assertFalse(s.sync())
        assertEquals("Geen verbinding", s.state.value.tep.error)
        server.offline = false
        assertTrue(s.sync())
        assertNull(s.state.value.tep.error)
    }

    @Test fun `stop sharing deletes the copy and keeps everything here`() = runBlocking {
        val s = store().started()
        repeat(3) { s.tap { knew(it) } }
        s.pairText()
        s.sync()
        s.unpair()
        assertTrue(server.spaces.isEmpty())
        assertFalse(s.state.value.tep.paired)
        assertEquals(4, s.insight()!!.seen)
    }

}
