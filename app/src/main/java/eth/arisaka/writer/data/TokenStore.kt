package eth.arisaka.writer.data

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
import org.json.JSONException
import org.json.JSONObject

/** Keeps GitHub user tokens in AES-GCM ciphertext protected by Android Keystore. */
class TokenStore(context: Context) {
    private val encrypted = EncryptedPreferenceStore(
        context,
        preferencesName = "arisaka_writer_tokens",
        keyAlias = "arisaka_writer_tokens_v1",
    )

    fun save(tokens: AuthTokens) {
        require(tokens.accessToken.isNotBlank() && tokens.refreshToken.isNotBlank()) { "Both tokens are required" }
        val record = JSONObject()
            .put("access_token", tokens.accessToken)
            .put("refresh_token", tokens.refreshToken)
            .put("access_expires_at", tokens.accessExpiresAtEpochMillis)
            .put("refresh_expires_at", tokens.refreshExpiresAtEpochMillis)
            .put("token_type", tokens.tokenType)
        encrypted.save(record.toString())
    }

    fun load(): AuthTokens? {
        val plaintext = encrypted.load() ?: return null
        return try {
            val record = JSONObject(plaintext)
            val tokens = AuthTokens(
                accessToken = record.getString("access_token"),
                refreshToken = record.getString("refresh_token"),
                accessExpiresAtEpochMillis = record.getLong("access_expires_at"),
                refreshExpiresAtEpochMillis = record.getLong("refresh_expires_at"),
                tokenType = record.getString("token_type"),
            )
            if (tokens.accessToken.isBlank() || tokens.refreshToken.isBlank() || tokens.isRefreshExpired()) {
                clear()
                null
            } else {
                tokens
            }
        } catch (_: JSONException) {
            clear()
            null
        }
    }

    fun clear() = encrypted.clear()
}

/** The state and PKCE verifier of a browser sign-in, kept in case Android stops the app while GitHub is open. */
class PendingAuthorizationStore(context: Context) {
    private val encrypted = EncryptedPreferenceStore(
        context,
        preferencesName = "arisaka_writer_oauth",
        keyAlias = "arisaka_writer_oauth_v1",
    )

    fun save(pending: PendingAuthorization) {
        val record = JSONObject()
            .put("state", pending.state)
            .put("code_verifier", pending.codeVerifier)
            .put("created_at", pending.createdAtEpochMillis)
        encrypted.save(record.toString())
    }

    fun load(): PendingAuthorization? {
        val plaintext = encrypted.load() ?: return null
        return try {
            val record = JSONObject(plaintext)
            PendingAuthorization(
                state = record.getString("state"),
                codeVerifier = record.getString("code_verifier"),
                createdAtEpochMillis = record.getLong("created_at"),
            )
        } catch (_: JSONException) {
            clear()
            null
        }
    }

    fun clear() = encrypted.clear()
}

/** One private editor draft, stored as an encrypted JSON or Markdown string. */
class LocalDraftStore(context: Context) {
    private val encrypted = EncryptedPreferenceStore(
        context,
        preferencesName = "arisaka_writer_draft",
        keyAlias = "arisaka_writer_draft_v1",
    )

    fun save(value: String) = encrypted.save(value)

    fun load(): String? = encrypted.load()

    fun clear() = encrypted.clear()
}

private class EncryptedPreferenceStore(
    context: Context,
    preferencesName: String,
    private val keyAlias: String,
) {
    private val preferences = context.applicationContext.getSharedPreferences(preferencesName, Context.MODE_PRIVATE)

    fun save(value: String) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val record = byteArrayOf(iv.size.toByte()) + iv + ciphertext
        preferences.edit().putString("ciphertext", Base64.encodeToString(record, Base64.NO_WRAP)).apply()
    }

    fun load(): String? {
        val encoded = preferences.getString("ciphertext", null) ?: return null
        return try {
            val record = Base64.decode(encoded, Base64.NO_WRAP)
            if (record.isEmpty()) throw GeneralSecurityException("Empty ciphertext")
            val ivLength = record[0].toInt() and 0xff
            if (ivLength !in 12..16 || record.size < 1 + ivLength + 16) {
                throw GeneralSecurityException("Invalid ciphertext")
            }
            val iv = record.copyOfRange(1, 1 + ivLength)
            val ciphertext = record.copyOfRange(1 + ivLength, record.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, iv))
            cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            clear()
            null
        } catch (_: IllegalArgumentException) {
            clear()
            null
        }
    }

    fun clear() {
        preferences.edit().remove("ciphertext").apply()
    }

    private fun secretKey(): SecretKey = synchronized(EncryptedPreferenceStore::class.java) {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        existing ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    keyAlias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                )
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }
}
