package nl.constantdynamics.wisk.kern

/** Sets the tone, which facts are shown ([oldest] is the highest minimum age) and where somebody starts. */
enum class AgeGroup(val id: String, val label: String, val years: String, val oldest: Int, val start: Double) {
    CHILD("kind", "Kind", "tot en met 11 jaar", 11, Weights.START_CHILD),
    TEEN("tiener", "Tiener", "12 tot en met 17 jaar", 17, Weights.START_TEEN),
    ADULT("volwassen", "Volwassen", "18 jaar en ouder", 99, Weights.START_ADULT);

    companion object {
        fun of(id: String?): AgeGroup = entries.firstOrNull { it.id == id } ?: ADULT
    }
}

/** What the engine has to know about somebody, besides their events. */
data class Reader(
    val age: AgeGroup = AgeGroup.ADULT,
    /** The categories they picked; empty means all of them. */
    val categories: Set<String> = emptySet(),
    /** A quiz after this many facts; 0 is never. */
    val quizEvery: Int = Weights.QUIZ_EVERY,
) {
    fun wants(f: Fact): Boolean = f.minAge <= age.oldest && (categories.isEmpty() || f.category in categories)
    fun mayRead(f: Fact): Boolean = f.minAge <= age.oldest
}
