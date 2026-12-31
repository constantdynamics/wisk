package nl.constantdynamics.wisk.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import nl.constantdynamics.wisk.kern.AgeGroup
import nl.constantdynamics.wisk.kern.Docs
import nl.constantdynamics.wisk.kern.Event
import nl.constantdynamics.wisk.kern.Reader
import nl.constantdynamics.wisk.kern.Weights
import java.time.Instant

/**
 * All profiles with everything they did, as one JSON file. Reading one in only ever adds: events have an id, so a backup
 * can be read in twice, or on a phone that has gone on since. The link with Tep is not in it, because that is a key.
 */
object Backup {
    data class Item(val profile: Profile, val events: List<Event>)

    class Unreadable(message: String) : Exception(message)

    fun write(items: List<Item>, now: Long): String = buildJsonObject {
        put("app", "wisk")
        put("format", 1)
        put("made", Instant.ofEpochMilli(now).toString())
        putJsonArray("profiles") {
            items.forEach { (p, events) ->
                addJsonObject {
                    put("id", p.id)
                    put("name", p.name)
                    put("age", p.reader.age.id)
                    putJsonArray("categories") { p.reader.categories.sorted().forEach { add(it) } }
                    put("quizEvery", p.reader.quizEvery)
                    put("createdAt", p.createdAt)
                    putJsonArray("events") { events.forEach { add(JsonObject(Docs.event(it) + ("v" to JsonPrimitive(it.via)))) } }
                }
            }
        }
    }.toString()

    fun read(text: String): List<Item> {
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: throw Unreadable("Dit is geen back-up van Wisk.")
        if (root.text("app") != "wisk") throw Unreadable("Dit is geen back-up van Wisk.")
        if ((root["format"] as? JsonPrimitive)?.intOrNull != 1) throw Unreadable("Deze back-up komt uit een nieuwere versie van Wisk. Werk Wisk eerst bij.")
        return (root["profiles"] as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }.map { p ->
            val id = p.text("id") ?: throw Unreadable("Deze back-up is beschadigd.")
            val reader = Reader(
                AgeGroup.of(p.text("age")),
                (p["categories"] as? JsonArray).orEmpty().mapNotNullTo(LinkedHashSet()) { (it as? JsonPrimitive)?.contentOrNull },
                (p["quizEvery"] as? JsonPrimitive)?.intOrNull ?: Weights.QUIZ_EVERY,
            )
            val events = (p["events"] as? JsonArray).orEmpty().mapNotNull { e -> (e as? JsonObject)?.let { Docs.event(it, it.text("v") ?: Event.PHONE) } }
            Item(Profile(id, p.text("name").orEmpty().ifBlank { "Zonder naam" }, reader, (p["createdAt"] as? JsonPrimitive)?.longOrNull ?: 0), events)
        }
    }

    private fun JsonObject.text(k: String): String? = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
