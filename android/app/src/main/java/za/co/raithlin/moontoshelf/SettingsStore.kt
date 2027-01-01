package za.co.raithlin.moontoshelf

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import za.co.raithlin.moontoshelf.ui.SettingsUiState
import java.net.URI
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class SettingsStore(context: Context, preferenceName: String = "receiver-settings") {
    private val preferences = context.getSharedPreferences(preferenceName, Context.MODE_PRIVATE)
    private val keyAlias = "${context.packageName}.$preferenceName"
    val localUsername = "moontoshelf"

    init {
        if (!preferences.contains("local-password")) {
            val bytes = ByteArray(24).also { SecureRandom().nextBytes(it) }
            val password = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
            check(preferences.edit().putString("local-password", encrypt(password)).commit()) { "Could not save receiver credential" }
        }
    }

    @Synchronized fun snapshot() = SettingsUiState(
        port = preferences.getInt("port", 8765), localUsername = localUsername,
        upstreamUrl = preferences.getString("upstream-url", "").orEmpty(),
        upstreamUser = preferences.getString("upstream-user", "").orEmpty(),
        hasUpstreamPassword = preferences.contains("upstream-password"),
    )

    @Synchronized fun receiverPassword(): String = decrypt(preferences.getString("local-password", null) ?: error("Receiver credential unavailable"))

    @Synchronized fun save(port: Int, url: String, user: String, password: String) {
        require(port in 1024..65535) { "Port must be between 1024 and 65535" }
        val cleanUrl = url.trim()
        require(cleanUrl.length <= 2048 && user.length <= 500 && password.length <= 4096) { "Settings value is too long" }
        if (cleanUrl.isNotEmpty()) {
            val uri = try { URI(cleanUrl) } catch (_: Exception) { throw IllegalArgumentException("Enter a valid upstream URL") }
            require(uri.scheme in listOf("http", "https") && !uri.host.isNullOrBlank() && uri.rawUserInfo == null && uri.fragment == null) {
                "Enter an HTTP(S) URL without embedded credentials or a fragment"
            }
            require(!(uri.host in listOf("localhost", "127.0.0.1", "::1") && (uri.port == port))) { "Upstream cannot point back to this receiver" }
        }
        val editor = preferences.edit().putInt("port", port).putString("upstream-url", cleanUrl).putString("upstream-user", user.trim())
        if (cleanUrl.isEmpty()) editor.remove("upstream-password")
        else if (password.isNotEmpty()) editor.putString("upstream-password", encrypt(password))
        check(editor.commit()) { "Could not save settings" }
    }

    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }
    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(cipher.iv, Base64.NO_WRAP) + ":" + Base64.encodeToString(encrypted, Base64.NO_WRAP)
    }
    private fun decrypt(value: String): String {
        val parts = value.split(':', limit = 2)
        require(parts.size == 2) { "Receiver credential cannot be read" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, Base64.decode(parts[0], Base64.NO_WRAP)))
        return cipher.doFinal(Base64.decode(parts[1], Base64.NO_WRAP)).toString(Charsets.UTF_8)
    }
}
