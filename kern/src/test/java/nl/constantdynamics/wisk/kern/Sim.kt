package nl.constantdynamics.wisk.kern

import kotlin.random.Random

/** A made-up catalog and made-up readers, to see what the engine does over hundreds of facts. */
object Sim {
    val CATEGORIES = listOf("geschiedenis", "ruimte", "wetenschap", "dieren", "taal", "sport")
    const val HOUR = 3_600_000L
    const val START = 1_780_000_000_000L

    /** [perCategory] main facts for each category, over four topics and all difficulties, each with two deeper facts. */
    fun catalog(perCategory: Int = 60): Catalog {
        val cats = CATEGORIES.map { c -> Category(c, c.replaceFirstChar(Char::uppercase), List(4) { "$c-$it" }) }
        val total = perCategory * cats.size
        var n = 0
        val facts = cats.flatMap { c ->
            List(perCategory) { i ->
                val id = ++n
                val d = 1 + i % 5
                val broader = listOf(1 + (id + perCategory) % total, 1 + (id + 2 * perCategory) % total).map { Broader("$it", "verband") }
                val family = listOf("$id", "${id}a", "${id}b")
                family.map { f ->
                    fact(f, c.id, c.topics[i % 4], if (f == "$id") d else minOf(5, d + 1), family.drop(1) - f, broader)
                }
            }.flatten()
        }
        return Catalog(cats, facts)
    }

    fun fact(id: String, cat: String, topic: String, d: Int, deeper: List<String> = emptyList(), broader: List<Broader> = emptyList(), age: Int = 6) = Fact(
        id, cat, topic, d, age, "Feitje $id.", "Uitleg $id.", "Bron", "https://example.org", "2026-12-31", deeper, broader,
        listOf(Question.Choice("Vraag $id?", "goed", listOf("a", "b", "c"), null), Question.TrueFalse("Bewering $id.", false, null)),
    )
}

/** Plays with the engine: shows facts, reacts the way [react] says and answers quizzes the way [knows] says. */
class Player(
    val catalog: Catalog,
    val reader: Reader = Reader(),
    seed: Int = 1,
    val react: (Fact) -> Kind?,
    val knows: (Fact) -> Boolean = { false },
) {
    val random = Random(seed)
    val picker = Picker(random)
    val quiz = Quiz(random)
    val events = ArrayList<Event>()
    val model = Model(catalog, reader)
    val shown = ArrayList<Pick>()
    val quizzes = ArrayList<QuizPlan>()
    var now = Sim.START

    fun log(kind: Kind, fact: String? = null, ok: Boolean? = null, question: Int? = null, context: String? = null) {
        val e = Event("e%06d".format(events.size), now++, kind, fact, ok, question, context)
        events += e
        model.add(e)
    }

    fun play(facts: Int): Player {
        repeat(facts) {
            val pick = picker.next(model, now) ?: return this
            shown += pick
            log(Kind.SEEN, pick.fact.id, context = Context.PICKED)
            react(pick.fact)?.let { log(it, pick.fact.id) }
            if (quiz.ready(model)) take(quiz.auto(model, now))
            now += Sim.HOUR / 6
        }
        return this
    }

    fun take(plan: QuizPlan) {
        quizzes += plan
        plan.items.forEach { log(Kind.ANSWER, it.fact, ok = knows(catalog[it.fact]!!), question = it.question, context = plan.context) }
        log(Kind.QUIZ, context = plan.context)
    }
}
