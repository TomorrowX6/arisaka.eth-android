package eth.arisaka.writer.data

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** One browser sign-in in progress. [state] ties GitHub's redirect to it and [codeVerifier] is the PKCE secret. */
data class PendingAuthorization(
    val state: String,
    val codeVerifier: String,
    val createdAtEpochMillis: Long,
) {
    val codeChallenge: String get() = OAuthRedirect.challengeFor(codeVerifier)

    fun isExpired(nowEpochMillis: Long): Boolean =
        nowEpochMillis !in createdAtEpochMillis - 60_000L..createdAtEpochMillis + LIFETIME_MILLIS

    fun matches(redirectState: String): Boolean =
        MessageDigest.isEqual(state.toByteArray(StandardCharsets.UTF_8), redirectState.toByteArray(StandardCharsets.UTF_8))

    private companion object {
        const val LIFETIME_MILLIS = 15 * 60_000L
    }
}

sealed interface AuthRedirect {
    val state: String

    data class Code(val code: String, override val state: String) : AuthRedirect
    data class Denied(val error: String, override val state: String) : AuthRedirect
}

object OAuthRedirect {
    /** GitHub's callback URL. Android opens it in the app once assetlinks.json verifies the domain. */
    const val APP_LINK = "https://writer.000.moe/auth/callback"

    /** Where the Worker's callback page forwards when the App Link opened in the browser instead. */
    const val CUSTOM_SCHEME = "arisaka-writer://auth/callback"

    private val random = SecureRandom()
    private val base64Url = Base64.getUrlEncoder().withoutPadding()

    fun newPending(nowEpochMillis: Long = System.currentTimeMillis()) = PendingAuthorization(
        state = randomToken(),
        codeVerifier = randomToken(),
        createdAtEpochMillis = nowEpochMillis,
    )

    fun challengeFor(codeVerifier: String): String =
        base64Url.encodeToString(MessageDigest.getInstance("SHA-256").digest(codeVerifier.toByteArray(StandardCharsets.US_ASCII)))

    /** Returns null for any URI that is not one of the two callback addresses or carries no usable result. */
    fun parse(uri: String): AuthRedirect? {
        val parsed = try { URI(uri) } catch (_: Exception) { return null }
        if (parsed.rawFragment != null) return null
        val address = "${parsed.scheme}://${parsed.rawAuthority}${parsed.rawPath}"
        if (address != APP_LINK && address != CUSTOM_SCHEME) return null
        val query = parseQuery(parsed.rawQuery ?: return null) ?: return null
        val state = query["state"]?.takeIf { it.isNotBlank() } ?: return null
        val code = query["code"]
        val error = query["error"]
        return when {
            code != null && error == null && code.isNotBlank() -> AuthRedirect.Code(code, state)
            code == null && error != null && error.isNotBlank() -> AuthRedirect.Denied(error, state)
            else -> null
        }
    }

    private fun parseQuery(rawQuery: String): Map<String, String>? {
        val values = mutableMapOf<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val separator = pair.indexOf('=')
            val key = decode(if (separator < 0) pair else pair.substring(0, separator)) ?: return null
            val value = decode(if (separator < 0) "" else pair.substring(separator + 1)) ?: return null
            // A repeated parameter is ambiguous, so the whole redirect is rejected.
            if (values.put(key, value) != null) return null
        }
        return values
    }

    private fun decode(value: String): String? = try {
        URLDecoder.decode(value, StandardCharsets.UTF_8.name())
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun randomToken(): String = ByteArray(32).also(random::nextBytes).let(base64Url::encodeToString)
}
