package eth.arisaka.writer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OAuthRedirectTest {
    @Test
    fun challengeMatchesRfc7636Example() {
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            OAuthRedirect.challengeFor("dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"),
        )
    }

    @Test
    fun newSignInHasDistinctUrlSafeStateAndVerifier() {
        val pending = OAuthRedirect.newPending(nowEpochMillis = 0L)
        val tokenPattern = Regex("^[A-Za-z0-9_-]{43}$")
        assertTrue(tokenPattern.matches(pending.state))
        assertTrue(tokenPattern.matches(pending.codeVerifier))
        assertTrue(tokenPattern.matches(pending.codeChallenge))
        assertNotEquals(pending.state, pending.codeVerifier)
        assertNotEquals(pending.state, OAuthRedirect.newPending(nowEpochMillis = 0L).state)
    }

    @Test
    fun appLinkAndCustomSchemeCarryTheSameResult() {
        val expected = AuthRedirect.Code("abc123", "state-1")
        assertEquals(expected, OAuthRedirect.parse("https://writer.000.moe/auth/callback?code=abc123&state=state-1"))
        assertEquals(expected, OAuthRedirect.parse("arisaka-writer://auth/callback?state=state-1&code=abc123"))
        assertEquals(
            AuthRedirect.Denied("access_denied", "state-1"),
            OAuthRedirect.parse("arisaka-writer://auth/callback?error=access_denied&error_description=The+user+denied&state=state-1"),
        )
    }

    @Test
    fun rejectsOtherAddressesAndAmbiguousResults() {
        for (uri in listOf(
            "https://writer.000.moe.evil.example/auth/callback?code=abc&state=s",
            "https://evil.example/auth/callback?code=abc&state=s",
            "http://writer.000.moe/auth/callback?code=abc&state=s",
            "https://writer.000.moe:8443/auth/callback?code=abc&state=s",
            "https://writer.000.moe/auth/callback/extra?code=abc&state=s",
            "https://writer.000.moe/auth/callback?code=abc&state=s#fragment",
            "https://writer.000.moe/auth/callback?code=abc",
            "https://writer.000.moe/auth/callback?state=s",
            "https://writer.000.moe/auth/callback?code=abc&error=access_denied&state=s",
            "https://writer.000.moe/auth/callback?code=abc&code=other&state=s",
            "https://writer.000.moe/auth/callback?code=%zz&state=s",
            "not a uri",
        )) {
            assertNull(uri, OAuthRedirect.parse(uri))
        }
    }

    @Test
    fun pendingSignInOnlyAcceptsItsOwnStateWithinFifteenMinutes() {
        val pending = PendingAuthorization(state = "state-1", codeVerifier = "verifier", createdAtEpochMillis = 1_000_000L)
        assertTrue(pending.matches("state-1"))
        assertFalse(pending.matches("state-2"))
        assertFalse(pending.isExpired(1_000_000L + 14 * 60_000L))
        assertTrue(pending.isExpired(1_000_000L + 16 * 60_000L))
        assertTrue(pending.isExpired(1_000_000L - 2 * 60_000L))
    }
}
