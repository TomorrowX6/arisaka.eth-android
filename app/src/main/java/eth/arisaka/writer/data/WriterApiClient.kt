package eth.arisaka.writer.data

import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class DeviceAuthorization(
    val deviceCode: String,
    val userCode: String,
    val verificationUri: String,
    val expiresInSeconds: Long,
    val intervalSeconds: Int,
)

data class AuthTokens(
    val accessToken: String,
    val refreshToken: String,
    val accessExpiresAtEpochMillis: Long,
    val refreshExpiresAtEpochMillis: Long,
    val tokenType: String,
) {
    fun isAccessExpired(nowEpochMillis: Long = System.currentTimeMillis()): Boolean =
        nowEpochMillis >= accessExpiresAtEpochMillis - 60_000L

    fun isRefreshExpired(nowEpochMillis: Long = System.currentTimeMillis()): Boolean =
        nowEpochMillis >= refreshExpiresAtEpochMillis - 60_000L
}

sealed interface PollResult {
    data class Pending(val intervalSeconds: Int) : PollResult
    data class SlowDown(val intervalSeconds: Int) : PollResult
    data class Authorized(val tokens: AuthTokens) : PollResult
}

data class UserProfile(
    val login: String,
    val name: String?,
    val avatarUrl: String?,
)

data class PostSummary(
    val slug: String,
    val title: String?,
    val description: String?,
    val pubDate: String?,
    val draft: Boolean?,
    val sha: String?,
)

data class PostDocument(
    val slug: String,
    val sha: String,
    val content: String,
)

data class SavePostResult(
    val slug: String,
    val sha: String,
    val commitSha: String,
    val url: String,
)

/** HTTP failures expose status and machine-readable code without including secrets in messages. */
class ApiException(
    val status: Int,
    val code: String?,
    detail: String? = null,
) : Exception(detail ?: "Writer API failed with HTTP $status${code?.let { " ($it)" } ?: ""}")

