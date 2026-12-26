package com.abdulrahman.hardsubocr.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * API keys are encrypted with an AES-256-GCM key that never leaves the Android Keystore
 * (the Windows build kept them as plain text in settings.json).
 */
object SecureStore {
    private const val ALIAS = "hardsubocr_api_keys"
    private const val PLAIN_PREFIX = "plain:"

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    /**
     * 3.0.56: what has been deciphered in this run of the app, by its cipher text (another one each time a key is saved). The
     * phone's safe is a call to another process and its secure chip, tens of milliseconds on many phones, and the first page
     * asks for the chosen engine's key every time a card of it opens or closes: it waited on the screen's thread each time.
     */
    private val known = java.util.concurrent.ConcurrentHashMap<String, String>()

    fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.ENCRYPT_MODE, secretKey())
            val iv = c.iv
            val ct = c.doFinal(plain.toByteArray(Charsets.UTF_8))
            Base64.encodeToString(iv + ct, Base64.NO_WRAP).also { known[it] = plain }
        } catch (e: Exception) {
            // Some rare devices have a broken keystore: keep working instead of losing the key.
            PLAIN_PREFIX + plain
        }
    }

    fun decrypt(stored: String?): String {
        if (stored.isNullOrEmpty()) return ""
        if (stored.startsWith(PLAIN_PREFIX)) return stored.removePrefix(PLAIN_PREFIX)
        known[stored]?.let { return it }
        // one asks, the others wait for what it was told (a key that could not be read is asked for again the next time)
        return synchronized(known) {
            known[stored] ?: try {
                val all = Base64.decode(stored, Base64.NO_WRAP)
                val iv = all.copyOfRange(0, 12)
                val c = Cipher.getInstance("AES/GCM/NoPadding")
                c.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
                String(c.doFinal(all, 12, all.size - 12), Charsets.UTF_8).also { known[stored] = it }
            } catch (e: Exception) {
                ""
            }
        }
    }
}
