package pl.lektornia.app

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import pl.lektornia.app.console.Consoles
import pl.lektornia.app.dub.PackPicker
import pl.lektornia.app.packs.Catalog
import pl.lektornia.app.packs.PackStore
import pl.lektornia.app.psn.PsnAccount
import pl.lektornia.app.psn.SecretStore
import pl.lektornia.app.psn.TrustedRoots
import java.io.File

const val TAG = "Lektornia"

class App : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    lateinit var settings: Settings private set
    lateinit var account: PsnAccount private set
    lateinit var consoles: Consoles private set
    lateinit var catalog: Catalog private set
    lateinit var packs: PackStore private set
    lateinit var picker: PackPicker private set

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        val secrets = SecretStore(this)
        account = PsnAccount(secrets)
        consoles = Consoles(scope, secrets, account)
        catalog = Catalog(scope, File(filesDir, "catalog.json"))
        packs = PackStore(this, scope, catalog::backupOf) { settings.now.wifiOnly }
        picker = PackPicker(scope, consoles, catalog, packs)
        scope.launch(Dispatchers.IO) { TrustedRoots.install(this@App) }
        scope.launch { account.signedIn.collect { consoles.refreshPsn() } }
    }
}
