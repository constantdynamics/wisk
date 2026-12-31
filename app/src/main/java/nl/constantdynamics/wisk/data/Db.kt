package nl.constantdynamics.wisk.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert

/**
 * The user database: who there is and everything they did. What the app concludes from that (level, interest, what is
 * mastered) is not in here: the engine computes it from the events. Facts are not in here either, only their ids, so new
 * content can never damage somebody's progress.
 *
 * Progress is never thrown away: every new version of this database needs a migration and a test of it (DbTest).
 */
@Database(entities = [ProfileRow::class, EventRow::class, LinkRow::class], version = 1, exportSchema = true)
abstract class Db : RoomDatabase() {
    abstract fun dao(): WiskDao

    companion object {
        const val NAME = "wisk.db"
        // No fallbackToDestructiveMigration, on purpose: rather a crash that can be repaired than progress that is gone.
        fun open(context: Context): Db = Room.databaseBuilder(context, Db::class.java, NAME).build()
    }
}

@Entity(tableName = "profiles")
data class ProfileRow(
    @PrimaryKey val id: String,
    val name: String,
    /** The id of an [nl.constantdynamics.wisk.kern.AgeGroup]. */
    val age: String,
    /** Ids of categories with commas between them; empty is all of them. */
    val categories: String,
    val quizEvery: Int,
    val createdAt: Long,
    /** Where this profile was reading ([Place] as JSON), to open there again. */
    val place: String? = null,
)

@Entity(tableName = "events", indices = [Index("profile", "at")])
data class EventRow(
    @PrimaryKey val id: String,
    val profile: String,
    val at: Long,
    val kind: String,
    val fact: String?,
    val ok: Boolean?,
    val question: Int?,
    val context: String?,
    val ref: String?,
    val via: String,
)

/** The space a profile shares with Tep. Contains the key, so it never goes into a backup file. */
@Entity(tableName = "links")
data class LinkRow(
    @PrimaryKey val profile: String,
    val space: String,
    val master: String,
    /** This phone in the space: the first part of the ids of its documents. */
    val device: String,
    val cursor: Long = 0,
    /** Events up to this time are in the space. */
    val sentUpTo: Long = 0,
    /** The last `updatedAt` this phone used, so the next one is always later. */
    val stamp: String? = null,
    /** The profile document as it was sent last. */
    val sentProfile: String? = null,
    /** Tep scanned the code. */
    val joined: Boolean = false,
)

@Dao
interface WiskDao {
    @Query("SELECT * FROM profiles ORDER BY createdAt, id")
    suspend fun profiles(): List<ProfileRow>

    @Upsert
    suspend fun save(profile: ProfileRow)

    @Query("UPDATE profiles SET place = :place WHERE id = :profile")
    suspend fun setPlace(profile: String, place: String?)

    @Query("SELECT * FROM events WHERE profile = :profile ORDER BY at, id")
    suspend fun events(profile: String): List<EventRow>

    @Query("SELECT COUNT(*) FROM events WHERE at >= :since")
    suspend fun countSince(since: Long): Int

    /** Events never change, so one that is there already is the same one. Returns -1 for those. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun add(events: List<EventRow>): List<Long>

    @Query("SELECT * FROM links WHERE profile = :profile")
    suspend fun link(profile: String): LinkRow?

    @Upsert
    suspend fun save(link: LinkRow)

    @Query("DELETE FROM links WHERE profile = :profile")
    suspend fun deleteLink(profile: String)

    @Query("DELETE FROM events WHERE profile = :profile")
    suspend fun deleteEvents(profile: String)

    @Query("DELETE FROM profiles WHERE id = :profile")
    suspend fun deleteProfileRow(profile: String)

    /** Only ever because somebody asked to delete a profile, and confirmed it. */
    @Transaction
    suspend fun deleteProfile(profile: String) {
        deleteLink(profile)
        deleteEvents(profile)
        deleteProfileRow(profile)
    }
}
