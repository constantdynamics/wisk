package nl.constantdynamics.wisk.kern

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The facts that ship with the app. tools/content.mjs is stricter and also looks everything up in its source. */
class ContentTest {
    private val catalog = Catalog.bundled.load()
    private val facts = catalog.facts
    private fun flat(s: String) = s.lowercase().filter { it.isLetterOrDigit() }

    @Test fun `there is enough of it`() {
        assertTrue(facts.count { it.isMain } >= 300)
        assertTrue(catalog.categories.size in 10..12)
        for (c in catalog.categories) assertTrue(c.name, catalog.inCategory(c.id).count { it.isMain } >= 10)
    }

    @Test fun `every id is there once, and every relation leads somewhere`() {
        assertEquals(facts.size, facts.map { it.id }.toSet().size)
        for (f in facts) {
            assertTrue(f.id, f.isMain || catalog[f.root] != null)
            assertTrue(f.id, f.deeper.size in 1..3 && f.deeper.all { catalog[it] != null && it != f.id })
            assertTrue(f.id, f.broader.size in 2..3 && f.broader.all { catalog[it.id] != null && it.id != f.id && it.via.isNotBlank() })
            if (f.isMain) assertTrue(f.id, f.deeper.size >= 2)
            assertTrue(f.id, f.topic in catalog.category(f.category)!!.topics)
        }
    }

    @Test fun `every fact has a source, a date and numbers that make sense`() {
        for (f in facts) {
            assertTrue(f.id, f.sourceTitle.isNotBlank() && f.sourceUrl.startsWith("https://"))
            assertTrue(f.id, Regex("""\d{4}-\d{2}-\d{2}""").matches(f.checked))
            assertTrue(f.id, f.difficulty in 1..5 && f.minAge in 6..18)
            assertTrue(f.id, f.text.isNotBlank() && f.why.isNotBlank())
        }
    }

    @Test fun `no fact and no question is there twice`() {
        assertEquals(emptyList<String>(), facts.groupBy { flat(it.text) }.filterValues { it.size > 1 }.values.flatten().map { it.id })
        val questions = facts.flatMap { f -> f.questions.map { f.id to flat(it.text) } }
        assertEquals(emptyList<String>(), questions.groupBy { it.second }.filterValues { it.size > 1 }.values.flatten().map { it.first })
    }

    @Test fun `every fact can be asked in at least two ways`() {
        for (f in facts) {
            assertTrue(f.id, f.questions.size >= 2)
            for (q in f.questions) when (q) {
                is Question.Choice -> assertEquals(f.id, 4, (q.wrong + q.right).map { it.trim().lowercase() }.toSet().size)
                is Question.TrueFalse -> assertTrue(f.id, q.text.isNotBlank())
                is Question.Estimate -> {
                    assertTrue(f.id, q.min < q.answer && q.answer < q.max)
                    // Leaving the slider where it starts must not be right more often than by accident.
                    assertTrue("${f.id}: het midden is al goed", !Quiz.close(q, (q.min + q.max) / 2))
                    val asked = Asked.Estimate(q)
                    assertTrue(f.id, Quiz.close(q, asked.at((q.answer - q.min) / (q.max - q.min))))
                }
            }
        }
    }

    @Test fun `there is something for everybody, in every category`() {
        for (age in AgeGroup.entries) for (c in catalog.categories) {
            val reader = Reader(age, setOf(c.id))
            assertTrue("${c.id} voor $age", facts.count { reader.wants(it) } >= 25)
        }
    }

    @Test fun `true and not true are both worth a guess`() {
        val answers = facts.flatMap { it.questions }.filterIsInstance<Question.TrueFalse>().map { it.answer }
        assertTrue(answers.count { it }.toDouble() / answers.size in 0.4..0.6)
    }
}
