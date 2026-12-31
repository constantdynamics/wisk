package nl.constantdynamics.wisk.kern

import kotlin.math.exp
import kotlin.math.pow

/** What is known about somebody and one fact. The first three are what they say or saw, the last three were tested. */
enum class Knowledge(val label: String) {
    NEW("Nieuw"),
    SEEN("Gezien"),
    CLAIMED("Wist je al"),
    MASTERED("Zit erin"),
    SHAKY("Wankelt nog"),
    MISSED("Nog niet");

    val tested: Boolean get() = this >= MASTERED
}

/** Everything about one fact that follows from the events. */
class FactState {
    var seen = 0; internal set
    var lastSeen = 0L; internal set
    var claimed = false; internal set
    var tests = 0; internal set
    var right = 0; internal set
    var lastTest = 0L; internal set
    var lastOk: Boolean? = null; internal set
    /** Good tests in a row, more or less: how long it takes to come back ([Weights.BOXES]). */
    var box = 0; internal set
    /** Question → when it was last asked. */
    val asked = HashMap<Int, Long>()

    val knowledge: Knowledge
        get() = when {
            tests > 0 && box >= Weights.MASTERED_BOX -> Knowledge.MASTERED
            tests > 0 && box > 0 -> Knowledge.SHAKY
            tests > 0 -> Knowledge.MISSED
            claimed -> Knowledge.CLAIMED
            seen > 0 -> Knowledge.SEEN
            else -> Knowledge.NEW
        }

    /** When it is time to ask it again. */
    val due: Long get() = if (tests == 0) Long.MAX_VALUE else lastTest + if (box == 0) 0 else Weights.BOXES[minOf(box, Weights.BOXES.size) - 1] * DAY

    internal fun test(ok: Boolean, at: Long) {
        val same = tests > 0 && at - lastTest < Weights.SAME_TEST.toMillis()
        when {
            !ok -> box = if (box > 2) 1 else 0
            // Knew it before, and proved it: that is more than remembering what was on screen a minute ago.
            tests == 0 -> box = if (claimed) Weights.MASTERED_BOX else 1
            same && lastOk == true -> Unit
            same -> box = maxOf(box, 1)
            else -> box = minOf(box + 1, Weights.BOXES.size)
        }
        tests++
        if (ok) right++
        lastTest = at
        lastOk = ok
    }

    private companion object {
        const val DAY = 86_400_000L
    }
}

/** Interest that fades: a value at a moment. */
class Interest {
    private var value = 0.0
    private var at = 0L

    fun at(now: Long): Double = value * 0.5.pow(maxOf(0L, now - at).toDouble() / Weights.INTEREST_HALF_LIFE.toMillis())

    internal fun add(delta: Double, now: Long) {
        value = at(now) + delta
        at = maxOf(at, now)
    }

    /** Part of the way down to [target]; never up. However often it happens, it stops there. */
    internal fun sink(target: Double, part: Double, now: Long) {
        val v = at(now)
        if (v > target) add((target - v) * part, now)
    }
}

/** The level in one category, and how far "wist ik al" can be trusted there. */
class Level(internal var rating: Double) {
    val value: Double get() = rating
    var answers = 0; internal set
    var claimsTested = 0; internal set
    var claimsRight = 0; internal set
    val interest = Interest()

    /** The part of the tested claims that held up, starting from the benefit of the doubt. */
    val trust: Double get() = (claimsRight + Weights.CLAIM_PRIOR_RIGHT) / (claimsTested + Weights.CLAIM_PRIOR_ALL)
}

/**
 * What the app knows about one reader, computed from their events. Knowledge ([Kind.KNEW], [Kind.ANSWER]) moves the level;
 * interest ([Kind.DEEPER], [Kind.BROADER], [Kind.ASK], [Kind.OTHER]) moves how often something comes up. The two never mix.
 */
class Model(val catalog: Catalog, val reader: Reader) {
    private val facts = HashMap<String, FactState>()
    private val levels = HashMap<String, Level>()
    private val topics = HashMap<String, Interest>()
    private val recent = ArrayList<String>()

    /** Facts shown since the last quiz that came by itself. */
    var sinceQuiz = 0; private set
    /** How many times a fact was shown (looking one up again does not count). */
    var shown = 0; private set
    private var last = Long.MIN_VALUE
    /** Choices made, and how many of those were "iets anders". */
    private var choices = 0
    private var others = 0

    fun state(id: String): FactState = facts[id] ?: NONE
    fun knowledge(id: String): Knowledge = state(id).knowledge
    fun seen(id: String): Boolean = state(id).seen > 0
    val seenIds: Set<String> get() = facts.filterValues { it.seen > 0 }.keys

    fun level(category: String): Level = levels.getOrPut(category) { Level(reader.age.start) }
    fun topicInterest(f: Fact, now: Long): Double = topics[key(f)]?.at(now) ?: 0.0

    /** The last facts shown, the newest last. */
    fun recent(n: Int): List<Fact> = recent.takeLast(n).mapNotNull { catalog[it] }

    /** The chance that this reader knows [f] without a hint, by their level in its category. */
    fun chance(f: Fact): Double = expected(level(f.category).rating, Weights.factRating(f.difficulty))

