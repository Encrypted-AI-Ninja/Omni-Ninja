package com.example.data

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import java.security.ProviderException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Keeps the user's secrets on the phone: the keys for the AI, the keyboard's clipboard list and its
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
                orNull {
                    val old = saved.getString(name, null)
                    val secret = change(open(name, old))
                    val isSaved = saved.edit().putString(name, secret?.let { seal(name, it) }).commit()
                    // Android keeps the new one in memory even if it is not on the disk, and would write it down the next time.
                    if (!isSaved) saved.edit().putString(name, old).apply()
                    isSaved
                } ?: false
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

    /** What guards the secrets now, and again after every change. */
    val protections: Flow<Protection?> = saved.changes().map { protection() }.distinctUntilChanged()

    /** What guards the secrets on this phone. Null while there are none. */
    suspend fun protection(): Protection? =
        withContext(Dispatchers.IO) {
            orNull {
                existingKey()?.let { key ->
                    val about = SecretKeyFactory.getInstance(key.algorithm, KEY_STORE).getKeySpec(key, KeyInfo::class.java)
                    protectionOf(about as KeyInfo)
                }
            }
        }

    private fun protectionOf(key: KeyInfo): Protection = when {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ->
            @Suppress("DEPRECATION") if (key.isInsideSecureHardware) Protection.Processor else Protection.Software
        key.securityLevel == KeyProperties.SECURITY_LEVEL_STRONGBOX -> Protection.Chip
        key.securityLevel == KeyProperties.SECURITY_LEVEL_SOFTWARE -> Protection.Software
        else -> Protection.Processor
    }

    /**
     * Every secret has a key of its own, and that one is locked up with the key in the key store. A security chip would
     * need seconds for a long text, but it is fast enough for a key.
     */
    private fun seal(name: String, secret: String): String {
        val ownKey = ByteArray(KEY_BYTES).also(SecureRandom()::nextBytes)
        val sealed = encrypt(existingKey() ?: newKey(), name, ownKey) + encrypt(aes(ownKey), name, secret.toByteArray())
        return Base64.encodeToString(sealed, Base64.NO_WRAP)
    }

    /** Null if there is no such secret or it is damaged. Throws if the key store does not work right now. */
    private fun open(name: String, sealed: String?): String? {
        val key = if (sealed == null) null else existingKey()
        if (key == null) return null
        return try {
            val bytes = Base64.decode(sealed, Base64.NO_WRAP)
            val ownKey = decrypt(key, name, bytes.copyOfRange(0, LOCKED_KEY_BYTES))
            String(decrypt(aes(ownKey), name, bytes.copyOfRange(LOCKED_KEY_BYTES, bytes.size)))
        } catch (_: AEADBadTagException) {
            null
        } catch (_: IllegalArgumentException) {
            null // Not even the right form.
        }
    }

    private fun unseal(name: String, sealed: String?): String? = orNull { open(name, sealed) }

    private fun encrypt(key: SecretKey, name: String, bytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(name.toByteArray())
        return cipher.iv + cipher.doFinal(bytes)
    }

    private fun decrypt(key: SecretKey, name: String, bytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(CIPHER)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BYTES * 8, bytes, 0, IV_BYTES))
        cipher.updateAAD(name.toByteArray())
        return cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES)
    }

    private fun aes(key: ByteArray) = SecretKeySpec(key, KeyProperties.KEY_ALGORITHM_AES)

    private fun keyStore() = KeyStore.getInstance(KEY_STORE).apply { load(null) }

    private fun existingKey() = keyStore().getKey(KEY_NAME, null) as SecretKey?

    /** Made inside the security chip of the phone if it has one, such as the Titan in a Pixel. */
    private fun newKey(): SecretKey {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return makeKey(keyRules())
        return try {
            makeKey(keyRules().setIsStrongBoxBacked(true))
        } catch (_: ProviderException) {
            makeKey(keyRules()) // No chip, or one that refuses.
        }
    }

    private fun makeKey(rules: KeyGenParameterSpec.Builder): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEY_STORE)
        generator.init(rules.build())
        return generator.generateKey()
    }

    private fun keyRules() =
        KeyGenParameterSpec.Builder(KEY_NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setKeySize(KEY_BYTES * 8)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)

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
        private const val KEY_BYTES = 32
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private const val LOCKED_KEY_BYTES = IV_BYTES + KEY_BYTES + TAG_BYTES

        /** One writer at a time, in the whole app. */
        private val lock = Mutex()
    }
}

/** Where the key to the vault is kept, from the strongest place to the weakest. */
enum class Protection { Chip, Processor, Software }
