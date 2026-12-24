package com.roshd.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Stores the API session token encrypted with a device-bound Android Keystore key. */
internal object AuthTokenVault {
    private const val PREFS = "roshd_database"
    private const val ENCRYPTED_KEY = "auth_token_enc"
    private const val LEGACY_KEY = "auth_token"
    private const val KEY_ALIAS = "roshd.auth.token.v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH = 12
    private const val TAG_LENGTH_BITS = 128

    fun save(context: Context, token: String) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        if (token.isBlank()) {
            prefs.edit()
                .remove(ENCRYPTED_KEY)
                .remove(LEGACY_KEY)
                .apply()
            return
        }

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())

        val encrypted = cipher.doFinal(
            token.toByteArray(StandardCharsets.UTF_8)
        )

        val packed = ByteBuffer.allocate(1 + cipher.iv.size + encrypted.size)
            .put(cipher.iv.size.toByte())
            .put(cipher.iv)
            .put(encrypted)
            .array()

        val encoded = Base64.encodeToString(packed, Base64.NO_WRAP)

        prefs.edit()
            .putString(ENCRYPTED_KEY, encoded)
            .remove(LEGACY_KEY)
            .apply()
    }

    fun read(context: Context): String {
        val prefs = context.applicationContext.getSharedPreferences(
            PREFS,
            Context.MODE_PRIVATE
        )

        val encoded = prefs.getString(ENCRYPTED_KEY, null)

        if (!encoded.isNullOrBlank()) {
            try {
                val packed = Base64.decode(encoded, Base64.NO_WRAP)

                require(packed.size > 1 + IV_LENGTH)

                val buffer = ByteBuffer.wrap(packed)
                val ivLength = buffer.get().toInt() and 0xFF

                require(ivLength == IV_LENGTH && buffer.remaining() > ivLength)

                val iv = ByteArray(ivLength).also {
                    buffer.get(it)
                }

                val ciphertext = ByteArray(buffer.remaining()).also {
                    buffer.get(it)
                }

                val cipher = Cipher.getInstance(TRANSFORMATION)

                cipher.init(
                    Cipher.DECRYPT_MODE,
                    getOrCreateKey(),
                    GCMParameterSpec(TAG_LENGTH_BITS, iv)
                )

                return String(
                    cipher.doFinal(ciphertext),
                    StandardCharsets.UTF_8
                )

            } catch (_: Exception) {
                prefs.edit().remove(ENCRYPTED_KEY).apply()
            }
        }

        val legacy = prefs.getString(LEGACY_KEY, null).orEmpty()

        if (legacy.isNotBlank()) {
            try {
                save(context, legacy)
                return legacy
            } catch (_: Exception) {
                prefs.edit().remove(LEGACY_KEY).apply()
            }
        }

        return ""
    }

    fun clear(context: Context) {
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .remove(ENCRYPTED_KEY)
            .remove(LEGACY_KEY)
            .apply()
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE)
            .apply { load(null) }

        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let {
            return it
        }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )

        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or
                KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(
                KeyProperties.ENCRYPTION_PADDING_NONE
            )
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()

        generator.init(spec)

        return generator.generateKey()
    }
}
