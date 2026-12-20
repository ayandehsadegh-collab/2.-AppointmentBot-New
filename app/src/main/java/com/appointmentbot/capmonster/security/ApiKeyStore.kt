package com.appointmentbot.capmonster.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Secure storage for the CapMonster API key. The key is never exposed to the UI or logs. */
interface ApiKeyStore {
    fun save(key: String)
    fun load(): String?
    fun delete()
    fun exists(): Boolean
}

/**
 * AES-256/GCM key lives in the Android Keystore (non-exportable); only the ciphertext and IV are
 * kept in app-private SharedPreferences. Backups are disabled in the manifest.
 */
class KeystoreApiKeyStore(context: Context) : ApiKeyStore {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun save(key: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val ciphertext = cipher.doFinal(key.toByteArray(Charsets.UTF_8))
        prefs.edit()
            .putString(K_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .putString(K_DATA, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .commit()
    }

    override fun load(): String? {
        val iv = prefs.getString(K_IV, null) ?: return null
        val data = prefs.getString(K_DATA, null) ?: return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(
                Cipher.DECRYPT_MODE,
                secretKey(),
                GCMParameterSpec(TAG_BITS, Base64.decode(iv, Base64.NO_WRAP)),
            )
            String(cipher.doFinal(Base64.decode(data, Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (e: GeneralSecurityException) {
            // Key invalidated or data corrupted: drop it so the user can re-enter the key.
            delete()
            null
        } catch (e: IllegalArgumentException) {
            delete()
            null
        }
    }

    override fun delete() {
        prefs.edit().clear().commit()
    }

    override fun exists(): Boolean = prefs.contains(K_DATA) && prefs.contains(K_IV)

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val PROVIDER = "AndroidKeyStore"
        const val ALIAS = "appointmentbot_capmonster_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val PREFS = "capmonster_secure"
        const val K_IV = "iv"
        const val K_DATA = "data"
    }
}
