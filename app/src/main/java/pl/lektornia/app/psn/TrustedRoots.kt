package pl.lektornia.app.psn

import android.content.Context
import android.util.Base64
import com.metallic.chiaki.lib.setNativeCaFile
import java.io.File
import java.security.KeyStore

/** Hands the phone's own trusted certificates to the native library, which cannot read Android's store. */
object TrustedRoots {
    fun install(context: Context) {
        val file = File(context.filesDir, "roots.pem")
        val store = KeyStore.getInstance("AndroidCAStore").apply { load(null) }
        file.bufferedWriter().use { out ->
            // Only certificates that came with the system, not ones added by the user or an employer.
            for (alias in store.aliases()) if (alias.startsWith("system:")) {
                out.write("-----BEGIN CERTIFICATE-----\n")
                out.write(Base64.encodeToString(store.getCertificate(alias).encoded, Base64.DEFAULT))
                out.write("-----END CERTIFICATE-----\n")
            }
        }
        setNativeCaFile(file.path)
    }
}
