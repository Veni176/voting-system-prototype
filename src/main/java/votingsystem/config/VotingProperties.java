package votingsystem.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import votingsystem.identity.AssuranceLevel;

import java.time.Duration;
import java.time.ZoneId;

/**
 * Typed view of the {@code voting.*} settings in application.yml.
 * Spring fills it at startup; a wrong type (e.g. a bad duration) stops the app.
 */
@ConfigurationProperties(prefix = "voting")
public record VotingProperties(
    String pepper,
    ZoneId zone,
    Duration loginNonceTtl,
    Duration sessionTtl,
    AssuranceLevel minimumAssurance,
    String qualifiedPolicyOid,
    MockEid mockEid) {

    public record MockEid(boolean enabled) { }
}
