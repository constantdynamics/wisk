package nl.constantdynamics.wisk.kern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import kotlin.random.Random

class ModelTest {
    private val catalog = Sim.catalog(20)
    private val f = catalog["1"]!!
    private val day = 24 * Sim.HOUR
    private var n = 0
    private fun e(kind: Kind, at: Long, fact: String? = "1", ok: Boolean? = null, q: Int? = null, ctx: String? = null, ref: String? = null) =
        Event("e%04d".format(n++), Sim.START + at, kind, fact, ok, q, ctx, ref)
    private fun model(vararg events: Event, reader: Reader = Reader()) = Model.of(catalog, reader, events.toList())

    @Test fun `knowing says nothing about liking, and the other way round`() {
        val knew = model(e(Kind.SEEN, 0), e(Kind.KNEW, 1))
        assertTrue(knew.level(f.category).value > Weights.START_ADULT)
        assertEquals(1.0, knew.taste(f, Sim.START + 2), 1e-9)

        val other = model(e(Kind.SEEN, 0), e(Kind.OTHER, 1))
        assertEquals(Weights.START_ADULT, other.level(f.category).value, 1e-9)
        assertTrue(other.taste(f, Sim.START + 2) < 1)
        assertEquals(Knowledge.SEEN, other.knowledge("1"))

        for (k in listOf(Kind.DEEPER, Kind.BROADER, Kind.ASK)) {
            val m = model(e(Kind.SEEN, 0), e(k, 1))
            assertEquals(Weights.START_ADULT, m.level(f.category).value, 1e-9)
            assertTrue(m.taste(f, Sim.START + 2) > 1)
        }
    }

    @Test fun `the six states of a fact`() {
        assertEquals(Knowledge.NEW, model().knowledge("1"))
        val seen = e(Kind.SEEN, 0)
        val knew = e(Kind.KNEW, 1)
        assertEquals(Knowledge.SEEN, model(seen).knowledge("1"))
        assertEquals(Knowledge.CLAIMED, model(seen, knew).knowledge("1"))
        // Claimed and proved is mastered at once; only seen has to be right again on another day.
        assertEquals(Knowledge.MASTERED, model(seen, knew, e(Kind.ANSWER, 2, ok = true, q = 0)).knowledge("1"))
        assertEquals(Knowledge.SHAKY, model(seen, e(Kind.ANSWER, 2, ok = true, q = 0)).knowledge("1"))
        assertEquals(Knowledge.SHAKY, model(seen, e(Kind.ANSWER, 2, ok = true, q = 0), e(Kind.ANSWER, 3, ok = true, q = 1)).knowledge("1"))
        assertEquals(Knowledge.MASTERED, model(seen, e(Kind.ANSWER, 2, ok = true, q = 0), e(Kind.ANSWER, 2 * day, ok = true, q = 1)).knowledge("1"))
        assertEquals(Knowledge.MISSED, model(seen, knew, e(Kind.ANSWER, 2, ok = false, q = 0)).knowledge("1"))
    }

    @Test fun `what is known well comes back later and later`() {
        val events = mutableListOf(e(Kind.SEEN, 0))
        var at = 0L
        val waits = List(4) {
            events += e(Kind.ANSWER, at, ok = true, q = 0)
            val due = Model.of(catalog, Reader(), events).state("1").due - Sim.START - at
            at += due
            due / day
        }
        assertEquals(listOf(1L, 4L, 10L, 25L), waits)
    }

    @Test fun `tested weighs more than claimed`() {
        val claimed = model(e(Kind.SEEN, 0), e(Kind.KNEW, 1)).level(f.category).value
        val tested = model(e(Kind.SEEN, 0), e(Kind.ANSWER, 1, ok = true, q = 0)).level(f.category).value
        val missed = model(e(Kind.SEEN, 0), e(Kind.ANSWER, 1, ok = false, q = 0)).level(f.category).value
        assertTrue(Weights.START_ADULT - missed > claimed - Weights.START_ADULT)
        assertTrue(tested > Weights.START_ADULT)
    }

