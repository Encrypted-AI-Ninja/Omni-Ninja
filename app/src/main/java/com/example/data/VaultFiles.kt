package com.example.data

import android.content.Context
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Files that are too large for the [Vault]. On the disk there are only encrypted pieces. Every file has a key of its own, and whoever
 * owns the file keeps that key in the vault. Without it, nobody can read what is left here.
 */
class VaultFiles(context: Context) {
    private val folder = File(context.filesDir, "vault_files")

    private fun file(name: String) = File(folder, name.also { require(it.matches(Regex("[\\w-]+"))) })

    fun newKey() = ByteArray(32).also(SecureRandom()::nextBytes)

    fun delete(name: String) = file(name).delete()

    /** For Code Red. */
    fun eraseAll() {
        folder.deleteRecursively()
    }

    /** How many bytes come out of a file, without opening it. */
    fun size(name: String): Long {
        val sealed = file(name).length()
        val piece = PIECE + TAG + 4L
        return sealed / piece * PIECE + (sealed % piece - TAG - 4).coerceAtLeast(0)
    }

    /** Writes a new file. A file that is cut off in the middle can be read up to there. */
    inner class Writer(name: String, key: ByteArray) : Closeable {
        private val disk: FileOutputStream
        private val out: DataOutputStream
        private val secret = SecretKeySpec(key, "AES")
        private val buffer = ByteArray(PIECE)
        private var filled = 0
        private var number = 0L

        init {
            folder.mkdirs()
            disk = file(name).outputStream()
            out = DataOutputStream(disk.buffered())
        }

        fun write(bytes: ByteArray, count: Int = bytes.size) {
            var at = 0
            while (at < count) {
                val part = minOf(count - at, PIECE - filled)
                bytes.copyInto(buffer, filled, at, at + part)
                filled += part
                at += part
                if (filled == PIECE) seal()
            }
        }

        /** Puts everything so far on the disk, for what has to survive a crash. Costs a few bytes each time. */
        fun flush() {
            seal()
            disk.fd.sync()
        }

        private fun seal() {
            if (filled == 0) return
            val cipher = cipher(Cipher.ENCRYPT_MODE, secret, number++)
            val sealed = cipher.doFinal(buffer, 0, filled)
            out.writeInt(sealed.size)
            out.write(sealed)
            out.flush()
            filled = 0
        }

        override fun close() {
            seal()
            disk.fd.sync() // Whoever is told that it is saved may throw the older file away.
            out.close()
        }
    }

    /** Hands over the pieces one after another. Throws an [IOException] if the key is wrong or a piece was changed. */
    fun read(name: String, key: ByteArray, use: (ByteArray) -> Unit) {
        val secret = SecretKeySpec(key, "AES")
        DataInputStream(file(name).inputStream().buffered()).use { input ->
            var number = 0L
            while (true) {
                val size = try {
                    input.readInt()
                } catch (_: EOFException) {
                    return
                }
                if (size !in 1..PIECE + TAG) throw IOException("damaged")
                val sealed = ByteArray(size)
                try {
                    input.readFully(sealed)
                } catch (_: EOFException) {
                    return // The phone went out while this piece was written.
                }
                use(
                    try {
                        cipher(Cipher.DECRYPT_MODE, secret, number++).doFinal(sealed)
                    } catch (e: GeneralSecurityException) {
                        throw IOException("can't be decrypted", e)
                    },
                )
            }
        }
    }

    /** The number of a piece is part of its seal, so that nobody can change their order. A key is used for one file only. */
    private fun cipher(mode: Int, key: SecretKeySpec, number: Long): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, key, GCMParameterSpec(TAG * 8, ByteBuffer.allocate(12).putLong(4, number).array())) }

    private companion object {
        const val PIECE = 64 * 1024
        const val TAG = 16
    }
}
