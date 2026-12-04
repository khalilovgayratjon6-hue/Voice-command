package com.voicecommand.app.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** API keys, encrypted with a key that never leaves the Android Keystore. */
class SecretStore(context: Context) {

    private val preferences = context.getSharedPreferences("secrets", Context.MODE_PRIVATE)

    private val mutableSaved = MutableStateFlow(
        LlmProvider.entries.filter { preferences.contains(it.name) }.toSet(),
    )
    val saved: StateFlow<Set<LlmProvider>> = mutableSaved.asStateFlow()

    suspend fun save(provider: LlmProvider, apiKey: String): Boolean = withContext(Dispatchers.IO) {
        val value = apiKey.trim()
        if (value.isEmpty()) return@withContext false
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key())
            val sealed = cipher.iv + cipher.doFinal(value.toByteArray())
            preferences.edit().putString(provider.name, Base64.encodeToString(sealed, Base64.NO_WRAP)).apply()
            mutableSaved.value = mutableSaved.value + provider
            true
        } catch (e: GeneralSecurityException) {
            Log.e(TAG, "Could not encrypt the key", e)
            false
        }
    }

    suspend fun read(provider: LlmProvider): String? = withContext(Dispatchers.IO) {
        val stored = preferences.getString(provider.name, null) ?: return@withContext null
        try {
            val sealed = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, sealed, 0, IV_BYTES))
            String(cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES))
        } catch (e: GeneralSecurityException) {
            Log.e(TAG, "Could not decrypt the key", e)
            null
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "Stored key is damaged", e)
            null
        }
    }

    fun remove(provider: LlmProvider) {
        preferences.edit().remove(provider.name).apply()
        mutableSaved.value = mutableSaved.value - provider
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
            .apply { init(spec) }
            .generateKey()
    }

    private companion object {
        const val TAG = "SecretStore"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "voice_command_api_keys"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}