    /** How much more (or less) often [f] comes up than something neutral. */
    fun taste(f: Fact, now: Long): Double = factor(topicInterest(f, now) + level(f.category).interest.at(now))

    /** The same for a whole category, as if its topics are liked just as much. */
    fun liking(category: String, now: Long): Double = factor(2 * level(category).interest.at(now))

    private fun factor(interest: Double) = exp(Weights.INTEREST_SLOPE * interest).coerceIn(Weights.INTEREST_MIN, Weights.INTEREST_MAX)

    /** True when [e] can be added to what is there; otherwise start over with [of] (something was undone, or arrived late). */
    fun follows(e: Event): Boolean = e.kind != Kind.UNDO && e.at >= last

    fun add(e: Event) {
        last = maxOf(last, e.at)
        // Facts that left the catalog still count for the quiz, but there is nothing to learn about them.
        val fact = e.fact?.let { catalog[it] }
        // Somebody who nearly always taps "iets anders" to go on does not dislike everything: the more usual it is for
        // them, the less it says.
        val usual = (others + Weights.OTHER_PRIOR * Weights.OTHER_PRIOR_ALL) / (choices + Weights.OTHER_PRIOR_ALL)
        when (e.kind) {
            Kind.OTHER -> { choices++; others++ }
            Kind.KNEW, Kind.DEEPER, Kind.BROADER, Kind.ASK -> choices++
            else -> Unit
        }
        when (e.kind) {
            Kind.SEEN -> {
                e.fact?.let { id ->
                    val s = facts.getOrPut(id) { FactState() }
                    s.seen++
                    s.lastSeen = e.at
                    if (e.context != Context.BACK) {
                        recent += id
                        if (recent.size > RECENT) recent.removeAt(0)
                        shown++
                        sinceQuiz++
                    }
                }
            }
            Kind.KNEW -> fact?.let {
                facts.getOrPut(it.id) { FactState() }.claimed = true
                val level = level(it.category)
                val trust = ((level.trust - 0.4) / 0.35).coerceIn(0.1, 1.0)
                level.rating += Weights.K_CLAIM * trust * (1 - chance(it))
            }
            Kind.DEEPER -> fact?.let { like(it, Weights.LIKE_DEEPER, e.at) }
            Kind.ASK -> fact?.let { like(it, Weights.LIKE_ASK, e.at) }
            Kind.BROADER -> fact?.let {
                like(it, Weights.LIKE_BROADER, e.at)
                it.broader.mapNotNull { b -> catalog[b.id] }.map { f -> f.category }.toSet().minus(it.category)
                    .forEach { c -> level(c).interest.add(Weights.LIKE_BROADER_NEXT, e.at) }
            }
            Kind.OTHER -> fact?.let {
                val target = Weights.DISLIKE_OTHER * (1 - usual)
                topics.getOrPut(key(it)) { Interest() }.sink(target, Weights.DISLIKE_STEP, e.at)
                level(it.category).interest.sink(target, Weights.DISLIKE_STEP * Weights.CATEGORY_SHARE, e.at)
            }
            Kind.ANSWER -> fact?.let { answer(it, e.ok == true, e.question ?: 0, e.at) }
            Kind.QUIZ -> if (e.context == Context.AUTO) sinceQuiz = 0
            Kind.LATER, Kind.UNDO -> Unit
        }
    }

    private fun like(f: Fact, delta: Double, at: Long) {
        topics.getOrPut(key(f)) { Interest() }.add(delta, at)
        level(f.category).interest.add(delta * Weights.CATEGORY_SHARE, at)
    }

    private fun answer(f: Fact, ok: Boolean, question: Int, at: Long) {
        val s = facts.getOrPut(f.id) { FactState() }
        val level = level(f.category)
        if (s.claimed && s.tests == 0) {
            level.claimsTested++
            if (ok) level.claimsRight++
        }
        val guess = when (f.questions.getOrNull(question)) {
            is Question.TrueFalse -> Weights.GUESS_TRUE_FALSE
            is Question.Estimate -> Weights.GUESS_ESTIMATE
            else -> Weights.GUESS_CHOICE
        }
        val chance = guess + (1 - guess) * chance(f)
        val k = Weights.K_ANSWER * if (level.answers < Weights.EARLY_ANSWERS) Weights.K_EARLY_FACTOR else 1.0
        level.rating = (level.rating + k * ((if (ok) 1.0 else 0.0) - chance)).coerceIn(LOWEST, HIGHEST)
        level.answers++
        s.asked[question] = at
        s.test(ok, at)
    }

    companion object {
        private val NONE = FactState()
        private const val RECENT = 200
        private const val LOWEST = 700.0
        private const val HIGHEST = 1900.0
        private fun key(f: Fact) = f.category + "/" + f.topic

        private fun expected(level: Double, fact: Double): Double = 1 / (1 + 10.0.pow((fact - level) / 400))

        fun of(catalog: Catalog, reader: Reader, events: List<Event>): Model =
            Model(catalog, reader).apply { events.effective().forEach(::add) }
    }
}
