package eth.arisaka.writer

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import eth.arisaka.writer.data.ApiException
import eth.arisaka.writer.data.AuthRedirect
import eth.arisaka.writer.data.AuthTokens
import eth.arisaka.writer.data.EditablePost
import eth.arisaka.writer.data.ImageCompressor
import eth.arisaka.writer.data.LocalDraftStore
import eth.arisaka.writer.data.OAuthRedirect
import eth.arisaka.writer.data.PendingAuthorizationStore
import eth.arisaka.writer.data.PostCodec
import eth.arisaka.writer.data.TokenStore
import eth.arisaka.writer.data.WriterApiClient
import eth.arisaka.writer.ui.EditorDocument
import eth.arisaka.writer.ui.PostSummary
import eth.arisaka.writer.ui.WriterAction
import eth.arisaka.writer.ui.WriterUiState
import eth.arisaka.writer.ui.differsFrom
import eth.arisaka.writer.ui.frontmatterOver
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/** Coordinates the native editor, an encrypted local draft, and the Worker API. */
class WriterViewModel(application: Application) : AndroidViewModel(application) {
    private val tokenStore = TokenStore(application)
    private val draftStore = LocalDraftStore(application)
    private val pendingAuthStore = PendingAuthorizationStore(application)
    private val imageCompressor = ImageCompressor(application)
    private var draftJob: Job? = null
    private val authJobs = mutableListOf<Job>()
    private val sessionGate = SessionGate()
    private var loadedPost: EditablePost? = null
    private val refreshMutex = Mutex()
    private var dirty = false
        set(value) {
            field = value
            if (state.dirty != value) state = state.copy(dirty = value)
        }

    private val restoredDraft = restoreDraft()

    /**
     * The document as last opened, created, discarded or saved. Edits are unsaved only while they differ
     * from it. A restored draft of a saved post has none, because the saved version is not kept locally.
     */
    private var baseline: EditorDocument? = when {
        restoredDraft == null -> blankDocument()
        restoredDraft.sha == null -> EditorDocument(published = restoredDraft.published)
        else -> null
    }

    var state by mutableStateOf(
        WriterUiState(
            document = restoredDraft ?: blankDocument(),
        ),
    )
        private set

    init {
        dirty = restoredDraft != null && baseline.let { it == null || restoredDraft.differsFrom(it) }
        // An untouched new post was saved as a draft by earlier versions; it holds nothing to keep.
        if (restoredDraft != null && !dirty) draftStore.clear()
        if (tokenStore.load() != null) {
            refreshAccountAndPosts()
        }
    }

    fun dispatch(action: WriterAction) {
        when (action) {
            WriterAction.StartLogin -> startLogin()
            WriterAction.Logout -> logout()
            WriterAction.NewPost -> newPost()
            is WriterAction.OpenPost -> openPost(action.slug)
            is WriterAction.UpdateDocument -> updateDocument(action.document)
            is WriterAction.Save -> savePost(action.document)
            is WriterAction.DeletePost -> deletePost(action.slug, action.sha)
            WriterAction.RefreshPosts -> refreshAccountAndPosts()
            WriterAction.DiscardChanges -> discardChanges()
            WriterAction.ClearFeedback -> state = state.copy(error = null, message = null)
        }
    }

    /** Persist the latest keystroke before Android backgrounds the editor. */
    fun flushLocalDraft() {
        if (!dirty) return
        draftJob?.cancel()
        draftStore.save(state.document.toJson().toString())
    }

    /** Called by the activity after it tried to open [WriterUiState.authorizeUrl]. */
    fun onAuthorizationLaunched(opened: Boolean) {
        state = state.copy(authorizeUrl = null, error = if (opened) state.error else "无法打开浏览器")
    }

