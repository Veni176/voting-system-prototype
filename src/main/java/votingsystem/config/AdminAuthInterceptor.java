package votingsystem.config;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import votingsystem.admin.AdminAuthController;
import votingsystem.admin.AdminPrincipal;
import votingsystem.admin.AdminService;

import java.util.UUID;

/**
 * Guards {@code /admin/**} and {@code /trustee/**}: the request must carry a
 * valid admin session cookie ({@code VS_ADMIN}), obtained by an administrator
 * logging in with their own eID through the admin portal.
 *
 * <p>Fails closed: no cookie, an unknown or expired session, or an admin who
 * has since been removed from the list all get 401. There is no shared token
 * and no setting that turns the check off. A voter session cookie is never
 * accepted here.
 *
 * <p>On success the {@link AdminPrincipal} is stored on the request, so the
 * operations log can record who did what.
 */
@Component
public class AdminAuthInterceptor implements HandlerInterceptor {

    public static class NotAdminLoggedIn extends RuntimeException {
        public NotAdminLoggedIn() { super("Admin authentication required"); }
    }

    private final AdminService admins;

    public AdminAuthInterceptor(AdminService admins) {
        this.admins = admins;
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws Exception {
        AdminPrincipal admin = resolve(req, admins);
        if (admin != null) {
            req.setAttribute(AdminPrincipal.REQUEST_ATTRIBUTE, admin);
            return true;
        }
        res.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        res.setContentType("application/json");
        res.getWriter().write("{\"error\":\"Admin authentication required\"}");
        return false;
    }

    /** The admin behind the request's {@code VS_ADMIN} cookie, or null. */
    public static AdminPrincipal resolve(HttpServletRequest req, AdminService admins) {
        if (req.getCookies() == null) return null;
        for (Cookie c : req.getCookies()) {
            if (AdminAuthController.ADMIN_COOKIE.equals(c.getName())) {
                try {
                    return admins.findSession(UUID.fromString(c.getValue())).orElse(null);
                } catch (IllegalArgumentException notAUuid) {
                    return null;
                }
            }
        }
        return null;
    }
}
