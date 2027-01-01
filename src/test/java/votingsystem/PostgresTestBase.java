package votingsystem;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;

/**
 * Starts one real PostgreSQL server for the whole test run and points Spring at it.
 * Flyway then runs the migrations exactly as it would in production.
 */
@SpringBootTest
public abstract class PostgresTestBase {

    private static final EmbeddedPostgres PG;

    static {
        try {
            PG = EmbeddedPostgres.builder().start();
        } catch (IOException e) {
            throw new IllegalStateException("Could not start embedded PostgreSQL", e);
        }
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try { PG.close(); } catch (IOException ignored) { }
        }));
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> PG.getJdbcUrl("postgres", "postgres"));
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "");
        // A fixed, public pepper: fine for tests, never for a real deployment.
        r.add("voting.pepper", () -> "dGVzdC1wZXBwZXItdGVzdC1wZXBwZXItdGVzdC1wZXBwZXI=");
        r.add("voting.mock-eid.enabled", () -> "true");
        // No background clock in tests: they run ElectionClock.tick() themselves.
        r.add("voting.scheduling.enabled", () -> "false");
        // Many logins from one address within a minute; HardeningTest checks the limiter on its own.
        r.add("voting.hardening.auth-rate-limit-per-minute", () -> "0");
    }
}
