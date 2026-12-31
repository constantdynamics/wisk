package nl.constantdynamics.wisk

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import nl.constantdynamics.wisk.data.Db
import nl.constantdynamics.wisk.data.SettingsStore
import nl.constantdynamics.wisk.data.WiskStore
import nl.constantdynamics.wisk.kern.Catalog
import nl.constantdynamics.wisk.sync.Rpc
import nl.constantdynamics.wisk.sync.TepLink

/** Everything there is one of. One small app, so no framework to put it together. */
class WiskApp : Application() {
    val scope = CoroutineScope(SupervisorJob())
    val settings by lazy { SettingsStore(this) }
    val store by lazy { WiskStore(Db.open(this).dao(), settings, Catalog.bundled, scope, TepLink(Rpc())) }

    override fun onCreate() {
        super.onCreate()
        scope.launch { store.load(settings.flow.first().activeProfile) }
    }
}
