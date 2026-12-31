package nl.constantdynamics.wisk.kern

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/**
 * Events as JSON: in the backup, and in the space a phone shares with Tep (docs/PROTOCOL.md §6.21 of Tep). There, a device
 * writes one document per day with its own events and never touches those of the other, so nothing can get lost between them.
 */
object Docs {
    const val APP = "wisk"
    const val META = "meta"
    const val PROFILE = "profile"
    const val DAYS = "days"

    /** A day with more than this goes into more than one document (the server takes 262,144 characters). */
    private const val PER_DOC = 1_200

    fun event(e: Event): JsonObject = buildJsonObject {
        put("i", e.id)
        put("t", e.at)
        put("k", e.kind.id)
        e.fact?.let { put("f", it) }
        e.ok?.let { put("o", it) }
        e.question?.let { put("q", it) }
        e.context?.let { put("c", it) }
        e.ref?.let { put("r", it) }
    }

    /** Null for a kind this version does not know, or when something is missing. */
    fun event(o: JsonObject, via: String): Event? {
        val id = o.text("i")?.takeIf { it.isNotEmpty() } ?: return null
        val at = (o["t"] as? JsonPrimitive)?.longOrNull ?: return null
        val kind = o.text("k")?.let { Kind.of(it) } ?: return null
        return Event(id, at, kind, o.text("f"), (o["o"] as? JsonPrimitive)?.booleanOrNull, (o["q"] as? JsonPrimitive)?.intOrNull, o.text("c"), o.text("r"), via)
    }

    // ---- the space ----------------------------------------------------------------------------------

    /** All events in the `days` documents of a space, each one once. */
    fun events(days: Collection<JsonObject>): List<Event> = days.filter { it.text("deletedAt") == null }.flatMap { d ->
        val via = d.text("via") ?: Event.PHONE
        (d["events"] as? JsonArray).orEmpty().mapNotNull { (it as? JsonObject)?.let { o -> event(o, via) } }
    }.distinctBy { it.id }

    /** The document id of a day (UTC) of [device]: a device is "phone" or "tep" with a few letters of its own. */
    fun dayId(device: String, at: Long, part: Int = 0): String =
        "$device-${DAY.format(Instant.ofEpochMilli(at).atOffset(ZoneOffset.UTC))}" + if (part > 0) "-$part" else ""

    /**
     * The documents for the days of [device] that have events after [since]; [events] are all events of this device. The
     * same events always give the same documents, so sending one again changes nothing.
     */
    fun days(device: String, via: String, events: List<Event>, since: Long, stamp: (String) -> String): List<JsonObject> =
        events.groupBy { dayId(device, it.at) }.filterValues { es -> es.any { it.at > since } }.toSortedMap().flatMap { (_, es) ->
            es.sortedWith(compareBy({ it.at }, { it.id })).chunked(PER_DOC).mapIndexed { part, some ->
                val id = dayId(device, some.first().at, part)
                buildJsonObject {
                    put("id", id)
                    put("updatedAt", stamp(id))
                    put("deletedAt", null as String?)
                    put("via", via)
                    put("events", buildJsonArray { some.forEach { add(event(it)) } })
                }
            }
        }

    /** `profile/me`: who the space is about. Only the phone writes it. */
    fun profile(name: String, reader: Reader, updatedAt: String): JsonObject = buildJsonObject {
        put("id", "me")
        put("updatedAt", updatedAt)
        put("deletedAt", null as String?)
        put("name", name)
        put("age", reader.age.id)
        put("categories", buildJsonArray { reader.categories.sorted().forEach { add(JsonPrimitive(it)) } })
        put("quizEvery", reader.quizEvery)
    }

    fun reader(profile: JsonObject?): Reader = if (profile == null) Reader() else Reader(
        AgeGroup.of(profile.text("age")),
        (profile["categories"] as? JsonArray).orEmpty().mapNotNullTo(LinkedHashSet()) { (it as? JsonPrimitive)?.contentOrNull },
        (profile["quizEvery"] as? JsonPrimitive)?.intOrNull ?: Weights.QUIZ_EVERY,
    )

    fun meta(id: String, updatedAt: String): JsonObject = buildJsonObject {
        put("id", id)
        put("updatedAt", updatedAt)
        put("deletedAt", null as String?)
        put("app", APP)
        put("format", 1)
    }

    private val DAY: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE
    private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
