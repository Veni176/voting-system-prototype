package votingsystem.auth;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import votingsystem.identity.SignedChallenge;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/**
 * Login in two calls:
 * <pre>
 * POST /api/auth/challenge                      -> {nonce, payload, expiresAt}
 *      (the voter's eID signs "payload")
 * POST /api/auth/login {issuer, nonce,
 *                       signature, certificateChain} -> session cookie + {districtId, expiresAt}
 * POST /api/auth/logout
 * </pre>
 * Binary values (signature, certificates) travel as standard base64.
 */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public static final String SESSION_COOKIE = "VS_SESSION";

    private final LoginService login;

    public AuthController(LoginService login) {
        this.login = login;
    }


    /** {@code payload} is the exact text to sign; the client must not change it. */
    public record ChallengeResponse(String nonce, String payload, Instant expiresAt) { }

    public record LoginRequest(String issuer, String nonce,
                               String signature, List<String> certificateChain) { }

    public record LoginResponse(String districtId, Instant expiresAt) { }

    @PostMapping("/challenge")
    public ChallengeResponse challenge() {
        NonceService.Issued n = login.challenge();
        return new ChallengeResponse(n.nonce(), LoginPayload.voterText(n.nonce()), n.expiresAt());
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@RequestBody LoginRequest req) {
        SignedChallenge signed = new SignedChallenge(
            decode(req.signature()),
            req.certificateChain() == null ? List.of() : req.certificateChain().stream().map(AuthController::decode).toList());
        VoterSession s = login.login(req.issuer(), req.nonce(), signed);
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, sessionCookie(s.id().toString(), Duration.between(Instant.now(), s.expiresAt())))
            .body(new LoginResponse(s.districtId(), s.expiresAt()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = SESSION_COOKIE, required = false) String sessionId) {
        if (sessionId != null) {
            try {
                login.logout(UUID.fromString(sessionId));
            } catch (IllegalArgumentException ignored) {
                // not a UUID: nothing to delete
            }
        }
        return ResponseEntity.noContent()
            .header(HttpHeaders.SET_COOKIE, sessionCookie("", Duration.ZERO))
            .build();
    }

    /**
     * HttpOnly: page scripts can't read it, so injected JavaScript can't steal it.
     * Secure: sent only over HTTPS (browsers make an exception for localhost).
     * SameSite=Strict: not sent on requests started by other sites (CSRF).
     */
    static String sessionCookie(String value, Duration maxAge) {
        return cookie(SESSION_COOKIE, value, "/api", maxAge);
    }

    /** Builds a session cookie with the flags above; shared with the admin login. */
    public static String cookie(String name, String value, String path, Duration maxAge) {
        return ResponseCookie.from(name, value)
            .httpOnly(true).secure(true).sameSite("Strict").path(path).maxAge(maxAge)
            .build().toString();
    }

    public static byte[] decode(String base64) {
        if (base64 == null) return null;
        try {
            return Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            throw new votingsystem.identity.IdentityException("Malformed base64", e);
        }
    }
}
