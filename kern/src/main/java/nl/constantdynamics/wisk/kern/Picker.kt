package nl.constantdynamics.wisk.kern

import kotlin.math.exp
import kotlin.math.pow
import kotlin.random.Random

enum class Why { GETTING_TO_KNOW, EXPLORE, LIKED, LEVEL, SUBJECT, AGAIN, PLAIN }

/** The parts of one fact's score, for the debug screen: they are multiplied. */
data class Score(val fact: Fact, val chance: Double, val fit: Double, val taste: Double, val variety: Double, val depth: Double) {
    val total: Double get() = fit * taste * variety * depth

    /**
     * What this fact says for its category. How well it fits counts much less here: otherwise the category you love would
     * dry up as soon as you have seen the facts of exactly your level.
     */
    val pull: Double get() = taste * variety * fit.pow(Weights.FIT_ACROSS)
}

data class Pick(val fact: Fact, val why: Why, val scores: List<Score>) {
    /** One line for the reader, or null when there is nothing worth saying. */
    fun label(catalog: Catalog): String? {
        val name = catalog.category(fact.category)?.name ?: return null
        return when (why) {
            Why.GETTING_TO_KNOW, Why.PLAIN -> null
            Why.EXPLORE -> "Eens iets heel anders"
            Why.LIKED -> "Omdat je $name leuk vindt"
            Why.LEVEL -> "Past bij je niveau in $name"
            Why.SUBJECT -> "Meer over iets wat je al zag"
            Why.AGAIN -> "Deze zag je een tijd geleden"
        }
    }
}

/** A next fact along the trail, with what connects it. */
data class Step(val fact: Fact, val via: String?)

/** Chooses what comes next. All chance comes from [random], so a test can repeat it. */
class Picker(private val random: Random = Random.Default) {

    /** [skip]: facts that came by without anybody looking (on Tep). They wait until the rest has been. */
    fun next(model: Model, now: Long, skip: Collection<String> = emptySet()): Pick? {
        val unseen = model.catalog.facts.filter { model.reader.wants(it) && !model.seen(it.id) }
        if (unseen.isEmpty()) return again(model, now)
        val open = unseen.filter { it.id !in skip }.ifEmpty { unseen }
        val cold = model.shown < Weights.COLD_START
        val explore = !cold && random.nextDouble() < Weights.EXPLORE
        val from = when {
            cold -> leastSeen(model, open)
            explore -> somethingElse(model, open, now)
            else -> open
        }
        val scores = score(model, from, now, if (cold) COLD_TARGET else Weights.TARGET_CHANCE)
        val best = shortlist(scores)
        val chosen = draw(best)
        val why = when {
            cold -> Why.GETTING_TO_KNOW
            explore -> Why.EXPLORE
            !chosen.fact.isMain && model.catalog.family(chosen.fact).any { model.seen(it.id) } -> Why.SUBJECT
            chosen.taste > 1.3 -> Why.LIKED
            chosen.fact.difficulty >= 3 && model.level(chosen.fact.category).value > model.reader.age.start + 100 -> Why.LEVEL
            else -> Why.PLAIN
        }
        return Pick(chosen.fact, why, best)
    }

    /** Everything was seen: what was longest ago comes back, and what is mastered last. */
    private fun again(model: Model, now: Long): Pick? {
        val all = model.catalog.facts.filter { model.reader.wants(it) }.ifEmpty { return null }
        val oldest = all.sortedBy { model.state(it.id).lastSeen }.take(maxOf(1, all.size / 3))
        val scores = score(model, oldest, now, Weights.TARGET_CHANCE).map { s ->
            if (model.knowledge(s.fact.id) == Knowledge.MASTERED) s.copy(depth = s.depth * 0.2) else s
        }
        val best = shortlist(scores)
        return Pick(draw(best).fact, Why.AGAIN, best)
    }

    /** The facts of the category that came up least, not the one of the last fact. */
    private fun leastSeen(model: Model, open: List<Fact>): List<Fact> {
        val last = model.recent(1).firstOrNull()?.category
        val byCategory = open.groupBy { it.category }
        val counts = byCategory.keys.associateWith { c -> model.catalog.inCategory(c).count { model.seen(it.id) } }
        val others = counts.filterKeys { it != last }.ifEmpty { counts }
        val least = others.values.min()
        return byCategory.getValue(others.filterValues { it == least }.keys.sorted().random(random))
    }

    /**
     * The facts of a category that came up little. Not always the one seen least: that would keep bringing back what
     * somebody just skipped again and again, so a dislike counts here too.
     */
    private fun somethingElse(model: Model, open: List<Fact>, now: Long): List<Fact> {
        val last = model.recent(1).firstOrNull()?.category
        val byCategory = open.groupBy { it.category }
        val some = byCategory.keys.filter { it != last }.ifEmpty { byCategory.keys.toList() }.sorted()
        val weights = some.associateWith { c -> minOf(1.0, model.liking(c, now)) / (1 + model.catalog.inCategory(c).count { model.seen(it.id) }) }
        return byCategory.getValue(weighted(some) { weights.getValue(it) })
    }

