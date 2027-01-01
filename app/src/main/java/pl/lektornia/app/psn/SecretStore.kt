package pl.lektornia.app.psn

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import androidx.core.content.edit
import pl.lektornia.app.TAG
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Small texts (PSN tokens, console keys) encrypted with a key that never leaves the phone's keystore. */
class SecretStore(context: Context) {
    private val prefs = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    private val key: SecretKey by lazy {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build(),
            )
            generateKey()
        }
    }

    operator fun get(name: String): String? {
        val raw = prefs.getString(name, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        return try {
            val c = Cipher.getInstance(MODE)
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, raw, 0, IV))
            String(c.doFinal(raw, IV, raw.size - IV))
        } catch (e: GeneralSecurityException) {
            // Happens after restoring a backup on another phone: the key did not come along.
            Log.w(TAG, "Cannot read $name", e)
            null
        }
    }

    operator fun set(name: String, value: String?) {
        if (value == null) return prefs.edit { remove(name) }
        val c = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, key) }
        prefs.edit { putString(name, Base64.encodeToString(c.iv + c.doFinal(value.toByteArray()), Base64.NO_WRAP)) }
    }

    private companion object {
        const val ALIAS = "lektornia"
        const val MODE = "AES/GCM/NoPadding"
        const val IV = 12
    }
}
