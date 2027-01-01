package votingsystem.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import votingsystem.admin.AdminService;

/**
 * Pages only administrators may open (the admin page, the bulletin board and
 * the verifier). Anyone else is sent to the admin login page instead of
 * getting the page.
 */
@Component
public class AdminPageInterceptor implements HandlerInterceptor {

    private final AdminService admins;

    public AdminPageInterceptor(AdminService admins) {
        this.admins = admins;
    }

    @Override
    public boolean preHandle(HttpServletRequest req, HttpServletResponse res, Object handler) throws Exception {
        if (AdminAuthInterceptor.resolve(req, admins) != null) return true;
        res.sendRedirect("/admin-login.html");
        return false;
    }
}
