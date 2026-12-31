package nl.constantdynamics.wisk.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import nl.constantdynamics.wisk.kern.Catalog
import nl.constantdynamics.wisk.kern.Context
import nl.constantdynamics.wisk.kern.Event
import nl.constantdynamics.wisk.kern.Fact
import nl.constantdynamics.wisk.kern.FactSource
import nl.constantdynamics.wisk.kern.Insight
import nl.constantdynamics.wisk.kern.Kind
import nl.constantdynamics.wisk.kern.Knowledge
import nl.constantdynamics.wisk.kern.Model
import nl.constantdynamics.wisk.kern.Pick
import nl.constantdynamics.wisk.kern.Picker
import nl.constantdynamics.wisk.kern.Quiz
import nl.constantdynamics.wisk.kern.QuizPlan
import nl.constantdynamics.wisk.kern.QuizRun
import nl.constantdynamics.wisk.kern.Reader
import nl.constantdynamics.wisk.kern.Why
import nl.constantdynamics.wisk.sync.SyncException
import nl.constantdynamics.wisk.sync.TepLink
import java.time.Instant
import java.time.ZoneId
import java.util.UUID
import kotlin.random.Random

/** The fact on screen and the way there. */
data class Reading(
    val fact: Fact,
    /** From the fact it started with to the one on screen (the last). */
    val trail: List<Pair<Crumb, Fact>>,
    /** Why this one was chosen, for the reader; null when there is nothing worth saying. */
    val label: String?,
    val canGoDeeper: Boolean,
    val canGoBroader: Boolean,
    /** There is a fact to go back to. */
    val canGoBack: Boolean,
    /** Counts every time another fact comes on screen, and how it came: up from below, from the side, or new. */
    val turn: Int,
    val came: Came,
)

enum class Came { NEW, DEEPER, BROADER, BACK }

data class TepState(val paired: Boolean = false, val joined: Boolean = false, val busy: Boolean = false, val lastOk: Long? = null, val error: String? = null)

data class WiskState(
    val loaded: Boolean = false,
    val profiles: List<Profile> = emptyList(),
    val active: Profile? = null,
    val reading: Reading? = null,
    val quiz: QuizRun? = null,
    /** The quiz after so many facts is waiting. */
    val quizReady: Boolean = false,
    /** It was put off: a quiet reminder instead of an offer. */
    val quizPostponed: Boolean = false,
    val tep: TepState = TepState(),
    /** Changes with every event, so screens with numbers know when to count again. */
    val version: Int = 0,
)

/** A fact with what the reader knows of it, for the lists. */
data class FactRow(val fact: Fact, val knowledge: Knowledge)

/**
 * Everything the screens can do. All of it runs one thing at a time ([lock]): log what happened, let the engine learn from
 * it, and show what follows. Nothing is on screen before it is in the database.
 */
