package pl.lektornia.app.console

import android.util.Log
import com.metallic.chiaki.lib.ChiakiLog
import com.metallic.chiaki.lib.CreateError
import com.metallic.chiaki.lib.Regist
import com.metallic.chiaki.lib.RegistEventSuccess
import com.metallic.chiaki.lib.RegistEvent
import com.metallic.chiaki.lib.RegistHost
import com.metallic.chiaki.lib.RegistInfo
import com.metallic.chiaki.lib.Target
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.lektornia.app.TAG

/** Pairs with a console on the home network using the 8-digit code it shows on the TV. Null when it refuses. */
suspend fun pairWithCode(address: String, ps5: Boolean, accountId: ByteArray, code: String): RegistHost? = withContext(Dispatchers.IO) {
    val result = CompletableDeferred<RegistEvent>()
    val log = ChiakiLog(ChiakiLog.Level.WARNING.value or ChiakiLog.Level.ERROR.value) { _, text -> Log.w(TAG, "Pairing: $text") }
    val target = if (ps5) Target.PS5_1 else Target.PS4_10
    val regist = try {
        Regist(RegistInfo(target, address, false, null, accountId, code.toInt()), log) { result.complete(it) }
    } catch (e: CreateError) {
        Log.w(TAG, "Pairing", e)
        return@withContext null
    }
    try {
        (withTimeoutOrNull(20_000) { result.await() } as? RegistEventSuccess)?.host
    } finally {
        withContext(NonCancellable) { regist.stop(); regist.dispose() }
    }
}