    /** Finishes a browser sign-in from GitHub's redirect. URIs that are not a sign-in callback are ignored. */
    fun completeLogin(redirectUri: String) {
        val redirect = OAuthRedirect.parse(redirectUri) ?: return
        val pending = pendingAuthStore.load()
        pendingAuthStore.clear()
        if (pending == null || pending.isExpired(System.currentTimeMillis()) || !pending.matches(redirect.state)) {
            state = state.copy(error = "登录已过期，请重新登录")
            return
        }
        if (redirect is AuthRedirect.Denied) {
            state = state.copy(error = if (redirect.error == "access_denied") "已取消 GitHub 授权" else "GitHub 授权失败（${redirect.error}）")
            return
        }
        val code = (redirect as AuthRedirect.Code).code
        invalidateSession()
        val session = sessionGate.capture()
        launchAuth {
            state = state.copy(busy = true, error = null, message = null)
            var handedOffToRefresh = false
            try {
                val tokens = sessionGate.call(session) {
                    withContext(Dispatchers.IO) { api().exchangeAuthorizationCode(code, pending.codeVerifier) }
                }
                tokenStore.save(tokens)
                refreshAccountAndPosts()
                handedOffToRefresh = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (sessionGate.isCurrent(session)) state = state.copy(error = messageFor(error))
            } finally {
                if (sessionGate.isCurrent(session) && !handedOffToRefresh) state = state.copy(busy = false)
            }
        }
    }

    private fun startLogin() {
        invalidateSession()
        val session = sessionGate.capture()
        launchAuth {
            state = state.copy(busy = true, authorizeUrl = null, error = null, message = null)
            try {
                val pending = OAuthRedirect.newPending()
                val url = sessionGate.call(session) {
                    withContext(Dispatchers.IO) { api().authorizationUrl(pending.state, pending.codeChallenge) }
                }
                // Saved before the browser opens: Android may stop the app while GitHub is in front.
                withContext(Dispatchers.IO) { pendingAuthStore.save(pending) }
                sessionGate.requireCurrent(session)
                state = state.copy(authorizeUrl = url)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (sessionGate.isCurrent(session)) state = state.copy(error = messageFor(error))
            } finally {
                if (sessionGate.isCurrent(session)) state = state.copy(busy = false)
            }
        }
    }

    private fun logout() {
        invalidateSession()
        tokenStore.clear()
        pendingAuthStore.clear()
        loadedPost = null
        state = state.copy(account = null, authorizeUrl = null, posts = emptyList(), busy = false,
            message = null, error = null)
    }

    private fun invalidateSession() {
        sessionGate.invalidate()
        authJobs.forEach { it.cancel() }
        authJobs.clear()
    }

    private fun launchAuth(block: suspend () -> Unit): Job {
        authJobs.removeAll { it.isCompleted }
        return viewModelScope.launch { block() }.also(authJobs::add)
    }

    /** Compresses the picked image and stores it in R2. Returns the public URL to put in the post. */
    suspend fun uploadImage(uri: Uri): String {
        val session = sessionGate.capture()
        val image = withContext(Dispatchers.IO) { imageCompressor.compress(uri) }
        return withAuthorizedApi(session) { client -> client.uploadImage(image.bytes, image.contentType) }.url
    }

    private fun discardChanges() {
        draftJob?.cancel()
        draftStore.clear()
        dirty = false
        val restored = loadedPost?.toEditorDocument() ?: blankDocument()
        baseline = restored
        state = state.copy(
            document = restored,
            documentRevision = state.documentRevision + 1,
            message = null,
            error = null,
        )
    }

    private fun newPost() {
        if (dirty) {
            state = state.copy(error = "当前文章有未保存的修改，请先保存或放弃修改")
            return
        }
        loadedPost = null
        draftStore.clear()
        val blank = blankDocument()
        baseline = blank
        state = state.copy(
            document = blank,
            documentRevision = state.documentRevision + 1,
            message = null,
            error = null,
        )
    }

