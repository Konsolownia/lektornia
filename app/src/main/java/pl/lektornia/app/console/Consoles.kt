package pl.lektornia.app.console

import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.metallic.chiaki.lib.CreateError
import com.metallic.chiaki.lib.DiscoveryHost
import com.metallic.chiaki.lib.DiscoveryService
import com.metallic.chiaki.lib.DiscoveryServiceOptions
import com.metallic.chiaki.lib.RegistHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.lektornia.app.TAG
import pl.lektornia.app.psn.PsnAccount
import pl.lektornia.app.psn.PsnConsole
import pl.lektornia.app.psn.SecretStore
import pl.lektornia.app.psn.SignedOutException
import java.io.IOException
import java.net.InetSocketAddress

/** A console this phone is paired with. The keys open a session without asking for a code again. */
data class PairedConsole(
    val mac: String, val name: String, val ps5: Boolean,
    val registKey: ByteArray, val sessionKey: ByteArray, val lastAddress: String?,
    /** The PSN account these keys log in. With any other one the wrong user would appear on the console. */
    val account: String? = null,
    /** No session has been opened since the pairing. */
    val fresh: Boolean = false,
) {
    override fun equals(other: Any?) = other is PairedConsole && other.mac == mac && other.name == name && other.fresh == fresh &&
        other.lastAddress == lastAddress && other.account == account && other.registKey.contentEquals(registKey)
    override fun hashCode() = mac.hashCode()
}

/** One console as the user sees it, however the app learned about it. */
data class Console(
    val name: String,
    val paired: PairedConsole? = null,
    val lan: DiscoveryHost? = null,
    val psn: PsnConsole? = null,
) {
    val key: String get() = paired?.mac ?: lan?.hostId ?: psn?.duid ?: name
    val address: String? get() = lan?.hostAddr ?: paired?.lastAddress
    val ps5: Boolean get() = lan?.isPS5 ?: paired?.ps5 ?: true
    val asleep: Boolean get() = lan?.state == DiscoveryHost.State.STANDBY
    val runningGame: String? get() = lan?.runningAppName?.takeIf { it.isNotBlank() }
    /** The console answers on this network, or PSN can reach it. */
    val reachable: Boolean get() = lan != null || psn?.remotePlay == true
}

/** Joins what the home network, PSN and the saved pairings say about the user's consoles. */
class Consoles(private val scope: CoroutineScope, private val secrets: SecretStore, private val account: PsnAccount) {
    private val paired = MutableStateFlow(load())
    private val lan = MutableStateFlow<List<DiscoveryHost>>(emptyList())
    private val psn = MutableStateFlow<List<PsnConsole>>(emptyList())
    private var discovery: DiscoveryService? = null
    /** One listener for each address a paired console had last, and what every listener hears ("" is the broadcast). */
    private val direct = HashMap<String, DiscoveryService>()
    private val heard = HashMap<String, List<DiscoveryHost>>()
    private var users = 0

    private val _psnProblem = MutableStateFlow(false)
    /** PSN did not answer the last time the list was refreshed. */
    val psnProblem: StateFlow<Boolean> = _psnProblem

    val list: StateFlow<List<Console>> = combine(paired, lan, psn, account.signedIn) { paired, lan, psn, _ -> merge(usable(paired, account.key), lan, psn) }
        .stateIn(scope, SharingStarted.Eagerly, merge(usable(paired.value, account.key), emptyList(), emptyList()))

    fun byKey(key: String): Console? = list.value.firstOrNull { it.key == key }

    /** Listens on the home network while at least one screen needs it. */
    @Synchronized fun watch() {
        if (users++ > 0 || discovery != null) return
        discovery = listen("255.255.255.255", "")
        askDirectly()
    }

    /** Weak Wi-Fi loses broadcasts, which are never sent again, but still delivers packets meant for one address. */
    @Synchronized private fun askDirectly() {
        if (users == 0) return
        for (address in paired.value.mapNotNull { it.lastAddress }) if (address !in direct) listen(address, address)?.let { direct[address] = it }
    }

    private fun listen(address: String, source: String): DiscoveryService? = try {
        DiscoveryService(DiscoveryServiceOptions(16u, MISSED_ANSWERS, 500u, InetSocketAddress(address, 987))) { hosts ->
            synchronized(heard) { heard[source] = hosts; lan.value = together(heard) }
        }
    } catch (e: CreateError) {
        Log.w(TAG, "No discovery", e)
        null
    }

