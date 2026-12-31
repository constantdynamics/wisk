package nl.constantdynamics.wisk.kern

import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.random.Random

/** A question of a quiz: which one of which fact. */
data class QuizItem(val fact: String, val question: Int)

data class QuizPlan(val context: String, val items: List<QuizItem>)

/** A question as it is on screen, with the answers in the order they are shown. */
sealed interface Asked {
    val question: Question
    /** The right answer, as the reader reads it. */
    val answer: String

    data class Choice(override val question: Question.Choice, val options: List<String>) : Asked {
        val right: Int get() = options.indexOf(question.right)
        override val answer: String get() = question.right
    }
    data class TrueFalse(override val question: Question.TrueFalse) : Asked {
        override val answer: String get() = if (question.answer) "Waar" else "Niet waar"
    }
    data class Estimate(override val question: Question.Estimate) : Asked {
        override val answer: String get() = show(question.answer)
        /** What the slider moves by: a round number, about a hundredth of its length. */
        val step: Double
            get() = question.run {
                val whole = listOf(answer, min, max).all { it % 1.0 == 0.0 }
                STEPS.lastOrNull { it <= (max - min) / 100 * 1.001 && (!whole || it >= 1) } ?: if (whole) 1.0 else STEPS.first()
            }

        /** The value for a place on the slider, 0 to 1: always round, except for the ends. */
        fun at(place: Double): Double = question.run {
            when {
                place <= 0 -> min
                place >= 1 -> max
                else -> ((min + (max - min) * place) / step).roundToLong().let { (it * step).coerceIn(min, max) }
            }
        }

        /** One step up or down, for the buttons next to the slider. */
        fun nudge(value: Double, up: Boolean): Double {
            val n = value / step
            val next = if (up) floor(n + 1e-6) + 1 else ceil(n - 1e-6) - 1
            return (next * step).coerceIn(question.min, question.max)
        }

        /** "1.500 eitjes", "8,5 liter"; a year (no unit) stays 1969. */
        fun show(value: Double): String {
            val decimals = if (value % 1.0 == 0.0) 0 else if (value * 10 % 1.0 < 1e-6 || value * 10 % 1.0 > 1 - 1e-6) 1 else 2
            val symbols = DecimalFormatSymbols(Locale.ROOT).apply { groupingSeparator = '.'; decimalSeparator = ',' }
            val pattern = if (question.unit.isBlank()) "0" else "#,##0"
            val n = DecimalFormat(pattern + if (decimals > 0) "." + "#".repeat(decimals) else "", symbols).format(value)
            return if (question.unit.isBlank()) n else "$n ${question.unit}"
        }

        private companion object {
            val STEPS = listOf(-2, -1, 0, 1, 2, 3, 4, 5, 6, 7).flatMap { e -> listOf(1.0, 2.0, 5.0).map { it * 10.0.pow(e) } }
        }
    }
}

/** One question of a quiz, and whether the answer was right. */
data class QuizStep(val fact: Fact, val index: Int, val asked: Asked, val ok: Boolean? = null)

/** A quiz on its way. */
data class QuizRun(val context: String, val steps: List<QuizStep>, val at: Int = 0) {
    val done: Boolean get() = at >= steps.size
    val current: QuizStep? get() = steps.getOrNull(at)
    val right: Int get() = steps.count { it.ok == true }
    val answered: Int get() = steps.count { it.ok != null }

    fun answered(ok: Boolean): QuizRun = copy(steps = steps.mapIndexed { i, s -> if (i == at) s.copy(ok = ok) else s })
}

/** Plans quizzes. Only ever about facts the reader has seen. */
class Quiz(private val random: Random = Random.Default) {

    /** Time for the quiz after every so many facts. */
    fun ready(model: Model): Boolean =
        model.reader.quizEvery > 0 && model.sinceQuiz >= model.reader.quizEvery && testable(model).size >= Weights.QUIZ_MIN

    private fun testable(model: Model): List<Fact> = model.catalog.facts.filter { model.seen(it.id) && it.questions.isNotEmpty() }

    /** Claims that were never tested, then what went wrong, then what is due to come back; the rest is what was only seen. */
    fun auto(model: Model, now: Long, length: Int = Weights.QUIZ_LENGTH): QuizPlan {
        val seen = testable(model).shuffled(random)
        val claims = seen.filter { model.knowledge(it.id) == Knowledge.CLAIMED }
        val mistakes = seen.filter { model.state(it.id).lastOk == false }
        val due = seen.filter { it !in mistakes && model.state(it.id).due <= now }.sortedBy { model.state(it.id).due }
        val untested = seen.filter { model.knowledge(it.id) == Knowledge.SEEN }
        val picked = LinkedHashSet<Fact>()
        picked += claims.take(Weights.QUIZ_CLAIMS)
        picked += mistakes.take(Weights.QUIZ_MISTAKES)
        picked += due.take(Weights.QUIZ_DUE)
        for (f in claims + mistakes + due + untested + seen) if (picked.size < length) picked += f
        return QuizPlan(Context.AUTO, picked.take(length).shuffled(random).map { item(model, it) })
    }

    /** "Stel me vragen hierover": this fact, and what was seen around it. */
    fun about(model: Model, fact: Fact): QuizPlan {
        val catalog = model.catalog
        fun List<Fact>.fresh() = filter { it.id != fact.id && model.seen(it.id) && it.questions.isNotEmpty() }
        val near = (catalog.family(fact) + fact.broader.mapNotNull { catalog[it.id] }).fresh().distinct()
        val rest = catalog.inCategory(fact.category).fresh().filter { it !in near }.sortedWith(compareBy({ it.topic != fact.topic }, { -model.state(it.id).lastSeen }))
        val first = item(model, fact)
        val items = mutableListOf(first)
        items += near.take(Weights.ASK_MAX - 1).map { item(model, it) }
        // Little seen around it yet: ask this fact from every side first, and then go to the rest of the topic.
        if (items.size < Weights.ASK_MIN) items += fact.questions.indices.filter { it != first.question }.map { QuizItem(fact.id, it) }
        if (items.size < Weights.ASK_MIN) items += rest.take(Weights.ASK_MIN - items.size).map { item(model, it) }
        return QuizPlan(Context.ONDEMAND, items.take(Weights.ASK_MAX))
    }

    /** The question of [fact] that was asked longest ago. */
    private fun item(model: Model, fact: Fact): QuizItem {
        val asked = model.state(fact.id).asked
        return QuizItem(fact.id, fact.questions.indices.shuffled(random).minBy { asked[it] ?: 0L })
    }

    /** Null when there is nothing to ask. */
    fun run(catalog: Catalog, plan: QuizPlan): QuizRun? =
        plan.items.mapNotNull { i -> catalog[i.fact]?.let { f -> QuizStep(f, i.question, ask(f.questions[i.question])) } }.takeIf { it.isNotEmpty() }?.let { QuizRun(plan.context, it) }

    internal fun ask(question: Question): Asked = when (question) {
        is Question.Choice -> Asked.Choice(question, (question.wrong + question.right).shuffled(random))
        is Question.TrueFalse -> Asked.TrueFalse(question)
        is Question.Estimate -> Asked.Estimate(question)
    }

    companion object {
        /** Close enough on the slider. Not a part of the answer: ten percent of the year 1989 is two centuries. */
        fun close(q: Question.Estimate, guess: Double): Boolean = abs(guess - q.answer) <= (q.max - q.min) * Weights.ESTIMATE_RANGE
    }
}
