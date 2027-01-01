package votingsystem.config;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Registers the settings records and turns on the scheduled jobs. */
@Configuration
@EnableConfigurationProperties({VotingProperties.class, HardeningProperties.class, votingsystem.admin.AdminProperties.class})
public class VotingConfig {

    /**
     * The clock that opens and closes elections, and the cleanup job.
     * Tests switch this off ({@code voting.scheduling.enabled=false}) and call
     * the jobs themselves, so nothing changes state in the middle of a test.
     */
    @Configuration
    @EnableScheduling
    @ConditionalOnProperty(name = "voting.scheduling.enabled", havingValue = "true", matchIfMissing = true)
    static class Scheduling { }
}