    @Synchronized fun unwatch() {
        if (--users > 0) return
        users = 0
        discovery?.dispose()
        discovery = null
        direct.values.forEach { it.dispose() }
        direct.clear()
        synchronized(heard) { heard.clear(); lan.value = emptyList() }
    }

    fun refreshPsn() {
        if (!account.signedIn.value) { psn.value = emptyList(); return }
        scope.launch {
            try {
                psn.value = account.consoles()
                _psnProblem.value = false
            } catch (_: SignedOutException) {
                psn.value = emptyList()
            } catch (e: IOException) {
                Log.w(TAG, "PSN device list", e)
                _psnProblem.value = true
            }
        }
    }

    fun wake(console: Console) {
        val p = console.paired ?: return
        val address = console.address ?: return
        val text = p.registKey.takeWhile { it != 0.toByte() }.toByteArray().toString(Charsets.US_ASCII)
        val credential = text.toULongOrNull(16) ?: return
        synchronized(this) { DiscoveryService.wakeup(discovery, address, credential, p.ps5) }
    }

    fun savePairing(host: RegistHost, address: String?): PairedConsole {
        val p = PairedConsole(
            host.serverMac.joinToString("") { "%02x".format(it) }, host.serverNickname.ifBlank { "PlayStation" },
            host.target.isPS5, host.rpRegistKey, host.rpKey, address, account.key, fresh = true,
        )
        save(paired.value.filter { it.mac != p.mac } + p)
        return p
    }

    fun rememberAddress(mac: String, address: String) {
        if (paired.value.none { it.mac == mac && it.lastAddress != address }) return
        save(paired.value.map { if (it.mac == mac) it.copy(lastAddress = address) else it })
    }

    /** True only for the first session after a pairing. */
    fun firstSession(): Boolean {
        if (paired.value.none { it.fresh }) return false
        save(paired.value.map { it.copy(fresh = false) })
        return true
    }

    fun forget(mac: String) = save(paired.value.filter { it.mac != mac })

    private fun save(list: List<PairedConsole>) {
        secrets[KEY] = Gson().toJson(list)
        paired.value = list
        askDirectly()
    }

    private fun load(): List<PairedConsole> =
        secrets[KEY]?.let { Gson().fromJson(it, object : TypeToken<List<PairedConsole>>() {}.type) } ?: emptyList()

    companion object {
        private const val KEY = "consoles"
        /** Half-second questions without an answer before a console counts as gone. */
        private const val MISSED_ANSWERS: ULong = 12u

        /** One entry for each console. What it answered directly counts before the broadcast. */
        fun together(heard: Map<String, List<DiscoveryHost>>): List<DiscoveryHost> =
            heard.entries.sortedBy { it.key.isEmpty() }.flatMap { it.value }.distinctBy { it.hostId ?: it.hostAddr }

        /** Signed out, the phone keeps using what it has; signed in, only pairings made with that account count. */
        fun usable(paired: List<PairedConsole>, account: String?) =
            paired.filter { account == null || it.account == null || it.account == account }

        fun merge(paired: List<PairedConsole>, lan: List<DiscoveryHost>, psn: List<PsnConsole>): List<Console> {
            val out = ArrayList<Console>()
            val left = psn.toMutableList()
            // PSN does not tell the network address, so the name is the only thing both sides share.
            fun psnFor(name: String) = left.firstOrNull { it.name.equals(name, ignoreCase = true) }?.also(left::remove)
            for (h in lan.filter { it.hostAddr != null }.distinctBy { it.hostId ?: it.hostAddr }) {
                val p = paired.firstOrNull { it.mac.equals(h.hostId, ignoreCase = true) }
                val name = h.hostName ?: p?.name ?: "PlayStation"
                out += Console(name, p, h, psnFor(name))
            }
            for (p in paired) if (out.none { it.paired?.mac == p.mac }) out += Console(p.name, p, null, psnFor(p.name))
            for (c in left) out += Console(c.name, psn = c)
            return out.sortedWith(compareByDescending<Console> { it.lan != null }.thenByDescending { it.paired != null }.thenBy { it.name })
        }
    }
}
