package com.ahcrazy.nexusai.tools

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SearchSettings(context: Context) {
    private val prefs = context.getSharedPreferences("search_settings", Context.MODE_PRIVATE)
    var provider: SearchProvider
        get() = runCatching { SearchProvider.valueOf(prefs.getString("provider", "WIKIPEDIA") ?: "WIKIPEDIA") }.getOrDefault(SearchProvider.WIKIPEDIA)
        set(value) { prefs.edit().putString("provider", value.name).apply() }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "nexus-web-provider-key-v1"
        return (store.getKey(alias, null) as? SecretKey) ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }

    fun hasKey(provider: SearchProvider): Boolean = prefs.contains("encrypted_${provider.name}")
    fun saveKey(provider: SearchProvider, secret: String) {
        require(provider != SearchProvider.WIKIPEDIA && secret.isNotBlank() && secret.length <= 500 && secret.none { it.isWhitespace() }) { "Invalid key" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val bytes = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
        prefs.edit().putString("encrypted_${provider.name}", Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
    }
    fun clearKey(provider: SearchProvider) { prefs.edit().remove("encrypted_${provider.name}").apply() }
    fun readKey(provider: SearchProvider): String? {
        val stored = prefs.getString("encrypted_${provider.name}", null) ?: return null
        val parts = stored.split(":", limit = 2)
        require(parts.size == 2) { "Re-enter your search API key" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
        return String(cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)), Charsets.UTF_8)
    }
}
