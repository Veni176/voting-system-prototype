package votingsystem.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import votingsystem.auth.VoterSessionResolver;

import java.util.List;

/** Registers the {@code VoterSession} parameter resolver and who may open which pages and APIs. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final VoterSessionResolver voterSessionResolver;
    private final AdminAuthInterceptor adminAuthInterceptor;
    private final AdminPageInterceptor adminPageInterceptor;

    public WebConfig(VoterSessionResolver voterSessionResolver, AdminAuthInterceptor adminAuthInterceptor,
                     AdminPageInterceptor adminPageInterceptor) {
        this.voterSessionResolver = voterSessionResolver;
        this.adminAuthInterceptor = adminAuthInterceptor;
        this.adminPageInterceptor = adminPageInterceptor;
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(voterSessionResolver);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminAuthInterceptor).addPathPatterns(
            "/admin/**", "/trustee/**",
            // The full board, register, mix and tally of every contest: for administrators and
            // their verifier only. Voters see their own area through /api/my/** and /api/ballot.
            "/api/elections", "/api/elections/**", "/api/election/**", "/api/board/**",
            "/api/contests/**", "/api/register/**", "/api/tally/**");
        // Every admin page is named admin-*.html; only the admin login page is open to everyone.
        registry.addInterceptor(adminPageInterceptor).addPathPatterns("/admin-*.html")
            .excludePathPatterns("/admin-login.html");
    }
}