/** Blocking API client. Call from Dispatchers.IO, never Android's main thread. */
class WriterApiClient(
    baseUrl: String,
    private val tokenProvider: () -> String? = { null },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val origin = validateBaseUrl(baseUrl)

    fun beginDeviceAuthorization(): DeviceAuthorization {
        val body = request("POST", "/api/auth/device", JSONObject()).json()
        return DeviceAuthorization(
            deviceCode = body.requiredString("device_code"),
            userCode = body.requiredString("user_code"),
            verificationUri = body.requiredString("verification_uri"),
            expiresInSeconds = body.requiredPositiveLong("expires_in"),
            intervalSeconds = body.requiredPositiveInt("interval"),
        )
    }

    fun pollDeviceAuthorization(deviceCode: String): PollResult {
        require(deviceCode.isNotBlank()) { "Device code is required" }
        val response = request("POST", "/api/auth/poll", JSONObject().put("device_code", deviceCode), acceptPending = true)
        val body = response.json()
        return when (response.status) {
            202 -> {
                if (body.optString("error") != "authorization_pending") throw ApiException(202, "invalid_response")
                PollResult.Pending(body.requiredPositiveInt("interval"))
            }
            429 -> {
                if (body.optString("error") != "slow_down") throw ApiException(429, "slow_down")
                PollResult.SlowDown(body.requiredPositiveInt("interval"))
            }
            else -> PollResult.Authorized(parseTokens(body))
        }
    }

    fun refresh(refreshToken: String): AuthTokens {
        require(refreshToken.isNotBlank()) { "Refresh token is required" }
        val body = request("POST", "/api/auth/refresh", JSONObject().put("refresh_token", refreshToken)).json()
        return parseTokens(body)
    }

    fun getMe(): UserProfile {
        val body = request("GET", "/api/me", authenticated = true).json()
        return UserProfile(
            login = body.requiredString("login"),
            name = body.optionalString("name"),
            avatarUrl = body.optionalString("avatar_url"),
        )
    }

    fun getPosts(): List<PostSummary> {
        val body = request("GET", "/api/posts", authenticated = true).json()
        val posts = body.optJSONArray("posts") ?: throw ApiException(200, "invalid_response")
        return (0 until posts.length()).map { index ->
            val item = posts.optJSONObject(index) ?: throw ApiException(200, "invalid_response")
            PostSummary(
                slug = PostCodec.validateSlug(item.requiredString("slug")),
                title = item.optionalString("title"),
                description = item.optionalString("description"),
                pubDate = item.optionalString("pubDate"),
                draft = item.optionalBoolean("draft"),
                sha = item.optionalString("sha"),
            )
        }
    }

    fun getPost(slug: String): PostDocument {
        val safeSlug = PostCodec.validateSlug(slug)
        val body = request("GET", "/api/posts/${encodeSegment(safeSlug)}", authenticated = true).json()
        return PostDocument(
            slug = PostCodec.validateSlug(body.requiredString("slug")),
            sha = body.requiredString("sha"),
            content = body.requiredString("content"),
        )
    }

    fun savePost(slug: String, content: String, sha: String? = null): SavePostResult {
        val safeSlug = PostCodec.validateSlug(slug)
        require(content.isNotBlank()) { "Article content is required" }
        val payload = JSONObject().put("content", content)
        if (sha != null) payload.put("sha", sha)
        val body = request("PUT", "/api/posts/${encodeSegment(safeSlug)}", payload, authenticated = true).json()
        return SavePostResult(
            slug = PostCodec.validateSlug(body.requiredString("slug")),
            sha = body.requiredString("sha"),
            commitSha = body.requiredString("commitSha"),
            url = body.requiredString("url"),
        )
    }

    /** Returns the deletion commit SHA. The Worker refuses the delete if [sha] is stale. */
    fun deletePost(slug: String, sha: String): String {
        val safeSlug = PostCodec.validateSlug(slug)
        require(sha.isNotBlank()) { "Article SHA is required" }
        val path = "/api/posts/${encodeSegment(safeSlug)}?sha=${encodeSegment(sha)}"
        return request("DELETE", path, authenticated = true).json().requiredString("commitSha")
    }

    private fun parseTokens(body: JSONObject): AuthTokens {
        val now = clock()
        val type = body.requiredString("token_type")
        if (!type.equals("bearer", ignoreCase = true)) throw ApiException(200, "invalid_token_type")
        return AuthTokens(
            accessToken = body.requiredString("access_token"),
            refreshToken = body.requiredString("refresh_token"),
            accessExpiresAtEpochMillis = expiry(now, body.requiredPositiveLong("expires_in")),
            refreshExpiresAtEpochMillis = expiry(now, body.requiredPositiveLong("refresh_token_expires_in")),
            tokenType = type,
        )
    }

    private fun expiry(now: Long, seconds: Long): Long = try {
        Math.addExact(now, Math.multiplyExact(seconds, 1_000L))
    } catch (_: ArithmeticException) {
        throw ApiException(200, "invalid_expiry")
    }

    private fun request(
        method: String,
        path: String,
        payload: JSONObject? = null,
        authenticated: Boolean = false,
        acceptPending: Boolean = false,
    ): HttpResult {
        val token = if (authenticated) tokenProvider()?.takeIf { it.isNotBlank() }
            ?: throw ApiException(401, "missing_token") else null
        val connection = URI.create("$origin$path").toURL().openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "arisaka-writer-android")
            if (token != null) connection.setRequestProperty("Authorization", "Bearer $token")
            if (payload != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(payload.toString().toByteArray(StandardCharsets.UTF_8)) }
            }
            val status = connection.responseCode
            val response = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.use { it.readBytes().toString(StandardCharsets.UTF_8) }.orEmpty()
            if (status !in 200..299 && !(acceptPending && status == 429)) {
                val error = parseJson(response)?.opt("error")
                val code = when (error) {
                    is JSONObject -> error.optString("code").takeIf { it.isNotBlank() }
                    is String -> error.takeIf { it.isNotBlank() }
                    else -> null
                }
                val message = (error as? JSONObject)?.optString("message")?.takeIf { it.isNotBlank() }
                throw ApiException(status, code, message)
            }
            return HttpResult(status, response)
        } finally {
            connection.disconnect()
        }
    }

    private data class HttpResult(val status: Int, val body: String) {
        fun json(): JSONObject = parseJson(body) ?: throw ApiException(status, "invalid_response")
    }

    companion object {
        fun validateBaseUrl(baseUrl: String): String {
            val uri = try { URI(baseUrl.trim()) } catch (_: Exception) {
                throw IllegalArgumentException("Enter a valid writer server URL")
            }
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            require(host != null && uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
                "Enter a server origin without credentials, path or query"
            }
            require(uri.path.isNullOrEmpty() || uri.path == "/") { "Enter the server origin only" }
            val local = host in setOf("localhost", "127.0.0.1", "10.0.2.2", "::1")
            require(scheme == "https" || (scheme == "http" && local)) { "Writer server must use HTTPS" }
            return URI(scheme, null, host, uri.port, null, null, null).toString().trimEnd('/')
        }

        private fun encodeSegment(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

        private fun parseJson(value: String): JSONObject? = try {
            JSONObject(value)
        } catch (_: JSONException) {
            null
        }
    }
}

private fun JSONObject.requiredString(key: String): String =
    optionalString(key)?.takeIf { it.isNotBlank() } ?: throw ApiException(200, "invalid_response")

private fun JSONObject.optionalString(key: String): String? =
    if (!has(key) || isNull(key)) null else opt(key) as? String

private fun JSONObject.optionalBoolean(key: String): Boolean? =
    if (!has(key) || isNull(key)) null else opt(key) as? Boolean

private fun JSONObject.requiredPositiveLong(key: String): Long {
    val number = opt(key) as? Number ?: throw ApiException(200, "invalid_response")
    val value = number.toLong()
    if (value <= 0 || number.toDouble() != value.toDouble()) throw ApiException(200, "invalid_response")
    return value
}

private fun JSONObject.requiredPositiveInt(key: String): Int {
    val value = requiredPositiveLong(key)
    if (value > Int.MAX_VALUE) throw ApiException(200, "invalid_response")
    return value.toInt()
}
