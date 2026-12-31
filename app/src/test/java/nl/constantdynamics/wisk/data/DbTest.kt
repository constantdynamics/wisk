package nl.constantdynamics.wisk.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Progress must survive every update. For every version the database ever had there is a file in app/schemas; this makes a
 * real database of that version, with something in it, and opens it with the app of today.
 */
@RunWith(RobolectricTestRunner::class)
class DbTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val schemas = File("schemas/${Db::class.java.canonicalName}").listFiles().orEmpty().filter { it.extension == "json" }.sortedBy { it.nameWithoutExtension.toInt() }

    @Test fun `every version so far opens with the app of today, with everything in it`() {
        assertTrue(schemas.isNotEmpty())
        for (file in schemas) {
            val schema = Json.parseToJsonElement(file.readText()).jsonObject.getValue("database").jsonObject
            val version = schema.getValue("version").jsonPrimitive.int
            val name = "versie$version.db"
            val path = context.getDatabasePath(name).also { it.parentFile!!.mkdirs() }
            android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
                for (e in schema.getValue("entities").jsonArray.map { it.jsonObject }) {
                    val table = e.getValue("tableName").jsonPrimitive.content
                    db.execSQL(e.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
                    e["indices"]?.jsonArray?.forEach { db.execSQL(it.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)) }
                }
                schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
                db.execSQL("INSERT INTO profiles (id, name, age, categories, quizEvery, createdAt) VALUES ('p', 'Sam', 'kind', 'ruimte,dieren', 50, 1)")
                db.execSQL("INSERT INTO events (id, profile, at, kind, fact, via) VALUES ('e', 'p', 2, 'knew', '12', 'phone')")
                db.version = version
            }
            val db = Room.databaseBuilder(context, Db::class.java, name).allowMainThreadQueries().build()
            runBlocking {
                assertEquals("Sam", db.dao().profiles().single().name)
                assertEquals("12", db.dao().events("p").single().fact)
            }
            db.close()
        }
    }
}