    @Test fun `a tap by mistake can be taken back`() {
        val seen = e(Kind.SEEN, 0)
        val knew = e(Kind.KNEW, 1)
        val m = model(seen, knew, e(Kind.UNDO, 2, fact = null, ref = knew.id))
        assertEquals(Knowledge.SEEN, m.knowledge("1"))
        assertEquals(Weights.START_ADULT, m.level(f.category).value, 1e-9)
    }

    @Test fun `adding one by one is the same as starting over`() {
        val p = Player(catalog, react = { if (it.difficulty > 2) Kind.OTHER else Kind.KNEW }, knows = { it.difficulty < 3 }).play(150)
        val again = Model.of(catalog, Reader(), p.events.shuffled(Random(3)))
        for (c in Sim.CATEGORIES) assertEquals(p.model.level(c).value, again.level(c).value, 1e-9)
        assertEquals(p.model.seenIds, again.seenIds)
        assertEquals(p.model.sinceQuiz, again.sinceQuiz)
    }

    @Test fun `putting the quiz off keeps it ready`() {
        val p = Player(catalog, Reader(quizEvery = 0), react = { null }).play(20)
        val m = Model.of(catalog, Reader(quizEvery = 20), p.events)
        assertTrue(p.quiz.ready(m))
        m.add(e(Kind.LATER, day, fact = null))
        assertTrue(p.quiz.ready(m))
        m.add(e(Kind.QUIZ, day + 1, fact = null, ctx = Context.AUTO))
        assertFalse(p.quiz.ready(m))
    }

    @Test fun `the quiz starts with claims that were never tested`() {
        val events = (1..30).flatMap { i -> listOf(e(Kind.SEEN, i * 10L, "$i")) + if (i <= 4) listOf(e(Kind.KNEW, i * 10L + 1, "$i")) else emptyList() } +
            e(Kind.ANSWER, 900, "9", ok = false, q = 0)
        val plan = Quiz(Random(1)).auto(Model.of(catalog, Reader(), events), Sim.START + 1000)
        val ids = plan.items.map { it.fact }
        assertTrue(ids.containsAll(listOf("1", "2", "3", "4", "9")))
        assertEquals(10, ids.toSet().size)
    }

    @Test fun `questions about this are three to five, and only about what was seen`() {
        val quiz = Quiz(Random(1))
        val alone = model(e(Kind.SEEN, 0))
        assertEquals(setOf("1"), quiz.about(alone, f).items.map { it.fact }.toSet())
        assertEquals(2, quiz.about(alone, f).items.toSet().size)

        val more = model(*listOf("1", "1a", "1b", "2", "3", "5").mapIndexed { i, id -> e(Kind.SEEN, i.toLong(), id) }.toTypedArray())
        val plan = quiz.about(more, f)
        assertTrue(plan.items.size in 3..5)
        assertTrue(plan.items.map { it.fact }.containsAll(listOf("1", "1a", "1b")))
        plan.items.forEach { assertTrue(more.seen(it.fact)) }
    }

    @Test fun `another question the next time, and the answers in another order`() {
        val quiz = Quiz(Random(1))
        val m = model(e(Kind.SEEN, 0), e(Kind.ANSWER, 1, ok = true, q = 0, ctx = Context.ONDEMAND))
        assertEquals(1, quiz.about(m, f).items.first().question)
        val spots = List(200) { (quiz.ask(f.questions[0]) as Asked.Choice).right }
        assertEquals(setOf(0, 1, 2, 3), spots.toSet())
    }

    @Test fun `estimates count when they are close`() {
        val q = Question.Estimate("Hoeveel?", 206.0, 50.0, 500.0, "botten", null)
        assertTrue(Quiz.close(q, 206.0) && Quiz.close(q, 230.0))
        assertFalse(Quiz.close(q, 300.0))
        val year = Question.Estimate("Wanneer?", 1969.0, 1900.0, 2000.0, "", null)
        assertTrue(Quiz.close(year, 1975.0))
        assertFalse(Quiz.close(year, 1950.0))
    }

