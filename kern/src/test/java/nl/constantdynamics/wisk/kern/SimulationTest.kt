package nl.constantdynamics.wisk.kern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Hundreds of facts with made-up readers: what the briefing asks of the adaptive engine, in numbers. */
class SimulationTest {
    private val catalog = Sim.catalog()
    private val seeds = 1..12

    private fun share(p: Player, category: String, from: Int = 0) = p.shown.drop(from).run { count { it.fact.category == category }.toDouble() / size }
    private fun Iterable<Player>.mean(f: (Player) -> Double) = map(f).average()

    @Test fun `who knows all of history soon gets harder history`() {
        val players = seeds.map { s ->
            Player(catalog, seed = s, react = { if (it.category == "geschiedenis") Kind.KNEW else null }, knows = { it.category == "geschiedenis" }).play(300)
        }
        fun difficulty(p: Player, category: String, part: List<Pick>) = part.filter { it.fact.category == category }.map { it.fact.difficulty }.average()
        val early = players.mean { difficulty(it, "geschiedenis", it.shown.take(80)) }
        val late = players.mean { difficulty(it, "geschiedenis", it.shown.drop(200)) }
        val others = players.mean { p -> p.shown.drop(200).filter { it.fact.category != "geschiedenis" }.map { it.fact.difficulty }.average() }
        assertTrue("geschiedenis ging van $early naar $late", late > early + 0.8)
        assertTrue("geschiedenis $late, de rest $others", late > others + 0.8)
    }

    @Test fun `who keeps skipping science sees it less, but never not at all`() {
        val players = seeds.map { s -> Player(catalog, seed = s, react = { if (it.category == "wetenschap") Kind.OTHER else null }).play(300) }
        val share = players.mean { share(it, "wetenschap", 100) }
        assertTrue("nog $share", share < 0.6 / Sim.CATEGORIES.size)
        players.forEach { assertTrue(share(it, "wetenschap", 100) > 0) }
    }

    @Test fun `knowing a lot about something does not make it come up more`() {
        // Claims what they know, and taps on for all the rest. That is not a dislike of everything but history.
        val players = seeds.map { s -> Player(catalog, seed = s, react = { if (it.category == "geschiedenis") Kind.KNEW else Kind.OTHER }).play(300) }
        val share = players.mean { share(it, "geschiedenis", 100) }
        assertTrue("$share", share < 1.6 / Sim.CATEGORIES.size)
    }

    @Test fun `who goes deeper on space gets more of it`() {
        val players = seeds.map { s -> Player(catalog, seed = s, react = { if (it.category == "ruimte") Kind.DEEPER else null }).play(200) }
        val share = players.mean { share(it, "ruimte", 50) }
        assertTrue("$share", share > 1.5 / Sim.CATEGORIES.size)
        assertTrue(players.any { p -> p.shown.any { it.why == Why.LIKED && it.fact.category == "ruimte" } })
    }

    @Test fun `never three times in a row the same category`() {
        seeds.forEach { s ->
            val shown = Player(catalog, seed = s, react = { if (it.category == "ruimte") Kind.DEEPER else Kind.OTHER }).play(250).shown
            shown.map { it.fact.category }.windowed(3).forEach { assertTrue(it.toSet().size > 1) }
        }
    }

    @Test fun `one category is enough to keep going`() {
        val p = Player(catalog, Reader(categories = setOf("taal")), react = { null }).play(60)
        assertEquals(60, p.shown.size)
        assertEquals(setOf("taal"), p.shown.map { it.fact.category }.toSet())
    }

    @Test fun `a part is always something else`() {
        val shown = seeds.flatMap { s -> Player(catalog, seed = s, react = { if (it.category == "ruimte") Kind.DEEPER else null }).play(300).shown.drop(Weights.COLD_START) }
        val share = shown.count { it.why == Why.EXPLORE }.toDouble() / shown.size
        assertTrue("$share", share in 0.08..0.16)
    }

    @Test fun `the first facts are broad and easy`() {
        seeds.forEach { s ->
            val p = Player(catalog, seed = s, react = { null }).play(Weights.COLD_START)
            assertEquals(Sim.CATEGORIES.size, p.shown.map { it.fact.category }.toSet().size)
            assertTrue(p.shown.map { it.fact.difficulty }.average() < 2.4)
        }
    }

    @Test fun `who claims everything and proves nothing does not climb`() {
        val honest = Player(catalog, react = { Kind.KNEW }, knows = { true }).play(400)
        val bluff = Player(catalog, react = { Kind.KNEW }, knows = { false }).play(400)
        fun level(p: Player) = Sim.CATEGORIES.map { p.model.level(it).value }.average()
        assertTrue("${level(honest)} en ${level(bluff)}", level(honest) > level(bluff) + 200)
        assertTrue(Sim.CATEGORIES.map { bluff.model.level(it).trust }.average() < 0.6)
        assertTrue(Sim.CATEGORIES.all { honest.model.level(it).trust >= 0.75 })
    }

    @Test fun `facts that fit are known about three out of four times`() {
        val chances = seeds.flatMap { s -> Player(catalog, seed = s, react = { null }).play(200).shown.drop(Weights.COLD_START).map { it.scores.first { x -> x.fact == it.fact }.chance } }
        assertTrue("${chances.average()}", chances.average() in 0.68..0.82)
    }

    @Test fun `nothing comes twice as long as there is something new`() {
        val small = Sim.catalog(10)
        val p = Player(small, react = { null }).play(small.facts.size)
        assertEquals(small.facts.size, p.shown.map { it.fact.id }.toSet().size)
        p.play(5)
        assertTrue(p.shown.takeLast(5).all { it.why == Why.AGAIN })
    }

    @Test fun `an old preference wears off`() {
        val p = Player(catalog, react = { if (it.category == "ruimte") Kind.DEEPER else null }).play(100)
        val f = catalog.inCategory("ruimte").first()
        val today = p.model.taste(f, p.now)
        val later = p.model.taste(f, p.now + 180L * 24 * Sim.HOUR)
        assertTrue("$today, later $later", today > 1.5 && later < 1 + (today - 1) * 0.2)
    }

    @Test fun `the quiz comes by itself after every hundred facts and only asks what was seen`() {
        val p = Player(catalog, react = { if (it.id.length % 2 == 0) Kind.KNEW else null }, knows = { it.difficulty < 3 }).play(350)
        assertEquals(3, p.quizzes.size)
        p.quizzes.forEach { q ->
            assertEquals(Weights.QUIZ_LENGTH, q.items.size)
            assertEquals(q.items.size, q.items.map { it.fact }.toSet().size)
            q.items.forEach { assertTrue(p.model.seen(it.fact)) }
        }
        val insight = Insight.of(p.model, p.events, p.now, java.time.ZoneOffset.UTC)
        assertEquals(30, insight.answers)
        assertTrue(insight.answersRight <= insight.answers)
        assertEquals(50, insight.sinceQuiz)
        assertEquals(350, insight.seen)
    }

    @Test fun `the same seed gives the same facts`() {
        fun ids() = Player(catalog, seed = 7, react = { Kind.DEEPER }).play(60).shown.map { it.fact.id }
        assertEquals(ids(), ids())
    }
}
