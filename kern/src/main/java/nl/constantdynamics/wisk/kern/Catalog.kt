package nl.constantdynamics.wisk.kern

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

data class Category(val id: String, val name: String, val topics: List<String>)

/** A question as it was written; [Quiz.ask] shuffles the answers. [explanation] is null when the fact itself explains. */
sealed interface Question {
    val text: String
    val explanation: String?

    data class Choice(override val text: String, val right: String, val wrong: List<String>, override val explanation: String?) : Question
    data class TrueFalse(override val text: String, val answer: Boolean, override val explanation: String?) : Question
    data class Estimate(override val text: String, val answer: Double, val min: Double, val max: Double, val unit: String, override val explanation: String?) : Question
}

/** The way from one fact to a related one, with what connects them. */
data class Broader(val id: String, val via: String)

data class Fact(
    val id: String,
    val category: String,
    val topic: String,
    /** 1 (nearly everybody knows it) to 5 (only experts). */
    val difficulty: Int,
    val minAge: Int,
    val text: String,
    val why: String,
    val sourceTitle: String,
    val sourceUrl: String,
    val checked: String,
    val deeper: List<String>,
    val broader: List<Broader>,
    val questions: List<Question>,
) {
    /** The main fact this one belongs to: "12" for "12b" and for "12" itself. */
    val root: String get() = id.trimEnd { it.isLetter() }
    val isMain: Boolean get() = root == id
}

/** Where facts come from. Today that is the file in the app; a second source can be put next to it later. */
fun interface FactSource {
    fun load(): Catalog
}

class Catalog(val categories: List<Category>, val facts: List<Fact>) {
    private val byId = facts.associateBy { it.id }
    private val byRoot = facts.groupBy { it.root }
    private val byCategory = facts.groupBy { it.category }
    private val categoriesById = categories.associateBy { it.id }

    operator fun get(id: String): Fact? = byId[id]
    fun category(id: String): Category? = categoriesById[id]
    fun inCategory(id: String): List<Fact> = byCategory[id].orEmpty()

    /** A main fact and everything that goes deeper on it. */
    fun family(fact: Fact): List<Fact> = byRoot[fact.root].orEmpty()

    fun deeper(fact: Fact): List<Fact> = fact.deeper.mapNotNull { byId[it] }

    companion object {
        /** The facts that ship with the app. */
        val bundled = FactSource {
            val text = Catalog::class.java.classLoader!!.getResourceAsStream("wisk/feitjes.json")!!.use { it.readBytes().toString(Charsets.UTF_8) }
            parse(text)
        }

        fun parse(text: String): Catalog {
            val root = Json.parseToJsonElement(text).jsonObject
            val categories = root.getValue("categories").jsonArray.map { it.jsonObject }.map { c ->
                Category(c.str("id"), c.str("name"), c.getValue("topics").jsonArray.map { it.jsonPrimitive.content })
            }
            val facts = root.getValue("facts").jsonArray.map { it.jsonObject }.map { f ->
                Fact(
                    id = f.str("id"),
                    category = f.str("c"),
                    topic = f.str("t"),
                    difficulty = f.getValue("d").jsonPrimitive.int,
                    minAge = f.getValue("a").jsonPrimitive.int,
                    text = f.str("x"),
                    why = f.str("w"),
                    sourceTitle = f.str("s"),
                    sourceUrl = f.str("u"),
                    checked = f.str("k"),
                    deeper = f.getValue("n").jsonArray.map { it.jsonPrimitive.content },
                    broader = f.getValue("b").jsonArray.map { it.jsonArray }.map { Broader(it[0].jsonPrimitive.content, it[1].jsonPrimitive.content) },
                    questions = f.getValue("q").jsonArray.map { question(it.jsonArray) },
                )
            }
            return Catalog(categories, facts)
        }

        private fun JsonObject.str(k: String) = getValue(k).jsonPrimitive.content
        private fun JsonArray.text(i: Int) = (getOrNull(i) as? JsonPrimitive)?.takeIf { it.isString }?.content

        /** ["mc", question, right, wrong ×3, explanation?], ["tf", claim, true, explanation?], ["est", question, answer, min, max, unit, explanation?]. */
        private fun question(a: JsonArray): Question {
            val ask = a[1].jsonPrimitive.content
            return when (val type = a[0].jsonPrimitive.content) {
                "mc" -> Question.Choice(ask, a.text(2)!!, listOf(a.text(3)!!, a.text(4)!!, a.text(5)!!), a.text(6))
                "tf" -> Question.TrueFalse(ask, a[2].jsonPrimitive.boolean, a.text(3))
                "est" -> Question.Estimate(ask, a.number(2), a.number(3), a.number(4), a.text(5).orEmpty(), a.text(6))
                else -> error("onbekend soort vraag: $type")
            }
        }

        private fun JsonArray.number(i: Int): Double = get(i).jsonPrimitive.let { p ->
            require(p.booleanOrNull == null) { "geen getal: $p" }
            p.doubleOrNull ?: error("geen getal: $p")
        }
    }
}