    @Test fun `the slider gives round numbers`() {
        val botten = Asked.Estimate(Question.Estimate("Hoeveel?", 206.0, 1.0, 500.0, "botten", null))
        assertEquals(2.0, botten.step, 0.0)
        assertEquals(1.0, botten.at(0.0), 0.0)
        assertEquals(250.0, botten.at(0.5), 0.0)
        assertEquals(2.0, botten.nudge(1.0, up = true), 0.0)
        assertEquals(248.0, botten.nudge(250.0, up = false), 0.0)
        assertEquals(500.0, botten.nudge(500.0, up = true), 0.0)
        assertEquals("500 botten", botten.show(500.0))

        val liter = Asked.Estimate(Question.Estimate("Hoeveel?", 8.5, 0.5, 50.0, "liter", null))
        assertEquals(0.2, liter.step, 1e-9)
        assertEquals("8,4 liter", liter.show(liter.at(0.16)))
        assertEquals("8,6 liter", liter.show(liter.nudge(liter.at(0.16), up = true)))
        assertEquals("30.000 tanden", Asked.Estimate(Question.Estimate("", 30_000.0, 100.0, 50_000.0, "tanden", null)).show(30_000.0))
        assertEquals("1969", Asked.Estimate(Question.Estimate("", 1969.0, 1900.0, 2000.0, "", null)).show(1969.0))
    }

    @Test fun `deeper and broader lead somewhere, and never back into the trail`() {
        val picker = Picker(Random(1))
        val p = Player(catalog, react = { null })
        p.log(Kind.SEEN, "1")
        val trail = mutableListOf("1")
        var at = f
        repeat(8) {
            val step = picker.deeper(p.model, at, trail)
            assertNotNull(step)
            assertFalse(step!!.fact.id in trail)
            trail += step.fact.id
            p.log(Kind.SEEN, step.fact.id)
            at = step.fact
        }
        assertEquals(listOf("1", "1a", "1b"), trail.take(3))
        val broader = picker.broader(p.model, f, trail)!!
        assertTrue(broader.fact.id in f.broader.map { it.id })
        assertEquals("verband", broader.via)
    }

    @Test fun `what came by without a look waits until the rest has been`() {
        val picker = Picker(Random(1))
        val model = Model.of(catalog, Reader(), emptyList())
        val skip = catalog.facts.map { it.id }.drop(3).toSet()
        repeat(20) { assertTrue(picker.next(model, Sim.START, skip)!!.fact.id !in skip) }
        assertTrue(picker.next(model, Sim.START, catalog.facts.map { it.id }) != null)
    }

    @Test fun `children only get what is meant for them`() {
        val c = Catalog(catalog.categories, listOf(Sim.fact("1", "taal", "taal-0", 1, listOf("1a"), listOf(Broader("2", "x"))), Sim.fact("1a", "taal", "taal-0", 1, age = 12), Sim.fact("2", "taal", "taal-1", 1, age = 14)))
        val m = Model(c, Reader(AgeGroup.CHILD))
        val picker = Picker(Random(1))
        assertEquals("1", picker.next(m, 0)!!.fact.id)
        assertNull(picker.deeper(m, c["1"]!!, listOf("1")))
        assertNull(picker.broader(m, c["1"]!!, listOf("1")))
    }

    @Test fun `days in a row`() {
        val events = listOf(0L, 1L, 2L, 4L).map { e(Kind.SEEN, it * day) }
        fun streak(now: Long) = Insight.of(Model.of(catalog, Reader(), events), events, Sim.START + now, ZoneOffset.UTC).streak
        assertEquals(3, streak(2 * day))
        assertEquals(3, streak(3 * day))
        assertEquals(1, streak(4 * day))
        assertEquals(0, streak(7 * day))
    }

    @Test fun `events survive the space shared with Tep`() {
        val p = Player(catalog, react = { Kind.KNEW }, knows = { it.difficulty < 3 }).play(400)
        val docs = Docs.days("phone-ab12", Event.PHONE, p.events, 0) { "2026-12-31T00:00:00.000Z" }
        assertTrue(docs.size > 1)
        assertEquals(p.events.toSet(), Docs.events(docs).toSet())
        // Only the days with something new go up again.
        val some = Docs.days("phone-ab12", Event.PHONE, p.events, p.events.last().at - 1) { "x" }
        assertEquals(1, some.size)
        val profile = Docs.profile("Sam", Reader(AgeGroup.TEEN, setOf("taal"), 50), "x")
        assertEquals(Reader(AgeGroup.TEEN, setOf("taal"), 50), Docs.reader(profile))
    }
}
