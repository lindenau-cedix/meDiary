package app.mediary.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Cloudflare Access handoff: deep-link parsing and token expiry. */
class AccessTokenTest {

    private fun jwt(payloadJson: String): String {
        val encoder = java.util.Base64.getUrlEncoder().withoutPadding()
        val header = encoder.encodeToString("""{"alg":"RS256","typ":"JWT"}""".toByteArray())
        val payload = encoder.encodeToString(payloadJson.toByteArray())
        return "$header.$payload.c2lnbmF0dXJl"
    }

    private val valid = jwt("""{"exp":1893456000,"email":"me@example.com","sub":"abc"}""")

    @Test
    fun parseCallback_reads_token_expiry_and_email() {
        val t = AccessToken.parseCallback(
            "mediary://access-callback?token=$valid&exp=1893456000000&email=me%40example.com&state=abc123",
            "abc123",
        )
        assertEquals(valid, t?.jwt)
        assertEquals(1893456000000L, t?.expiresAtMs)
        assertEquals("me@example.com", t?.email)
    }

    @Test
    fun parseCallback_falls_back_to_the_jwt_payload() {
        val t = AccessToken.parseCallback("mediary://access-callback?token=$valid&state=s1", "s1")
        assertEquals(1893456000000L, t?.expiresAtMs)
        assertEquals("me@example.com", t?.email)
    }

    @Test
    fun parseCallback_refuses_a_mismatched_or_missing_state() {
        val uri = "mediary://access-callback?token=$valid&state=abc123"
        assertNull(AccessToken.parseCallback(uri, "other"))
        assertNull(AccessToken.parseCallback(uri, null))
        assertNull(AccessToken.parseCallback(uri, ""))
        assertNull(AccessToken.parseCallback("mediary://access-callback?token=$valid", "abc123"))
    }

    @Test
    fun parseCallback_refuses_other_uris() {
        assertNull(AccessToken.parseCallback("https://access-callback?token=$valid&state=s", "s"))
        assertNull(AccessToken.parseCallback("mediary://other?token=$valid&state=s", "s"))
        assertNull(AccessToken.parseCallback("mediary://access-callback?state=s", "s"))
        assertNull(AccessToken.parseCallback("not a uri", "s"))
        assertNull(AccessToken.parseCallback("mediary://access-callback?token=&state=s", "s"))
    }

    @Test
    fun expiryMs_and_email_come_from_the_payload() {
        assertEquals(1893456000000L, AccessToken.expiryMs(valid))
        assertEquals("me@example.com", AccessToken.email(valid))
    }

    @Test
    fun malformed_tokens_have_no_expiry_and_no_email() {
        for (bad in listOf("", "abc", "a.b", "a.b.c.d", "a.!!!.c", "a.${"e30"}.c")) {
            assertEquals("jwt=$bad", 0L, AccessToken.expiryMs(bad))
            assertNull("jwt=$bad", AccessToken.email(bad))
        }
    }

    @Test
    fun isExpired_uses_a_one_minute_skew() {
        val now = 1_000_000_000L
        assertFalse(AccessToken.isExpired(now + 120_000L, now))
        assertTrue(AccessToken.isExpired(now + 30_000L, now))
        assertTrue(AccessToken.isExpired(now, now))
        assertTrue(AccessToken.isExpired(0L, now))
    }
}
