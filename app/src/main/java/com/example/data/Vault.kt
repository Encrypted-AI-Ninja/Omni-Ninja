package com.example.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the user's secrets on the phone: the Gemini key, the keyboard's clipboard list and its
 * macros. Every secret is encrypted with a key that stays inside Android's key store. A secret that
 * cannot be decrypted any more counts as missing.
 */
class Vault(context: Context) {
    private val saved = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** The secret now, and again after every change. Null while there is none. */
    fun values(name: String): Flow<String?> =
        saved.changes()
            .map { saved.getString(name, null) }
            .distinctUntilChanged()
            .map { unseal(name, it) }
            .flowOn(Dispatchers.IO)

    suspend fun read(name: String): String? =
        withContext(Dispatchers.IO) { unseal(name, saved.getString(name, null)) }

    suspend fun write(name: String, secret: String): Boolean = update(name) { secret }

    suspend fun remove(name: String) {
        update(name) { null }
    }

    /**
     * Replaces a secret with what [change] makes of it. Null removes it. Returns false when the
     * phone could not save it.
     */
    suspend fun update(name: String, change: (String?) -> String?): Boolean =
        withContext(Dispatchers.IO) {
            lock.withLock {
                val secret = change(unseal(name, saved.getString(name, null)))
                if (secret == null) {
                    saved.edit().remove(name).commit()
                } else {
                    val sealed = seal(name, secret) ?: return@withLock false
                    saved.edit().putString(name, sealed).commit()
                }
            }
        }

    /** Takes the key too, so that nothing can read what is left of the secrets on the disk. */
    suspend fun eraseAll() =
        withContext(Dispatchers.IO) {
            lock.withLock {
                saved.edit().clear().commit()
                orNull { keyStore().deleteEntry(KEY_NAME) }
                Unit
            }
        }

    private fun seal(name: String, secret: String): String? = orNull {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, existingKey() ?: newKey())
        cipher.updateAAD(name.toByteArray())
        Base64.encodeToString(cipher.iv + cipher.doFinal(secret.toByteArray()), Base64.NO_WRAP)
    }

    private fun unseal(name: String, sealed: String?): String? = orNull {
        val key = if (sealed == null) null else existingKey()
        if (key == null) return@orNull null
        val bytes = Base64.decode(sealed, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
        cipher.updateAAD(name.toByteArray())
        String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES))
    }

    private fun keyStore() = KeyStore.getInstance(KEY_STORE).apply { load(null) }

    private fun existingKey() = keyStore().getKey(KEY_NAME, null) as SecretKey?

    private fun newKey(): SecretKey {
        val purposes = KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEY_STORE)
        generator.init(
            KeyGenParameterSpec.Builder(KEY_NAME, purposes)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    /** Key stores differ from phone to phone and fail in many ways. None of them may crash the app. */
    private fun <T> orNull(work: () -> T?): T? =
        try {
            work()
        } catch (e: Exception) {
            Log.w("Vault", "The phone's key store or a saved secret does not work: ${e.javaClass.simpleName}")
            null
        }

    companion object {
        /** The backup rules in res/xml leave this file out. */
        const val FILE = "vault"

        private const val KEY_STORE = "AndroidKeyStore"
        private const val KEY_NAME = "ronin_vault"
        private const val CIPHER = "AES/GCM/NoPadding"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128

        /** One writer at a time, in the whole app. */
        private val lock = Mutex()
    }
}
