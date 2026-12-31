package nl.constantdynamics.wisk.kern

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** How somebody is doing in one category, for the progress screen. */
data class CategoryInsight(
    val category: Category,
    /** Facts there are for this reader. */
    val total: Int,
    val seen: Int,
    /** Of those: said to be known, whether tested or not. */
    val claimed: Int,
    val tested: Int,
    val mastered: Int,
    val claimsTested: Int,
    val claimsRight: Int,
    /** 1 to 5, like the difficulty of the facts that fit now. */
    val level: Int,
) {
    /** The part of what was seen that was tested and stuck; null as long as nothing was seen. */
    val mastery: Double? get() = if (seen == 0) null else mastered.toDouble() / seen

    /** The part of the claims that held up; null as long as too few were tested to say anything. */
    val claimTrust: Double? get() = if (claimsTested < MIN_CLAIMS) null else claimsRight.toDouble() / claimsTested

    companion object {
        const val MIN_CLAIMS = 3
    }
}

data class Insight(
    val categories: List<CategoryInsight>,
    val seen: Int,
    val claimed: Int,
    val tested: Int,
    val mastered: Int,
    /** Good answers and all answers: attempts, not facts, so it never gets above everything. */
    val answersRight: Int,
    val answers: Int,
    val claimsTested: Int,
    val claimsRight: Int,
    /** Days in a row with at least one fact, up to and including today or yesterday. */
    val streak: Int,
    val sinceQuiz: Int,
) {
    companion object {
        fun of(model: Model, events: List<Event>, now: Long, zone: ZoneId): Insight {
            val cats = model.catalog.categories.map { c ->
                val facts = model.catalog.inCategory(c.id).filter { model.reader.mayRead(it) }
                val level = model.level(c.id)
                CategoryInsight(
                    category = c,
                    total = facts.size,
                    seen = facts.count { model.seen(it.id) },
                    claimed = facts.count { model.state(it.id).claimed },
                    tested = facts.count { model.state(it.id).tests > 0 },
                    mastered = facts.count { model.knowledge(it.id) == Knowledge.MASTERED },
                    claimsTested = level.claimsTested,
                    claimsRight = level.claimsRight,
                    level = fitting(level.value),
                )
            }
            val real = events.effective()
            val answers = real.filter { it.kind == Kind.ANSWER }
            return Insight(
                categories = cats,
                seen = cats.sumOf { it.seen },
                claimed = cats.sumOf { it.claimed },
                tested = cats.sumOf { it.tested },
                mastered = cats.sumOf { it.mastered },
                answersRight = answers.count { it.ok == true },
                answers = answers.size,
                claimsTested = cats.sumOf { it.claimsTested },
                claimsRight = cats.sumOf { it.claimsRight },
                streak = streak(real, now, zone),
                sinceQuiz = model.sinceQuiz,
            )
        }

        /** The difficulty whose facts somebody at [rating] knows about three out of four of. */
        private fun fitting(rating: Double): Int = (1..5).minBy { d -> kotlin.math.abs(Weights.factRating(d) - (rating - 190)) }

        private fun streak(events: List<Event>, now: Long, zone: ZoneId): Int {
            fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
            val days = events.mapTo(HashSet()) { day(it.at) }
            var d = day(now)
            if (d !in days) d = d.minusDays(1)
            var n = 0
            while (d in days) {
                n++
                d = d.minusDays(1)
            }
            return n
        }
    }
}
