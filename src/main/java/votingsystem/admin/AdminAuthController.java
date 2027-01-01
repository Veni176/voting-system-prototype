package votingsystem.admin;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import votingsystem.auth.AuthController;
import votingsystem.config.AdminAuthInterceptor;
import votingsystem.auth.EidAuthenticator;
import votingsystem.auth.LoginPayload;
import votingsystem.auth.NonceService;
import votingsystem.identity.SignedChallenge;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The admin portal's own login, separate from the voter login:
 * <pre>
 * POST /api/auth/admin/challenge                -> {nonce, payload, expiresAt}
 *      (the admin's own eID signs "payload", which starts with voting-system:admin-login:v1)
 * POST /api/auth/admin/login {issuer, nonce,
 *                       signature, certificateChain} -> VS_ADMIN cookie + {name, expiresAt}
 * GET  /api/auth/admin/me                       -> {name, expiresAt} or 401
 * POST /api/auth/admin/logout
 * </pre>
 *
 * <p>An admin is also a citizen: to vote they use the normal login and get a
 * normal voter session ({@code VS_SESSION}). The admin session ({@code VS_ADMIN})
 * is a different cookie backed by a different table; it opens the admin API
 * and nothing else, and it can't cast a ballot.
 */
@RestController
@RequestMapping("/api/auth/admin")
public class AdminAuthController {

    public static final String ADMIN_COOKIE = "VS_ADMIN";

    private final EidAuthenticator eid;
    private final AdminService admins;

    public AdminAuthController(EidAuthenticator eid, AdminService admins) {
        this.eid = eid;
        this.admins = admins;
    }

    public record ChallengeResponse(String nonce, String payload, Instant expiresAt) { }

    public record LoginRequest(String issuer, String nonce, String signature, List<String> certificateChain) { }

    public record Me(long id, String name, Instant expiresAt) { }

    @PostMapping("/challenge")
    public ChallengeResponse challenge() {
        NonceService.Issued n = eid.challenge();
        return new ChallengeResponse(n.nonce(), LoginPayload.adminText(n.nonce()), n.expiresAt());
    }

    @PostMapping("/login")
    public ResponseEntity<Me> login(@RequestBody LoginRequest req) {
        SignedChallenge signed = new SignedChallenge(
            AuthController.decode(req.signature()),
            req.certificateChain() == null ? List.of()
                : req.certificateChain().stream().map(AuthController::decode).toList());
        String nationalId = eid.authenticate(req.issuer(), req.nonce(), LoginPayload.adminBytes(req.nonce()), signed).nationalId();
        long adminId = admins.adminIdFor(nationalId).orElseThrow(AdminService.NotAnAdmin::new);
        AdminPrincipal a = admins.createSession(adminId);
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, adminCookie(a.sessionId().toString(),
                Duration.between(Instant.now(), a.expiresAt())))
            .body(new Me(a.id(), a.name(), a.expiresAt()));
    }

    @GetMapping("/me")
    public Me me(HttpServletRequest req) {
        AdminPrincipal a = AdminAuthInterceptor.resolve(req, admins);
        if (a == null) throw new AdminAuthInterceptor.NotAdminLoggedIn();
        return new Me(a.id(), a.name(), a.expiresAt());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = ADMIN_COOKIE, required = false) String sessionId) {
        if (sessionId != null) {
            try {
                admins.endSession(UUID.fromString(sessionId));
            } catch (IllegalArgumentException ignored) {
                // not a UUID: nothing to delete
            }
        }
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, adminCookie("", Duration.ZERO)).build();
    }

    /** Path "/" because the admin API lives under /admin, /trustee and /api/auth/admin. */
    static String adminCookie(String value, Duration maxAge) {
        return AuthController.cookie(ADMIN_COOKIE, value, "/", maxAge);
    }
}