    fun score(model: Model, facts: List<Fact>, now: Long, target: Double): List<Score> {
        val recent = model.recent(Weights.SUBJECT_MEMORY)
        val last = recent.lastOrNull()
        val twice = recent.size > 1 && recent[recent.size - 2].category == last?.category
        val subjects = recent.mapTo(HashSet()) { it.root }
        val onlyOne = facts.all { it.category == last?.category }
        return facts.map { f ->
            val chance = model.chance(f)
            var variety = 1.0
            if (last != null) {
                if (!onlyOne && f.category == last.category) variety *= if (twice) Weights.SAME_CATEGORY_TWICE else Weights.SAME_CATEGORY
                if (recent.takeLast(3).any { it.category == f.category && it.topic == f.topic }) variety *= Weights.SAME_TOPIC
                if (f.root in subjects) variety *= Weights.SAME_SUBJECT
            }
            val depth = when {
                f.isMain -> 1.0
                model.seen(f.root) -> Weights.DEEPER_AFTER_MAIN
                else -> Weights.DEEPER_BEFORE_MAIN
            }
            Score(f, chance, fit(chance, target), model.taste(f, now), variety, depth)
        }
    }

    private fun fit(chance: Double, target: Double): Double =
        maxOf(Weights.FIT_MIN, exp(-((chance - target) / Weights.TARGET_WIDTH).pow(2)))

    /** The best few of every category, the best category first. */
    private fun shortlist(scores: List<Score>): List<Score> = scores.groupBy { it.fact.category }.values
        .map { it.sortedByDescending(Score::total).take(Weights.BEST_PER_CATEGORY) }
        .sortedByDescending { few -> few.sumOf(Score::pull) / few.size }.flatten()

    /**
     * First a category, then one of its facts, both by weight. In one go, a category with many facts left would come up
     * more than one you like better.
     */
    private fun draw(shortlist: List<Score>): Score {
        val categories = shortlist.groupBy { it.fact.category }.values.toList()
        val some = weighted(categories) { few -> few.sumOf(Score::pull) / few.size }
        return weighted(some, Score::total)
    }

    private fun <T> weighted(items: List<T>, weight: (T) -> Double): T {
        val sum = items.sumOf(weight)
        if (sum <= 0) return items.random(random)
        var x = random.nextDouble() * sum
        for (i in items) {
            x -= weight(i)
            if (x < 0) return i
        }
        return items.last { weight(it) > 0 }
    }

    // ---- along the trail ------------------------------------------------------------------------

    /** "Dieper": the rest of this subject, what was not seen first, and after that a harder fact on the same topic. */
    fun deeper(model: Model, from: Fact, trail: Collection<String>): Step? {
        val family = model.catalog.deeper(from).filter { model.reader.mayRead(it) && it.id !in trail }
        family.filter { !model.seen(it.id) }.minByOrNull { it.id }?.let { return Step(it, null) }
        val harder = model.catalog.inCategory(from.category)
            .filter { it.topic == from.topic && it.root != from.root && model.reader.mayRead(it) && it.id !in trail && !model.seen(it.id) }
        if (harder.isNotEmpty()) {
            val level = harder.filter { it.difficulty >= from.difficulty }.ifEmpty { harder }.minOf { maxOf(it.difficulty, from.difficulty) }
            val pool = harder.filter { it.difficulty == level }.ifEmpty { harder }
            return Step(pool.filter { it.isMain }.ifEmpty { pool }.random(random), "meer over ${from.topic}")
        }
        return family.minByOrNull { model.state(it.id).lastSeen }?.let { Step(it, null) }
    }

    /** "Breder": a related fact, what was not seen first, and after that something else from the same category. */
    fun broader(model: Model, from: Fact, trail: Collection<String>): Step? {
        val linked = from.broader.mapNotNull { b -> model.catalog[b.id]?.let { Step(it, b.via) } }
            .filter { model.reader.mayRead(it.fact) && it.fact.id !in trail }
        linked.filter { !model.seen(it.fact.id) }.randomOrNull(random)?.let { return it }
        val near = model.catalog.inCategory(from.category)
            .filter { it.isMain && it.root != from.root && it.topic != from.topic && model.reader.mayRead(it) && it.id !in trail && !model.seen(it.id) }
        near.randomOrNull(random)?.let { return Step(it, "ook uit ${model.catalog.category(from.category)?.name}") }
        return linked.minByOrNull { model.state(it.fact.id).lastSeen }
    }

    private companion object {
        /** The first facts are a bit easier than what comes after. */
        const val COLD_TARGET = 0.85
    }
}
