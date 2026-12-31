package nl.constantdynamics.wisk.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

enum class Look(val label: String) { SYSTEM("Zoals je telefoon"), LIGHT("Licht"), DARK("Donker") }

/** What goes for the whole app; what goes for one person is in their profile. */
data class Settings(
    val look: Look = Look.SYSTEM,
    /** Material You: the colours of the wallpaper, for everything around the facts. */
    val phoneColors: Boolean = false,
    /** Minutes after midnight, or null for no reminder. */
    val reminder: Int? = null,
    val activeProfile: String? = null,
)

private val Context.store: DataStore<Preferences> by preferencesDataStore("wisk")

class SettingsStore(private val context: Context) {
    private object Keys {
        val look = stringPreferencesKey("look")
        val phoneColors = booleanPreferencesKey("phoneColors")
        val reminder = intPreferencesKey("reminder")
        val active = stringPreferencesKey("activeProfile")
    }

    val flow: Flow<Settings> = context.store.data.map(::read)

    private fun read(p: Preferences) = Settings(
        Look.entries.firstOrNull { it.name == p[Keys.look] } ?: Look.SYSTEM,
        p[Keys.phoneColors] ?: false,
        p[Keys.reminder],
        p[Keys.active],
    )

    suspend fun update(change: (Settings) -> Settings) {
        context.store.edit { p ->
            val s = change(read(p))
            p[Keys.look] = s.look.name
            p[Keys.phoneColors] = s.phoneColors
            s.reminder?.let { p[Keys.reminder] = it } ?: p.remove(Keys.reminder)
            s.activeProfile?.let { p[Keys.active] = it } ?: p.remove(Keys.active)
        }
    }
}
