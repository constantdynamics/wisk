package nl.constantdynamics.wisk.kern

import java.util.UUID

/** What somebody did. The names go into the database, the backup and the space shared with Tep: never change one. */
enum class Kind(val id: String) {
    /** A fact was on screen. Counts as seen, also when the app was closed without a choice. */
    SEEN("seen"),

    /** "Wist ik al": says something about knowledge, nothing about interest. */
    KNEW("knew"),
    DEEPER("deeper"),
    BROADER("broader"),

    /** "Stel me vragen hierover". */
    ASK("ask"),

    /** "Vertel me iets anders": says something about interest, nothing about knowledge. */
    OTHER("other"),

    /** An answer to a question: [Event.ok] and [Event.question]. */
    ANSWER("answer"),

    /** A quiz was finished: [Event.context] says which kind. */
    QUIZ("quiz"),

    /** The quiz after a hundred facts was put off. */
    LATER("later"),

    /** Takes back the event [Event.ref] ("Terug" after a tap by mistake). The event itself stays in the log. */
    UNDO("undo");

    companion object {
        private val byId = entries.associateBy { it.id }
        fun of(id: String): Kind? = byId[id]
    }
}

/**
 * One thing that happened: never changed and never thrown away. Everything the app knows about somebody (what they know,
 * their level, what they like) is computed from these, so a better algorithm later can start over without losing anything.
 */
data class Event(
    val id: String,
    /** Milliseconds since 1970. */
    val at: Long,
    val kind: Kind,
    val fact: String? = null,
    val ok: Boolean? = null,
    /** Which question of the fact, for [Kind.ANSWER]. */
    val question: Int? = null,
    /** How the fact came up ([Context]), or which quiz an answer belongs to. */
    val context: String? = null,
    val ref: String? = null,
    /** "phone" or "tep". */
    val via: String = PHONE,
) {
    companion object {
        const val PHONE = "phone"
        const val TEP = "tep"
        fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)
    }
}

/** Values of [Event.context]. */
object Context {
    /** Chosen by the picker, and what it was chosen for. */
    const val PICKED = "picked"
    const val EXPLORE = "explore"
    const val DEEPER = "deeper"
    const val BROADER = "broader"

    /** Looked up again (from a quiz, the trail or the list). */
    const val BACK = "back"

    /** The quiz after a hundred facts, and the one on request. */
    const val AUTO = "auto"
    const val ONDEMAND = "ondemand"
}

/** The events in the order they happened, without the ones that were taken back (and without the taking back). */
fun List<Event>.effective(): List<Event> {
    val undone = mapNotNullTo(HashSet()) { if (it.kind == Kind.UNDO) it.ref else null }
    return filter { it.kind != Kind.UNDO && it.id !in undone }.sortedWith(ORDER)
}

private val ORDER = compareBy<Event>({ it.at }, { it.id })
