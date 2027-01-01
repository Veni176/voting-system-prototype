package votingsystem.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Operational hardening settings: per-IP rate limits on the login endpoints.
 * (Admin access is by eID through the admin portal; see {@code AdminAuthInterceptor}.)
 */
@ConfigurationProperties(prefix = "voting.hardening")
public record HardeningProperties(int authRateLimitPerMinute) {

    public HardeningProperties {
        if (authRateLimitPerMinute < 0) authRateLimitPerMinute = 0;
    }
}
