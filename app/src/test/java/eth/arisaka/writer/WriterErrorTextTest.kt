package eth.arisaka.writer

import eth.arisaka.writer.data.ApiException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class WriterErrorTextTest {
    @Test
    fun anotherGitHubAccountShowsWhichAccountCanWrite() {
        val text = render(ApiException(403, "account_not_allowed", "This GitHub account is not allowed"))
        assertEquals("请使用 @TomorrowX6 的 GitHub 账号登录", text)
    }

    @Test
    fun genericForbiddenDoesNotClaimMissingRepositoryWritePermission() {
        val text = render(ApiException(403, "forbidden", "GitHub denied access"))
        assertFalse(text.contains("写入权限"))
    }

    private fun render(error: Exception): String {
        // Only the pure error formatter is invoked; no Android app or network is started.
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val field = unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }
        val model = unsafeClass.getMethod("allocateInstance", Class::class.java)
            .invoke(field.get(null), WriterViewModel::class.java)
        val method = WriterViewModel::class.java.getDeclaredMethod("messageFor", Exception::class.java)
            .apply { isAccessible = true }
        return method.invoke(model, error) as String
    }
}