class WiskStore(
    private val dao: WiskDao,
    private val settings: SettingsStore?,
    private val facts: FactSource,
    private val scope: CoroutineScope,
    private val link: TepLink,
    private val clock: () -> Long = System::currentTimeMillis,
    private val random: Random = Random.Default,
    private val work: CoroutineDispatcher = Dispatchers.Default,
    private val syncDelayMs: Long = 4_000,
) {
    private val lock = Mutex()
    private val syncLock = Mutex()
    private val picker = Picker(random)
    private val quizzes = Quiz(random)
    private val _state = MutableStateFlow(WiskState())
    val state: StateFlow<WiskState> = _state

    lateinit var catalog: Catalog
        private set

    /** What belongs to the profile that is open. */
    private class Session(val profile: Profile, val events: MutableList<Event>, var model: Model) {
        var place: Place? = null
        /** Every choice since the app was opened and where it was made, for "Vorige". */
        val before = ArrayList<Pair<Event, Place>>()
        var pick: Pick? = null
        /** The quiz was put off since the app was opened. The next time it is offered again. */
        var later = false
    }

    private var session: Session? = null
    private var turn = 0
    private var syncJob: Job? = null

    private fun act(block: suspend () -> Unit): Job = scope.launch(work) { lock.withLock { block() } }

    // ---- opening and profiles ---------------------------------------------------------------------

    fun load(active: String?): Job = act {
        if (_state.value.loaded) return@act
        catalog = facts.load()
        val profiles = dao.profiles().map { it.profile() }
        _state.update { it.copy(loaded = true, profiles = profiles) }
        (profiles.firstOrNull { it.id == active } ?: profiles.firstOrNull())?.let { open(it) }
    }

    fun switchTo(id: String): Job = act {
        val p = _state.value.profiles.firstOrNull { it.id == id } ?: return@act
        if (session?.profile?.id != id) open(p)
    }

    private suspend fun open(profile: Profile) {
        val row = dao.profiles().first { it.id == profile.id }
        val events = dao.events(profile.id).mapNotNull { it.event() }
        val s = Session(profile, events.toMutableList(), Model.of(catalog, profile.reader, events))
        session = s
        remember(profile.id)
        val shared = dao.link(profile.id)
        _state.update { it.copy(active = profile, quiz = null, tep = TepState(paired = shared != null, joined = shared?.joined == true)) }
        // Where they were, unless they had already chosen something there or the fact is gone.
        val place = Place.decode(row.place)?.takeIf { p -> p.trail.all { catalog[it.id] != null } }
        if (place != null) show(s, place, Came.NEW, log = null) else nextFact(s)
        if (shared != null) scheduleSync(0)
    }

    /** Somebody opened the app again. After a while away, a quiz that was put off is offered again. */
    fun returned(): Job = act {
        val s = session ?: return@act
        if (!s.later || clock() - (s.events.lastOrNull()?.at ?: 0) < 30 * 60_000) return@act
        s.later = false
        publish(s)
    }

    private suspend fun remember(id: String?) {
        val store = settings ?: return
        store.update { it.copy(activeProfile = id) }
    }

    /** Makes a profile and opens it. */
    fun create(name: String, reader: Reader): Job = act {
        val p = Profile(UUID.randomUUID().toString(), name.trim(), reader, clock())
        dao.save(p.row())
        _state.update { it.copy(profiles = it.profiles + p) }
        open(p)
    }

    fun change(id: String, name: String, reader: Reader): Job = act {
        val old = _state.value.profiles.firstOrNull { it.id == id } ?: return@act
        val p = old.copy(name = name.trim(), reader = reader)
        val s = session?.takeIf { it.profile.id == id }
        dao.save(p.row(s?.place ?: Place.decode(dao.profiles().first { it.id == id }.place)))
        _state.update { st -> st.copy(profiles = st.profiles.map { if (it.id == id) p else it }, active = if (st.active?.id == id) p else st.active) }
        if (s != null) {
            val fresh = Session(p, s.events, Model.of(catalog, reader, s.events))
            session = fresh
            // The fact on screen may no longer be for them.
            val place = s.place
            if (place != null && place.trail.all { c -> catalog[c.id]?.let(reader::mayRead) == true } && (place.trail.size > 1 || catalog[place.current]?.let(reader::wants) == true)) {
                fresh.before += s.before
                show(fresh, place, Came.NEW, log = null)
            } else nextFact(fresh)
            scheduleSync()
        }
    }

    /** Deletes a profile and everything they did. The screen asks first, and offers a backup. */
    fun delete(id: String): Job = act {
        val shared = dao.link(id)
        dao.deleteProfile(id)
        val left = _state.value.profiles.filterNot { it.id == id }
        _state.update { it.copy(profiles = left) }
        if (session?.profile?.id == id) {
            session = null
            _state.update { it.copy(active = null, reading = null, quiz = null, quizReady = false, tep = TepState()) }
            left.firstOrNull()?.let { open(it) } ?: remember(null)
        }
        if (shared != null) scope.launch(work) { forget(shared) }
    }

    // ---- reading ----------------------------------------------------------------------------------

    /** [on] is the [Reading.turn] the tap was meant for: a second tap must never hit the fact that came after it. */
    fun knew(on: Int): Job = choose(Kind.KNEW, on)
    fun other(on: Int): Job = choose(Kind.OTHER, on)
    fun deeper(on: Int): Job = choose(Kind.DEEPER, on)
    fun broader(on: Int): Job = choose(Kind.BROADER, on)

    private fun choose(kind: Kind, on: Int): Job = act {
        val s = session ?: return@act
        if (on != turn) return@act
        val place = s.place ?: return@act
        val fact = catalog[place.current] ?: return@act
        // Look for the way first: a choice that leads nowhere is not a choice.
        val trail = place.trail.map { it.id }
        val step = when (kind) {
            Kind.DEEPER -> picker.deeper(s.model, fact, trail) ?: return@act
            Kind.BROADER -> picker.broader(s.model, fact, trail) ?: return@act
            else -> null
        }
        s.before += log(s, kind, fact = fact.id) to place
        if (step == null) nextFact(s)
        else {
            val came = if (kind == Kind.DEEPER) Came.DEEPER else Came.BROADER
            show(s, Place(place.trail + Crumb(step.fact.id, step.via)), came, log = if (kind == Kind.DEEPER) Context.DEEPER else Context.BROADER)
        }
    }

    /** Back along the trail, to a fact that was on screen before. */
    fun backTo(index: Int): Job = act {
        val s = session ?: return@act
        val place = s.place ?: return@act
        if (index !in 0 until place.trail.size - 1) return@act
        repeat(place.trail.size - 1 - index) { s.before.removeLastOrNull() }
        show(s, Place(place.trail.take(index + 1), if (index == 0) place.label else null), Came.BACK, log = Context.BACK)
    }

    /**
     * One step back, as far as you like. "Wist ik al" and "Iets anders" are taken back, as they were about the fact you
     * return to; that you went deeper or broader stays true.
     */
    fun previous(on: Int): Job = act {
        val s = session ?: return@act
        if (on != turn) return@act
        val now = s.place ?: return@act
        val step = s.before.removeLastOrNull()
        if (step == null) {
            // Opened again on a trail: the way up is still known.
            if (now.trail.size > 1) show(s, Place(now.trail.dropLast(1), if (now.trail.size == 2) now.label else null), Came.BACK, log = Context.BACK)
            return@act
        }
        val (event, place) = step
        val taken = event.kind == Kind.KNEW || event.kind == Kind.OTHER
        if (taken) log(s, Kind.UNDO, ref = event.id)
        show(s, place, Came.BACK, log = if (taken) null else Context.BACK)
    }

    private suspend fun nextFact(s: Session) {
        val pick = picker.next(s.model, clock())
        s.pick = pick
        if (pick == null) {
            s.place = null
            _state.update { it.copy(reading = null) }
            return
        }
        val context = if (pick.why == Why.EXPLORE) Context.EXPLORE else Context.PICKED
        show(s, Place(listOf(Crumb(pick.fact.id)), pick.label(catalog)), Came.NEW, context)
    }

    /** Puts a fact on screen. From that moment it counts as seen, whatever happens next ([log] is how it came up). */
    private suspend fun show(s: Session, place: Place, came: Came, log: String?) {
        s.place = place
        dao.setPlace(s.profile.id, place.encode())
        if (log != null) log(s, Kind.SEEN, fact = place.current, context = log)
        val trail = place.trail.map { it to catalog[it.id]!! }
        val fact = trail.last().second
        val ids = place.trail.map { it.id }
        val reading = Reading(
            fact, trail, if (trail.size == 1) place.label else null,
            canGoDeeper = picker.deeper(s.model, fact, ids) != null,
            canGoBroader = picker.broader(s.model, fact, ids) != null,
            canGoBack = s.before.isNotEmpty() || place.trail.size > 1, turn = ++turn, came = came,
        )
        publish(s) { it.copy(reading = reading) }
    }

    private fun publish(s: Session, change: (WiskState) -> WiskState = { it }) = _state.update {
        change(it).copy(quizReady = quizzes.ready(s.model), quizPostponed = s.later, version = it.version + 1)
    }

    /** Into the database first, then into the model. */
    private suspend fun log(s: Session, kind: Kind, fact: String? = null, ok: Boolean? = null, question: Int? = null, context: String? = null, ref: String? = null): Event {
        // Two things can happen in one millisecond; their order must stay.
        val at = maxOf(clock(), (s.events.lastOrNull()?.at ?: 0) + 1)
        val e = Event(Event.newId(), at, kind, fact, ok, question, context, ref)
        dao.add(listOf(e.row(s.profile.id)))
        s.events += e
        if (s.model.follows(e)) s.model.add(e) else s.model = Model.of(catalog, s.profile.reader, s.events)
        if (_state.value.tep.paired) scheduleSync()
        return e
    }

    // ---- quizzes ----------------------------------------------------------------------------------

    /** "Stel me vragen hierover". */
    fun ask(on: Int): Job = act {
        val s = session ?: return@act
        if (on != turn || _state.value.quiz != null) return@act
        val fact = s.place?.current?.let { catalog[it] } ?: return@act
        log(s, Kind.ASK, fact = fact.id)
        start(s, quizzes.about(s.model, fact))
    }

    fun startQuiz(): Job = act {
        val s = session ?: return@act
        start(s, quizzes.auto(s.model, clock()))
    }

    fun postponeQuiz(): Job = act {
        val s = session ?: return@act
        log(s, Kind.LATER)
        s.later = true
        publish(s)
    }

    private fun start(s: Session, plan: QuizPlan) {
        val run = quizzes.run(catalog, plan) ?: return
        publish(s) { it.copy(quiz = run) }
    }

    fun answer(ok: Boolean): Job = act {
        val s = session ?: return@act
        val run = _state.value.quiz ?: return@act
        val step = run.current?.takeIf { it.ok == null } ?: return@act
        log(s, Kind.ANSWER, fact = step.fact.id, ok = ok, question = step.index, context = run.context)
        publish(s) { it.copy(quiz = run.answered(ok)) }
    }

    fun nextQuestion(): Job = act {
        val s = session ?: return@act
        val run = _state.value.quiz ?: return@act
        if (run.current?.ok == null) return@act
        val next = run.copy(at = run.at + 1)
        if (next.done) log(s, Kind.QUIZ, context = run.context)
        publish(s) { it.copy(quiz = next) }
    }

    /**
     * Leaves the quiz. Not finished: what was answered counts, and the quiz after so many facts stays ready. Finished with the
     * questions about a fact: on to another one, with a way back.
     */
    fun closeQuiz(): Job = act {
        val s = session ?: return@act
        val run = _state.value.quiz ?: return@act
        if (!run.done && run.context == Context.AUTO) {
            log(s, Kind.LATER)
            s.later = true
        }
        publish(s) { it.copy(quiz = null) }
        val place = s.place
        val asked = s.events.lastOrNull { it.kind == Kind.ASK }
        if (run.done && run.context == Context.ONDEMAND && place != null && asked != null) {
            s.before += asked to place
            nextFact(s)
        }
    }

    // ---- looking back -----------------------------------------------------------------------------

    suspend fun insight(zone: ZoneId = ZoneId.systemDefault()): Insight? = withContext(work) {
        lock.withLock { session?.let { Insight.of(it.model, it.events, clock(), zone) } }
    }

    /** What this reader saw of a category, the last one first. */
    suspend fun seenIn(category: String): List<FactRow> = withContext(work) {
        lock.withLock {
            val m = session?.model ?: return@withLock emptyList()
            catalog.inCategory(category).filter { m.seen(it.id) }.sortedByDescending { m.state(it.id).lastSeen }.map { FactRow(it, m.knowledge(it.id)) }
        }
    }

    /** A fact was looked up again, from a quiz or a list. */
    fun lookedAt(id: String): Job = act {
        val s = session ?: return@act
        if (s.model.seen(id)) log(s, Kind.SEEN, fact = id, context = Context.BACK)
    }

    /** For the debug screen: the rating, the interest and the claims of every category. */
    suspend fun levels(): List<Triple<String, Int, String>> = lock.withLock {
        val m = session?.model ?: return@withLock emptyList()
        catalog.categories.map { c ->
            val l = m.level(c.id)
            Triple(c.name, l.value.toInt(), "interesse %.2f, %d antwoorden, wist ik al klopt %d van %d".format(l.interest.at(clock()), l.answers, l.claimsRight, l.claimsTested))
        }
    }

    /** For the debug screen: why the last fact was chosen, and what else could have come. */
    suspend fun lastPick(): Pick? = lock.withLock { session?.pick }

    /** Did anybody read here since [time]? (For the reminder.) */
    suspend fun usedSince(time: Instant): Boolean = dao.countSince(time.toEpochMilli()) > 0

    // ---- backup -----------------------------------------------------------------------------------

    suspend fun export(): String = withContext(work) {
        lock.withLock { Backup.write(dao.profiles().map { row -> Backup.Item(row.profile(), dao.events(row.id).mapNotNull { it.event() }) }, clock()) }
    }

    /** Adds what is in a backup to what is here; returns how many events were new. */
    suspend fun import(text: String): Int = withContext(work) {
        val items = Backup.read(text)
        lock.withLock {
            var added = 0
            val here = dao.profiles().associateBy { it.id }
            for (i in items) {
                if (i.profile.id !in here) dao.save(i.profile.row())
                added += i.events.map { it.row(i.profile.id) }.chunked(500).sumOf { some -> dao.add(some).count { it != -1L } }
                // Older events came in: everything goes to Tep again.
                dao.link(i.profile.id)?.let { dao.save(it.copy(sentUpTo = 0)) }
            }
            val profiles = dao.profiles().map { it.profile() }
            _state.update { it.copy(profiles = profiles) }
            val active = session?.profile?.id ?: profiles.firstOrNull()?.id
            profiles.firstOrNull { it.id == active }?.let { open(it) }
            added
        }
    }

    // ---- Tep --------------------------------------------------------------------------------------

    /** The text for the QR code: of the space there is, or of a new one. */
    suspend fun pairText(): String = withContext(work) {
        syncLock.withLock {
            val id = _state.value.active?.id ?: error("geen profiel")
            val row = dao.link(id) ?: link.create(id).also { dao.save(it) }
            _state.update { it.copy(tep = it.tep.copy(paired = true)) }
            scheduleSync(0)
            TepLink.pairText(row)
        }
    }

    /** Stops sharing: everything stays on this phone, and the copy in the space is deleted. */
    suspend fun unpair() = withContext(work) {
        val row = syncLock.withLock {
            val id = _state.value.active?.id ?: return@withContext
            dao.link(id).also { dao.deleteLink(id) }
        }
        _state.update { it.copy(tep = TepState()) }
        if (row != null) forget(row)
    }

    /** Deletes the copy in the space. Without internet it stays there, unreadable: the key is gone from here. */
    private suspend fun forget(row: LinkRow) {
        try {
            link.delete(row)
        } catch (e: SyncException) {
            // Nothing to do about it, and nothing that can be read.
        }
    }

    private fun scheduleSync(ms: Long = syncDelayMs) {
        syncJob?.cancel()
        syncJob = scope.launch(work) {
            delay(ms)
            // From here on it finishes, also when something new happens: that gets its own round.
            scope.launch(work) { sync() }
        }
    }

    /** One round with Tep; false when not paired or when it failed. */
    suspend fun sync(): Boolean = withContext(work) {
        syncLock.withLock {
            val (profile, events) = lock.withLock { session?.let { it.profile to it.events.toList() } } ?: return@withLock false
            val row = dao.link(profile.id) ?: return@withLock false
            _state.update { it.copy(tep = it.tep.copy(busy = true)) }
            try {
                val r = link.cycle(row, profile, events)
                dao.save(r.link)
                if (r.events.isNotEmpty()) lock.withLock { arrived(profile.id, r.events) }
                _state.update { it.copy(tep = TepState(paired = true, joined = r.link.joined, lastOk = clock())) }
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(tep = it.tep.copy(busy = false, error = (e as? SyncException)?.message ?: "Bijwerken mislukt")) }
                false
            }
        }
    }

    /** What happened on Tep: into the log, and the model starts over, because it happened in between. */
    private suspend fun arrived(profile: String, events: List<Event>) {
        dao.add(events.map { it.row(profile) })
        val s = session?.takeIf { it.profile.id == profile } ?: return
        val known = s.events.mapTo(HashSet()) { it.id }
        s.events += events.filter { it.id !in known }
        s.events.sortWith(compareBy({ it.at }, { it.id }))
        s.model = Model.of(catalog, s.profile.reader, s.events)
        publish(s)
    }
}
