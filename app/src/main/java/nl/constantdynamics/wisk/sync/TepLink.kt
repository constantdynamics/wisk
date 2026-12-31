package nl.constantdynamics.wisk.sync

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import nl.constantdynamics.wisk.data.LinkRow
import nl.constantdynamics.wisk.data.Profile
import nl.constantdynamics.wisk.kern.Docs
import nl.constantdynamics.wisk.kern.Event
import java.time.Instant

/**
 * Sharing one profile with Tep, end-to-end encrypted (docs/PROTOCOL.md in Tep, §6.21). Each device writes documents with
 * its own events, one per day, and reads those of the other; nobody ever changes a document of somebody else.
 */
class TepLink(private val rpc: Rpc, private val clock: () -> Long = System::currentTimeMillis) {

    data class Result(val link: LinkRow, val events: List<Event>)

    /** A new space with a fresh key. Everything this profile did goes there with the first [cycle]. */
    suspend fun create(profile: String): LinkRow {
        val master = B64u.encode(Rand.bytes(32))
        val space = rpc.createSpace(SpaceKeys.derive(master).auth, Docs.APP)
        return LinkRow(profile, space, master, device = "phone-" + B64u.encode(Rand.bytes(6)).filter(Char::isLetterOrDigit).take(6).lowercase())
    }

    suspend fun delete(link: LinkRow) = rpc.deleteSpace(link.space, SpaceKeys.derive(link.master).auth)

    /** One round: send what is new here, and read what is new there. [events] are all events of this profile. */
    suspend fun cycle(link: LinkRow, profile: Profile, events: List<Event>): Result {
        val keys = SpaceKeys.derive(link.master)
        var stamp = link.stamp
        fun next(): String = DocCodec.stamp(stamp, Instant.ofEpochMilli(clock())).also { stamp = it }

        val out = ArrayList<WireDoc>()
        if (link.stamp == null) out += DocCodec.seal(keys, Docs.META, Docs.meta("app", next()))
        val me = JsonObject(Docs.profile(profile.name, profile.reader, "") - "updatedAt").toString()
        if (me != link.sentProfile) out += DocCodec.seal(keys, Docs.PROFILE, Docs.profile(profile.name, profile.reader, next()))
        val own = events.filter { it.via == Event.PHONE }
        Docs.days(link.device, Event.PHONE, own, link.sentUpTo) { next() }.forEach { out += DocCodec.seal(keys, Docs.DAYS, it) }
        for (some in chunks(out)) {
            val results = rpc.push(link.space, keys.auth, some)
            if (results.any { it == "clock" }) throw SyncException(SyncException.Kind.SERVER, "De klok van je telefoon loopt voor")
            if (results.any { it == "quota" || it == "invalid" }) throw SyncException(SyncException.Kind.SERVER, "De server nam niet alles aan")
        }

        var joined = link.joined
        val theirs = ArrayList<JsonObject>()
        var since = maxOf(0, link.cursor - OVERLAP)
        while (true) {
            val page = rpc.pull(link.space, keys.auth, since)
            for (d in page.docs) {
                val o = DocCodec.open(keys, d.wire) as? Opened.Ok ?: continue
                if (o.coll == Docs.DAYS) theirs += o.doc
                if (o.coll == Docs.META && (o.doc["id"] as? JsonPrimitive)?.content == "tep") joined = o.doc["deletedAt"]?.jsonPrimitive?.isString != true
            }
            since = maxOf(since, page.rev)
            if (!page.more) break
        }
        val known = events.mapTo(HashSet()) { it.id }
        return Result(
            link.copy(cursor = maxOf(link.cursor, since), sentUpTo = maxOf(link.sentUpTo, own.maxOfOrNull { it.at } ?: 0), stamp = stamp, sentProfile = me, joined = joined),
            Docs.events(theirs).filter { it.id !in known },
        )
    }

    companion object {
        private const val OVERLAP = 100L
        private const val MAX_DOCS = 200
        private const val MAX_CHARS = 1_500_000

        /** What Tep scans. It contains the key: only show it after a tap, and not for long. */
        fun pairText(link: LinkRow): String = "tep://koppel?v=1&app=${Docs.APP}&s=${link.space}&m=${link.master}"

        /** The server takes 500 documents and 2 MiB at a time. */
        internal fun chunks(docs: List<WireDoc>): List<List<WireDoc>> {
            val out = ArrayList<MutableList<WireDoc>>()
            var size = 0
            for (d in docs) {
                if (out.isEmpty() || out.last().size >= MAX_DOCS || size + d.blob.length > MAX_CHARS) {
                    out += ArrayList<WireDoc>()
                    size = 0
                }
                out.last() += d
                size += d.blob.length
            }
            return out
        }
    }
}