    private fun openPost(slug: String) {
        if (dirty) {
            state = state.copy(error = "当前文章有未保存的修改，请先保存或放弃修改")
            return
        }
        val session = sessionGate.capture()
        launchAuth {
            state = state.copy(busy = true, error = null, message = null)
            try {
                val document = withAuthorizedApi(session) { client -> client.getPost(slug) }
                val parsed = PostCodec.parse(document.slug, document.content, document.sha)
                loadedPost = parsed
                draftStore.clear()
                dirty = false
                val opened = parsed.toEditorDocument()
                baseline = opened
                state = state.copy(
                    document = opened,
                    documentRevision = state.documentRevision + 1,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (sessionGate.isCurrent(session)) state = state.copy(error = messageFor(error))
            } finally {
                if (sessionGate.isCurrent(session)) state = state.copy(busy = false)
            }
        }
    }

    private fun updateDocument(document: EditorDocument) {
        state = state.copy(document = document, error = null, message = null)
        draftJob?.cancel()
        dirty = baseline?.let(document::differsFrom) ?: true
        if (!dirty) {
            // Back to the version on GitHub, or still an empty new post: there is nothing to keep.
            draftStore.clear()
            return
        }
        draftJob = viewModelScope.launch {
            delay(500)
            withContext(Dispatchers.IO) { draftStore.save(document.toJson().toString()) }
        }
    }

    private fun savePost(document: EditorDocument) {
        val session = sessionGate.capture()
        launchAuth {
            state = state.copy(busy = true, error = null, message = null)
            try {
                // A restored draft has no in-memory original. Reload its exact GitHub
                // version before saving so unrelated frontmatter is retained.
                val prior = if (document.sha == null) null else {
                    loadedPost?.takeIf { it.slug == document.slug && it.sha == document.sha }
                        ?: withAuthorizedApi(session) { client -> client.getPost(document.slug) }.let { remote ->
                            if (remote.sha != document.sha) throw ApiException(409, "conflict")
                            PostCodec.parse(remote.slug, remote.content, remote.sha)
                        }
                }
                val post = (prior ?: EditablePost(
                    slug = document.slug,
                    title = document.title,
                    published = document.published,
                )).copy(
                    title = document.title.trim(),
                    published = document.published.trim(),
                    description = document.description.trim(),
                    tags = document.tags.split(',', '，').map(String::trim).filter(String::isNotEmpty).distinct(),
                    category = document.category.trim(),
                    draft = document.draft,
                    body = document.markdown,
                    extraFrontmatter = document.frontmatterOver(prior?.extraFrontmatter ?: emptyMap()),
                    sha = document.sha,
                )
                val content = PostCodec.serialize(post)
                val result = withAuthorizedApi(session) { client -> client.savePost(post.slug, content, post.sha) }
                loadedPost = post.copy(sha = result.sha)
                baseline = document.copy(sha = result.sha)
                val unchangedSinceSubmit = state.document == document
                state = state.copy(
                    document = state.document.copy(
                        sha = if (state.document.slug == document.slug) result.sha else null,
                    ),
                    message = if (unchangedSinceSubmit) "已保存" else "已保存；之后的修改尚未保存",
                )
                if (unchangedSinceSubmit) {
                    dirty = false
                    draftJob?.cancel()
                    draftStore.clear()
                }
                refreshPostList(session)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (sessionGate.isCurrent(session)) state = state.copy(error = messageFor(error))
            } finally {
                if (sessionGate.isCurrent(session)) state = state.copy(busy = false)
            }
        }
    }

    private fun deletePost(slug: String, sha: String) {
        val session = sessionGate.capture()
        launchAuth {
            state = state.copy(busy = true, error = null, message = null)
            try {
                withAuthorizedApi(session) { client -> client.deletePost(slug, sha) }
                if (state.document.slug == slug && state.document.sha != null) {
                    // The open document no longer exists on GitHub; saving it would recreate the post.
                    loadedPost = null
                    dirty = false
                    draftJob?.cancel()
                    draftStore.clear()
                    val blank = blankDocument()
                    baseline = blank
                    state = state.copy(document = blank, documentRevision = state.documentRevision + 1)
                }
                state = state.copy(
                    posts = state.posts.filterNot { it.slug == slug },
                    message = "已删除",
                )
                refreshPostList(session)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (sessionGate.isCurrent(session)) state = state.copy(error = messageFor(error))
            } finally {
                if (sessionGate.isCurrent(session)) state = state.copy(busy = false)
            }
        }
    }

    private fun refreshAccountAndPosts() {
        if (tokenStore.load() == null) return
        val session = sessionGate.capture()
        launchAuth {
            state = state.copy(busy = true, error = null)
            try {
                val profile = withAuthorizedApi(session) { client -> client.getMe() }
                state = state.copy(account = profile.login)
                refreshPostList(session)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                if (sessionGate.isCurrent(session)) state = state.copy(error = messageFor(error))
            } finally {
                if (sessionGate.isCurrent(session)) state = state.copy(busy = false)
            }
        }
    }

    private suspend fun refreshPostList(session: Long) {
        val posts = withAuthorizedApi(session) { client -> client.getPosts() }
        state = state.copy(posts = posts.map { PostSummary(it.slug, it.title, it.draft, it.sha, it.pubDate, it.encrypted) })
    }

    private suspend fun <T> withAuthorizedApi(session: Long, call: (WriterApiClient) -> T): T {
        sessionGate.requireCurrent(session)
        var tokens = tokenStore.load() ?: throw ApiException(401, "missing_token")
        if (tokens.isAccessExpired()) tokens = refreshTokens(tokens, session)
        try {
            return sessionGate.call(session) { withContext(Dispatchers.IO) { call(api(tokens.accessToken)) } }
        } catch (error: ApiException) {
            sessionGate.requireCurrent(session)
            if (error.status != 401 || tokens.isRefreshExpired()) throw error
            tokens = refreshTokens(tokens, session)
            return sessionGate.call(session) { withContext(Dispatchers.IO) { call(api(tokens.accessToken)) } }
        }
    }

    private suspend fun refreshTokens(old: AuthTokens, session: Long): AuthTokens = refreshMutex.withLock {
        sessionGate.requireCurrent(session)
        val current = tokenStore.load() ?: throw ApiException(401, "missing_token")
        if (current.refreshToken != old.refreshToken && !current.isAccessExpired()) {
            return@withLock current
        }
        if (current.isRefreshExpired()) {
            tokenStore.clear()
            state = state.copy(account = null)
            throw ApiException(401, "expired_refresh_token")
        }
        val renewed = sessionGate.call(session) { withContext(Dispatchers.IO) { api().refresh(current.refreshToken) } }
        tokenStore.save(renewed)
        renewed
    }

    private fun api(token: String? = null) = WriterApiClient(SERVER_URL, tokenProvider = { token })

    private fun restoreDraft(): EditorDocument? = try {
        draftStore.load()?.let { raw ->
            val value = JSONObject(raw)
            EditorDocument(
                slug = value.optString("slug"),
                title = value.optString("title"),
                published = value.optString("published"),
                description = value.optString("description"),
                tags = value.optString("tags"),
                category = value.optString("category"),
                draft = value.optBoolean("draft", true),
                markdown = value.optString("markdown"),
                image = value.optString("image"),
                encrypted = value.optBoolean("encrypted", false),
                password = value.optString("password"),
                passwordHint = value.optString("passwordHint"),
                passwordEnv = value.optString("passwordEnv"),
                sha = value.optString("sha").takeIf(String::isNotBlank),
            )
        }
    } catch (_: Exception) {
        draftStore.clear()
        null
    }

    private fun EditorDocument.toJson() = JSONObject()
        .put("slug", slug)
        .put("title", title)
        .put("published", published)
        .put("description", description)
        .put("tags", tags)
        .put("category", category)
        .put("draft", draft)
        .put("markdown", markdown)
        .put("image", image)
        .put("encrypted", encrypted)
        .put("password", password)
        .put("passwordHint", passwordHint)
        .put("passwordEnv", passwordEnv)
        .put("sha", sha ?: "")

    private fun EditablePost.toEditorDocument() = EditorDocument(
        slug = slug,
        title = title,
        published = published,
        description = description,
        tags = tags.joinToString(", "),
        category = category,
        draft = draft,
        markdown = body,
        image = extraFrontmatter["image"] as? String ?: "",
        encrypted = extraFrontmatter["encrypted"] == true,
        password = extraFrontmatter["password"] as? String ?: "",
        passwordHint = extraFrontmatter["passwordHint"] as? String ?: "",
        passwordEnv = extraFrontmatter["passwordEnv"] as? String ?: "",
        sha = sha,
    )

    private fun messageFor(error: Exception): String = when (error) {
        is ApiException -> when (error.status) {
            401 -> "GitHub 授权已失效，请重新登录"
            403 -> when (error.code) {
                "account_not_allowed" -> "请使用 @TomorrowX6 的 GitHub 账号登录"
                else -> "GitHub 拒绝访问，请检查应用授权及仓库访问权限"
            }
            404 -> "文章或服务端接口不存在"
            409 -> "GitHub 上的文章已变化，请刷新后重试"
            429 -> "请求过于频繁，请稍后重试"
            else -> "服务端请求失败（${error.status}${error.code?.let { "/$it" } ?: ""}）"
        }
        is IllegalArgumentException -> error.message ?: "输入格式不正确"
        else -> "操作失败：${error.message ?: "请检查网络后重试"}"
    }

    private companion object {
        const val SERVER_URL = "https://writer.000.moe"
        fun blankDocument() = EditorDocument(published = LocalDate.now().toString())
    }
}
