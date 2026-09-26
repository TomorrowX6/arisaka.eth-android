package eth.arisaka.writer.data

import java.io.ByteArrayOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class WriterApiClientTest {
    @Test
    fun authorizationUrlMustPointAtGitHub() {
        withServer { server ->
            server.handle { request ->
                assertEquals("POST", request.method)
                assertEquals("/api/auth/authorize", request.path)
                val payload = JSONObject(request.body)
                assertEquals("state-1", payload.getString("state"))
                assertEquals("challenge-1", payload.getString("code_challenge"))
                TestResponse(200, """{"authorize_url":"https://github.com/login/oauth/authorize?client_id=Iv1.test&state=state-1"}""")
            }
            val client = WriterApiClient(server.url)

            assertEquals(
                "https://github.com/login/oauth/authorize?client_id=Iv1.test&state=state-1",
                client.authorizationUrl("state-1", "challenge-1"),
            )
        }
        withServer { server ->
            server.handle { TestResponse(200, """{"authorize_url":"https://github.com.evil.example/login/oauth/authorize?x=1"}""") }
            try {
                WriterApiClient(server.url).authorizationUrl("state-1", "challenge-1")
                fail("Accepted a non-GitHub authorize URL")
            } catch (error: ApiException) {
                assertEquals("invalid_authorize_url", error.code)
            }
        }
    }

    @Test
    fun exchangeSendsCodeAndVerifierAndParsesExpiringTokens() {
        withServer { server ->
            server.handle { request ->
                assertEquals("POST", request.method)
                assertEquals("/api/auth/exchange", request.path)
                assertEquals(null, request.authorization)
                val payload = JSONObject(request.body)
                assertEquals("code-1", payload.getString("code"))
                assertEquals("verifier-1", payload.getString("code_verifier"))
                TestResponse(200, """{"access_token":"ghu_value","expires_in":3600,"refresh_token":"ghr_value","refresh_token_expires_in":86400,"token_type":"bearer"}""")
            }
            val client = WriterApiClient(server.url, clock = { 1_000_000L })

            val tokens = client.exchangeAuthorizationCode("code-1", "verifier-1")
            assertEquals("ghu_value", tokens.accessToken)
            assertEquals("ghr_value", tokens.refreshToken)
            assertEquals(4_600_000L, tokens.accessExpiresAtEpochMillis)
            assertEquals(87_400_000L, tokens.refreshExpiresAtEpochMillis)
            assertFalse(tokens.isAccessExpired(1_000_000L))
        }
    }

    @Test
    fun expiredAuthorizationCodeKeepsGitHubErrorCode() {
        withServer { server ->
            server.handle { TestResponse(400, """{"error":{"code":"bad_verification_code","message":"The code passed is incorrect or expired."}}""") }
            try {
                WriterApiClient(server.url).exchangeAuthorizationCode("code-1", "verifier-1")
                fail("Expected the exchange to fail")
            } catch (error: ApiException) {
                assertEquals(400, error.status)
                assertEquals("bad_verification_code", error.code)
            }
        }
    }

    @Test
    fun getAndSavePostsUseBearerTokenAndOptimisticSha() {
        withServer { server ->
            server.handle { request ->
                assertEquals("Bearer ghu_test", request.authorization)
                when (request.path) {
                    "/api/posts" -> TestResponse(200, """{"posts":[{"slug":"hello","title":"你好","description":"摘要","pubDate":"2026-09-24","draft":true,"sha":"old"}]}""")
                    "/api/posts/hello" -> when (request.method) {
                        "GET" -> TestResponse(200, """{"slug":"hello","sha":"old","content":"---\ntitle: 你好\npublished: 2026-09-24\n---\n正文"}""")
                        "PUT" -> {
                            val payload = JSONObject(request.body)
                            assertEquals("old", payload.getString("sha"))
                            assertEquals("---\ntitle: 你好\n---\n正文", payload.getString("content"))
                            TestResponse(200, """{"slug":"hello","sha":"new","commitSha":"commit-123","url":"https://github.com/TomorrowX6/arisaka.eth/blob/main/src/content/posts/hello.md"}""")
                        }
                        else -> TestResponse(405, """{"error":"method_not_allowed"}""")
                    }
                    else -> TestResponse(404, """{"error":"not_found"}""")
                }
            }
            val client = WriterApiClient(server.url, tokenProvider = { "ghu_test" })

            val summary = client.getPosts().single()
            assertEquals("你好", summary.title)
            assertEquals("2026-09-24", summary.pubDate)
            assertEquals(true, summary.draft)
            val document = client.getPost("hello")
            assertEquals("old", document.sha)
            assertTrue(document.content.endsWith("正文"))
            val saved = client.savePost("hello", "---\ntitle: 你好\n---\n正文", "old")
            assertEquals("new", saved.sha)
            assertEquals("commit-123", saved.commitSha)
        }
    }

    @Test
    fun uploadImageSendsRawBytesWithTheirType() {
        withServer { server ->
            server.handle { request ->
                assertEquals("POST", request.method)
                assertEquals("/api/images", request.path)
                assertEquals("Bearer ghu_test", request.authorization)
                assertEquals("image/webp", request.contentType)
                assertEquals("RIFFxxxxWEBP", request.body)
                TestResponse(201, """{"url":"https://writer.000.moe/media/posts/abc.webp","key":"posts/abc.webp","size":12}""")
            }
            val client = WriterApiClient(server.url, tokenProvider = { "ghu_test" })

            val uploaded = client.uploadImage("RIFFxxxxWEBP".toByteArray(), "image/webp")
            assertEquals("https://writer.000.moe/media/posts/abc.webp", uploaded.url)
            assertEquals(12L, uploaded.size)
        }
    }

    @Test
    fun deletePostSendsShaAsQueryWithoutBody() {
        withServer { server ->
            server.handle { request ->
                assertEquals("DELETE", request.method)
                assertEquals("/api/posts/hello?sha=blob-1", request.path)
                assertEquals("Bearer ghu_test", request.authorization)
                assertEquals("", request.body)
                TestResponse(200, """{"slug":"hello","commitSha":"delete-commit"}""")
            }
            val client = WriterApiClient(server.url, tokenProvider = { "ghu_test" })

            assertEquals("delete-commit", client.deletePost("hello", "blob-1"))
        }
    }

    @Test
    fun conflictResponseRemainsDistinguishableFromOtherFailures() {
        withServer { server ->
            server.handle { TestResponse(409, """{"error":{"code":"conflict","message":"Article changed on GitHub"}}""") }
            val client = WriterApiClient(server.url, tokenProvider = { "ghu_test" })
            try {
                client.savePost("hello", "content", "stale")
                fail("Expected a conflict")
            } catch (error: ApiException) {
                assertEquals(409, error.status)
                assertEquals("conflict", error.code)
            }
        }
    }

    @Test
    fun rejectsRemoteHttpAndUnsafePostPath() {
        try {
            WriterApiClient("http://example.org")
            fail("Accepted remote insecure HTTP")
        } catch (_: IllegalArgumentException) {
            // Expected.
        }
        val client = WriterApiClient("https://writer.example.org")
        try {
            client.getPost("../private")
            fail("Accepted path traversal")
        } catch (_: IllegalArgumentException) {
            // Expected before any network call.
        }
    }

    private fun withServer(block: (TestServer) -> Unit) {
        TestServer().use(block)
    }

    private data class TestRequest(
        val method: String,
        val path: String,
        val authorization: String?,
        val body: String,
        val contentType: String? = null,
    )
    private data class TestResponse(val status: Int, val body: String)

    private class TestServer : AutoCloseable {
        private val listener = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        private var handler: (TestRequest) -> TestResponse = { TestResponse(500, "{}") }
        private val worker = thread(start = true, isDaemon = true) {
            while (!listener.isClosed) {
                try {
                    listener.accept().use { socket -> serve(socket) }
                } catch (_: java.net.SocketException) {
                    if (!listener.isClosed) throw IllegalStateException("Test server socket failed")
                }
            }
        }

        val url: String get() = "http://127.0.0.1:${listener.localPort}"

        fun handle(handler: (TestRequest) -> TestResponse) {
            this.handler = handler
        }

        private fun serve(socket: Socket) {
            socket.soTimeout = 5_000
            val input = socket.getInputStream()
            val headerBytes = ByteArrayOutputStream()
            while (!headerBytes.toByteArray().endsWithHeaderTerminator()) {
                val byte = input.read()
                if (byte < 0 || headerBytes.size() >= 16_384) return
                headerBytes.write(byte)
            }
            val lines = headerBytes.toString(StandardCharsets.US_ASCII.name()).trimEnd().split("\r\n")
            val first = lines.first().split(' ')
            val headers = lines.drop(1).mapNotNull {
                val colon = it.indexOf(':')
                if (colon < 0) null else it.substring(0, colon).lowercase() to it.substring(colon + 1).trim()
            }.toMap()
            val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
            val request = TestRequest(
                method = first[0],
                path = first[1],
                authorization = headers["authorization"],
                body = input.readNBytes(contentLength).toString(StandardCharsets.UTF_8),
                contentType = headers["content-type"],
            )
            val response = handler(request)
            val body = response.body.toByteArray(StandardCharsets.UTF_8)
            val statusText = when (response.status) {
                200 -> "OK"
                202 -> "Accepted"
                409 -> "Conflict"
                429 -> "Too Many Requests"
                else -> "Error"
            }
            socket.getOutputStream().use { output ->
                output.write("HTTP/1.1 ${response.status} $statusText\r\nContent-Type: application/json\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray(StandardCharsets.US_ASCII))
                output.write(body)
                output.flush()
            }
        }

        override fun close() {
            listener.close()
            worker.join(1_000)
        }

        private fun ByteArray.endsWithHeaderTerminator(): Boolean =
            size >= 4 && this[size - 4] == 13.toByte() && this[size - 3] == 10.toByte() &&
                this[size - 2] == 13.toByte() && this[size - 1] == 10.toByte()
    }
}
