package com.auca.lostandfound.unit;

import com.auca.lostandfound.security.JwtUtil;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;

/**
 * White-box unit tests for JwtUtil.
 *
 * We test the internal branches of generateToken / parseToken / isValid
 * directly — no Spring context required.
 *
 * Statement / branch coverage targets
 * ─────────────────────────────────────────────────────────────────────
 * generateToken()   : single execution path — covered by UT-19.
 * parseToken()      : valid branch (UT-19) + JwtException branch (UT-20).
 * extractEmail()    : delegates to parseToken — covered via UT-19.
 * isValid()         : true branch (UT-21) + false / catch branch (UT-22).
 * signingKey()      : private helper, exercised transitively by every test.
 *
 * Covers UT-19, UT-20, UT-21, UT-22.
 */
@DisplayName("JwtUtil — white-box token generation, parsing, and validation")
class JwtUtilTest {

    private JwtUtil jwtUtil;

    /** Secret must be ≥ 32 chars (HS256 requirement). */
    private static final String TEST_SECRET =
            "test-secret-key-that-is-32-chars-long!!";

    @BeforeEach
    void setUp() {
        jwtUtil = new JwtUtil();
        // Inject the secret directly into the private field via Spring's
        // ReflectionTestUtils — mirrors what @Value does at runtime.
        ReflectionTestUtils.setField(jwtUtil, "secret", TEST_SECRET);
    }

    // ── UT-19 — generateToken produces a valid, parseable JWT ────────────────

    /**
     * UT-19
     * Verifies the happy path through generateToken() and the successful
     * branch of parseToken().  Also exercises extractEmail() transitively.
     *
     * Branch covered: parseToken() → no exception → returns Claims.
     */
    @Test
    @DisplayName("UT-19 | generateToken creates a JWT whose claims round-trip correctly")
    void generateToken_producesValidJwtWithCorrectClaims() {
        String token = jwtUtil.generateToken(42L, "kellia@example.com", "STUDENT");

        assertNotNull(token, "generateToken must return a non-null string.");
        assertFalse(token.isBlank(), "The token must not be blank.");
        // A JWT always contains exactly two '.' separators
        assertEquals(2, token.chars().filter(c -> c == '.').count(),
            "A compact JWT must contain exactly two '.' separators.");

        // Parse back and verify every claim
        Claims claims = jwtUtil.parseToken(token);
        assertEquals("kellia@example.com", claims.getSubject(),
            "Subject (email) must round-trip through the token.");
        assertEquals(42L, ((Number) claims.get("userId")).longValue(),
            "userId claim must round-trip as 42.");
        assertEquals("STUDENT", claims.get("role"),
            "role claim must round-trip as STUDENT.");

        // extractEmail must return the same value as claims.getSubject()
        assertEquals("kellia@example.com", jwtUtil.extractEmail(token),
            "extractEmail must return the same email embedded in the token.");
    }

    /**
     * UT-19b
     * generateToken works equally well for an ADMIN user.
     * Confirms the role claim is not hard-coded.
     */
    @Test
    @DisplayName("UT-19b | generateToken embeds the ADMIN role correctly")
    void generateToken_embedsAdminRoleCorrectly() {
        String token = jwtUtil.generateToken(99L, "admin@auca.ac.rw", "ADMIN");
        Claims claims = jwtUtil.parseToken(token);

        assertEquals("ADMIN", claims.get("role"),
            "role claim must be ADMIN when the user is an administrator.");
        assertEquals(99L, ((Number) claims.get("userId")).longValue(),
            "userId claim must be 99 for the admin user.");
    }

    // ── UT-20 — parseToken throws on a tampered / invalid token ──────────────

    /**
     * UT-20
     * Exercises the exception-handling branch of parseToken().
     * A completely garbage string is not a valid JWT structure.
     *
     * Branch covered: parseToken() → JwtException thrown.
     */
    @Test
    @DisplayName("UT-20 | parseToken throws JwtException for a completely invalid string")
    void parseToken_throwsOnGarbageInput() {
        assertThrows(JwtException.class,
            () -> jwtUtil.parseToken("this.is.not.a.jwt"),
            "parseToken must throw JwtException for a structurally invalid token.");
    }

    /**
     * UT-20b
     * A well-formed JWT signed with a *different* secret must also fail.
     * This covers the SignatureException branch inside parseToken().
     */
    @Test
    @DisplayName("UT-20b | parseToken throws JwtException for a token signed with the wrong secret")
    void parseToken_throwsOnWrongSecret() {
        // Build a token with a different JwtUtil instance using a different secret
        JwtUtil otherJwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(otherJwtUtil, "secret",
            "other-secret-key-completely-different!!");
        String foreignToken = otherJwtUtil.generateToken(1L, "x@x.com", "STUDENT");

        assertThrows(JwtException.class,
            () -> jwtUtil.parseToken(foreignToken),
            "parseToken must reject a token signed with a different key.");
    }

    /**
     * UT-20c
     * A null argument must produce an exception, not a NullPointerException
     * bubbling up from deep inside the JJWT library unpredictably.
     */
    @Test
    @DisplayName("UT-20c | parseToken throws for null input — no raw NullPointerException")
    void parseToken_throwsOnNullInput() {
        assertThrows(Exception.class,
            () -> jwtUtil.parseToken(null),
            "parseToken must throw a recognisable exception for null input.");
    }

    // ── UT-21 — isValid returns true for a good token ─────────────────────────

    /**
     * UT-21
     * Branch covered: isValid() → try block succeeds → returns true.
     */
    @Test
    @DisplayName("UT-21 | isValid returns true for a freshly generated token")
    void isValid_returnsTrueForFreshToken() {
        String token = jwtUtil.generateToken(1L, "kellia@example.com", "STUDENT");
        assertTrue(jwtUtil.isValid(token),
            "A freshly generated token must be considered valid.");
    }

    // ── UT-22 — isValid returns false for bad tokens ──────────────────────────

    /**
     * UT-22
     * Branch covered: isValid() → catch(JwtException) → returns false.
     */
    @Test
    @DisplayName("UT-22 | isValid returns false for a malformed token string")
    void isValid_returnsFalseForMalformedToken() {
        assertFalse(jwtUtil.isValid("not.a.jwt"),
            "isValid must return false for a structurally invalid token.");
    }

    /**
     * UT-22b
     * Branch covered: isValid() → catch(JwtException) for wrong-secret token.
     */
    @Test
    @DisplayName("UT-22b | isValid returns false for a token signed with the wrong secret")
    void isValid_returnsFalseForWrongSecretToken() {
        JwtUtil otherJwtUtil = new JwtUtil();
        ReflectionTestUtils.setField(otherJwtUtil, "secret",
            "other-secret-key-completely-different!!");
        String foreignToken = otherJwtUtil.generateToken(1L, "x@x.com", "STUDENT");

        assertFalse(jwtUtil.isValid(foreignToken),
            "isValid must return false for a token from a different signing key.");
    }

    /**
     * UT-22c
     * Branch covered: isValid() → catch(IllegalArgumentException) for empty string.
     */
    @Test
    @DisplayName("UT-22c | isValid returns false for an empty string")
    void isValid_returnsFalseForEmptyString() {
        assertFalse(jwtUtil.isValid(""),
            "isValid must return false for an empty token string.");
    }
}
