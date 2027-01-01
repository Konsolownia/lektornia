package pl.lektornia.app.psn

import android.util.Base64
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom

/** A console that PSN lists for the signed-in account. */
data class PsnConsole(val name: String, val duid: String, val remotePlay: Boolean) {
    val duidBytes: ByteArray get() = duid.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}

class SignedOutException : IOException("PSN session expired")

/**
 * Sign-in with Sony's own page, the same way the Remote Play app for PC does it (see chiaki-ng).
 * The password goes only to Sony; the app receives a one-time code and trades it for tokens.
 */
class PsnAccount(private val secrets: SecretStore) {
    private data class Saved(val accountId: String, val access: String, val refresh: String, val expiresAt: Long, val onlineId: String? = null)

    private val lock = Mutex()
    private var saved: Saved? = secrets[KEY]?.let { Gson().fromJson(it, Saved::class.java) }
    private val _signedIn = MutableStateFlow(saved != null)
    val signedIn: StateFlow<Boolean> = _signedIn

    /** The name of the account, when Sony tells it. */
    val onlineId: String? get() = saved?.onlineId
    /** Identifies the account in saved pairings. */
    val key: String? get() = saved?.accountId

    /** 8 bytes, little endian, as Remote Play expects it. */
    val accountId: ByteArray? get() = saved?.accountId?.let { id ->
        ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(id.toULong().toLong()).array()
    }

    fun loginUrl(): String {
        val id = ByteArray(16).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
        return "$AUTH/authorize?service_entity=urn:service-entity:psn&response_type=code&client_id=$CLIENT" +
            "&redirect_uri=${enc(REDIRECT)}&scope=${enc(SCOPE)}&request_locale=pl_PL&ui=pr&service_logo=ps" +
            "&layout_type=popup&smcid=remoteplay&prompt=always&PlatformPrivacyWs1=minimal&duid=0000000700410080$id"
    }

    /** The one-time code when [url] is the page Sony sends the browser to after signing in. */
    fun codeFrom(url: String): String? =
        if (!url.trim().startsWith(REDIRECT)) null
        else url.substringAfter('?', "").split('&').firstOrNull { it.startsWith("code=") }?.substringAfter('=')?.trim()?.ifEmpty { null }

    suspend fun signIn(code: String) = lock.withLock {
        val t = token("grant_type=authorization_code&code=$code")
        val access = t.get("access_token").asString
        val who = request("$AUTH/token/$access", basic())
        store(t, who.get("user_id").asString, who.get("online_id")?.takeIf { it.isJsonPrimitive }?.asString)
    }

    fun signOut() {
        saved = null
        secrets[KEY] = null
        _signedIn.value = false
    }

    /** A token that stays valid for at least a few more minutes. */
    suspend fun accessToken(): String = lock.withLock {
        val s = saved ?: throw SignedOutException()
        if (System.currentTimeMillis() < s.expiresAt - 300_000) return@withLock s.access
        try {
            store(token("grant_type=refresh_token&refresh_token=${s.refresh}"), s.accountId, s.onlineId)
        } catch (e: HttpException) {
            if (e.code !in 400..401) throw e
            signOut()
            throw SignedOutException()
        }
        saved!!.access
    }

    suspend fun consoles(): List<PsnConsole> {
        val root = request(
            "https://web.np.playstation.com/api/cloudAssistedNavigation/v2/users/me/clients?platform=PS5&includeFields=device&limit=10&offset=0",
            "Bearer ${accessToken()}",
        )
        return root.getAsJsonArray("clients").orEmpty().map { it.asJsonObject }.mapNotNull { c ->
            val duid = c.get("duid")?.asString ?: return@mapNotNull null
            val device = c.getAsJsonObject("device") ?: return@mapNotNull null
            PsnConsole(
                device.get("name")?.asString ?: "PlayStation 5", duid,
                device.getAsJsonArray("enabledFeatures").orEmpty().any { it.asString == "remotePlay" },
            )
        }.filter { it.duid.length == 64 }
    }

    private fun com.google.gson.JsonArray?.orEmpty() = this?.toList().orEmpty()

    private fun store(t: JsonObject, accountId: String, onlineId: String?) {
        val s = Saved(
            accountId, t.get("access_token").asString, t.get("refresh_token").asString,
            System.currentTimeMillis() + t.get("expires_in").asLong * 1000, onlineId,
        )
        secrets[KEY] = Gson().toJson(s)
        saved = s
        _signedIn.value = true
    }

    private suspend fun token(grant: String): JsonObject =
        request("$AUTH/token", basic(), "$grant&scope=${enc(SCOPE)}&redirect_uri=${enc(REDIRECT)}")

    private fun basic() = "Basic " + Base64.encodeToString("$CLIENT:$CLIENT_KEY".toByteArray(), Base64.NO_WRAP)

    private class HttpException(val code: Int) : IOException("HTTP $code")

    private suspend fun request(url: String, auth: String, form: String? = null): JsonObject = withContext(Dispatchers.IO) {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 15_000
            c.readTimeout = 15_000
            c.setRequestProperty("Authorization", auth)
            if (form != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.outputStream.use { it.write(form.toByteArray()) }
            }
            if (c.responseCode !in 200..299) throw HttpException(c.responseCode)
            c.inputStream.reader().use { JsonParser.parseReader(it).asJsonObject }
        } catch (e: RuntimeException) {
            throw IOException("Unexpected answer", e)
        } finally {
            c.disconnect()
        }
    }

    companion object {
        private const val KEY = "psn"
        private const val AUTH = "https://auth.api.sonyentertainmentnetwork.com/2.0/oauth"
        const val REDIRECT = "https://remoteplay.dl.playstation.net/remoteplay/redirect"
        /** Public identifiers of Sony's Remote Play client, as published in chiaki-ng. */
        private const val CLIENT = "ba495a24-818c-472b-b12d-ff231c1b5745"
        private const val CLIENT_KEY = "mvaiZkRsAsI1IBkY"
        private const val SCOPE = "psn:clientapp referenceDataService:countryConfig.read " +
            "pushNotification:webSocket.desktop.connect sessionManager:remotePlaySession.system.update"

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    }
}
