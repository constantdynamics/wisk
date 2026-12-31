package nl.constantdynamics.wisk.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import nl.constantdynamics.wisk.kern.AgeGroup
import nl.constantdynamics.wisk.kern.Event
import nl.constantdynamics.wisk.kern.Kind
import nl.constantdynamics.wisk.kern.Reader

/** Somebody who uses the app on this phone. */
data class Profile(val id: String, val name: String, val reader: Reader, val createdAt: Long)

fun ProfileRow.profile() = Profile(id, name, Reader(AgeGroup.of(age), categories.split(',').filterTo(LinkedHashSet()) { it.isNotBlank() }, quizEvery), createdAt)

fun Profile.row(place: Place? = null) =
    ProfileRow(id, name, reader.age.id, reader.categories.sorted().joinToString(","), reader.quizEvery, createdAt, place?.encode())

/** Null for a kind this version does not know; the row stays where it is. */
fun EventRow.event(): Event? = Kind.of(kind)?.let { Event(id, at, it, fact, ok, question, context, ref, via) }

fun Event.row(profile: String) = EventRow(id, profile, at, kind.id, fact, ok, question, context, ref, via)

/** One step of the trail: a fact, what connects it to the one before, and why it was chosen (only the first one was). */
data class Crumb(val id: String, val via: String? = null)

/** Where somebody is reading: the way from the fact they started at to the one on screen, which is the last. */
data class Place(val trail: List<Crumb>, val label: String? = null) {
    val current: String get() = trail.last().id

    fun encode(): String = buildJsonObject {
        put("label", label)
        putJsonArray("trail") {
            trail.forEach { c ->
                addJsonObject {
                    put("id", c.id)
                    c.via?.let { put("via", it) }
                }
            }
        }
    }.toString()

    companion object {
        /** Null when there is nothing there, or something that cannot be read: then a new fact is chosen. */
        fun decode(text: String?): Place? = runCatching {
            val o = Json.parseToJsonElement(text!!).jsonObject
            fun JsonObject.str(k: String) = (this[k] as? JsonPrimitive)?.takeIf { it.isString }?.content
            Place((o["trail"] as JsonArray).map { it.jsonObject }.map { Crumb(it.str("id")!!, it.str("via")) }.also { require(it.isNotEmpty()) }, o.str("label"))
        }.getOrNull()
    }
}
