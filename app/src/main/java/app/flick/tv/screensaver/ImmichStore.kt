package app.flick.tv.screensaver

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import app.flick.tv.homeassistant.HaPolicy
import app.flick.tv.homeassistant.HaTokenCipher
import app.flick.tv.platform.commitOrRestore
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal class ImmichCredentials(val url: String, val key: String) {
    override fun toString() = "ImmichCredentials(redacted)"
}

/** The API key is encrypted with a non-exportable app key and bound to its exact server address. */
internal class ImmichStore(context: Context) {
    private val preferences = context.getSharedPreferences("flick_immich", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(preferences.getString("url", "").orEmpty())
    val url = mutable.asStateFlow()

    fun credentials(): ImmichCredentials? = runCatching {
        val server = url.value.takeIf(String::isNotEmpty) ?: return null
        val iv = Base64.decode(preferences.getString("key_iv", null) ?: return null, Base64.NO_WRAP)
        val sealed = Base64.decode(preferences.getString("key_ciphertext", null) ?: return null, Base64.NO_WRAP)
        ImmichCredentials(server, HaTokenCipher.decrypt(appKey(), server, HaTokenCipher.Sealed(iv, sealed)))
    }.getOrNull()

    fun save(credentials: ImmichCredentials) {
        val sealed = HaTokenCipher.encrypt(appKey(), credentials.url, credentials.key)
        preferences.commitOrRestore("The Immich connection could not be saved") {
            putString("url", credentials.url)
            putString("key_iv", Base64.encodeToString(sealed.iv, Base64.NO_WRAP))
            putString("key_ciphertext", Base64.encodeToString(sealed.bytes, Base64.NO_WRAP))
        }
        mutable.value = credentials.url
    }

    fun clear() {
        preferences.commitOrRestore("The Immich connection could not be removed") { clear() }
        mutable.value = ""
    }

    private fun appKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }

    companion object {
        private const val ALIAS = "flick.immich.key.v1"
        private val keyPattern = Regex("[A-Za-z0-9_-]{20,256}")

        fun parse(address: String, key: String): ImmichCredentials {
            val typed = address.trim().let { if ("://" in it) it else "http://$it" }
            val url = try { HaPolicy.canonicalUrl(typed) } catch (_: Exception) {
                throw IllegalArgumentException("Enter the address you use in the browser, for example http://192.168.1.10:2283")
            }
            require(keyPattern.matches(key.trim())) { "Check the API key. It has at least 20 letters and numbers." }
            return ImmichCredentials(url.removeSuffix("/api"), key.trim())
        }
    }
}
