package nl.constantdynamics.wisk.kern

import java.time.Duration

/** Every number the engine is tuned with, in one place. The tests with simulated readers say what they are for. */
object Weights {
    // ---- level (an Elo rating per category: facts have one too, and the difference gives the chance of knowing) ----

    /** The rating of a fact: difficulty 1 is 850, difficulty 5 is 1450. */
    fun factRating(difficulty: Int): Double = 700.0 + 150.0 * difficulty

    /** Where somebody starts: about three out of four of the easiest facts for a child, of difficulty 2 for an adult. */
    const val START_CHILD = 1040.0
    const val START_TEEN = 1120.0
    const val START_ADULT = 1200.0

    /** How far one answer, and one "wist ik al", can move the level. Tested counts more than claimed. */
    const val K_ANSWER = 64.0
    const val K_CLAIM = 40.0

    /** The first answers in a category move the level more, so it finds its place quickly. */
    const val K_EARLY_FACTOR = 1.5
    const val EARLY_ANSWERS = 8

    /** What you would get right by guessing. */
    const val GUESS_CHOICE = 0.25
    const val GUESS_TRUE_FALSE = 0.5
    const val GUESS_ESTIMATE = 0.2

    /** "Wist ik al" is trusted as if it had already held up this many times out of that many. */
    const val CLAIM_PRIOR_RIGHT = 3.0
    const val CLAIM_PRIOR_ALL = 4.0

    // ---- interest (0 is neutral) ----

    const val LIKE_DEEPER = 1.0
    const val LIKE_ASK = 0.8
    const val LIKE_BROADER = 0.6
    /** "Breder" also says something small about where it leads. */
    const val LIKE_BROADER_NEXT = 0.2
    /**
     * "Iets anders" brings interest down to this, and each time by this part of the way. It is multiplied by how unusual
     * the choice is for this reader: who always taps it to go on, says nothing with it.
     */
    const val DISLIKE_OTHER = -3.2
    const val DISLIKE_STEP = 0.2
    /** Before we know somebody: as if this part of that many choices was "iets anders". */
    const val OTHER_PRIOR = 0.2
    const val OTHER_PRIOR_ALL = 10.0
    /** A category hears this much of what its topic hears. */
    const val CATEGORY_SHARE = 0.6
    /** After this long an old preference counts half. */
    val INTEREST_HALF_LIFE: Duration = Duration.ofDays(30)
    /** From interest to how much more or less often: e^(slope × interest), between these two. The lowest is never zero. */
    const val INTEREST_SLOPE = 0.5
    const val INTEREST_MIN = 0.15
    const val INTEREST_MAX = 5.0

    // ---- choosing the next fact ----

    /** The chance of knowing it that we aim for, and how strict we are about that. */
    const val TARGET_CHANCE = 0.75
    const val TARGET_WIDTH = 0.2
    /** A fact far off your level still has this much of a chance. */
    const val FIT_MIN = 0.03
    /** How much of that counts when choosing between categories instead of within one (a power: 0 is nothing, 1 is all). */
    const val FIT_ACROSS = 0.25

    /** The same category as the last fact, as the last two, and the same topic or subject as one of the last few. */
    const val SAME_CATEGORY = 0.4
    const val SAME_CATEGORY_TWICE = 0.0
    const val SAME_TOPIC = 0.7
    const val SAME_SUBJECT = 0.02
    const val SUBJECT_MEMORY = 12

    /** A deeper fact on its own, before and after its main fact was seen. */
    const val DEEPER_BEFORE_MAIN = 0.15
    const val DEEPER_AFTER_MAIN = 0.7

    /** This part of the facts comes from the categories seen least. */
    const val EXPLORE = 0.12
    /** The first facts are broad (all categories in turn) and easy. */
    const val COLD_START = 15
    /** Drawn, by weight, from this many of the best of every category. */
    const val BEST_PER_CATEGORY = 8

    // ---- quizzes ----

    const val QUIZ_EVERY = 100
    const val QUIZ_LENGTH = 10
    const val QUIZ_MIN = 5
    /** At most this many of a quiz from one reason (untested claims, mistakes, repetition), as long as others have some. */
    const val QUIZ_CLAIMS = 5
    const val QUIZ_MISTAKES = 3
    const val QUIZ_DUE = 3
    const val ASK_MIN = 3
    const val ASK_MAX = 5
    /** An estimate counts when it is this close, as a part of the slider. */
    const val ESTIMATE_RANGE = 0.08

    // ---- repetition ----

    /** After the n-th good answer in a row a fact comes back after this many days. */
    val BOXES = listOf(1, 4, 10, 25, 60, 150)
    /** Two answers within this time are one test: right twice in a row in the same quiz proves nothing new. */
    val SAME_TEST: Duration = Duration.ofHours(12)
    /** From this box on a fact counts as mastered. */
    const val MASTERED_BOX = 2
}
