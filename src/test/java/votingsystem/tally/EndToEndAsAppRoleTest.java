package votingsystem.tally;

import org.springframework.test.context.TestPropertySource;

/**
 * Runs the complete end-to-end election (setup, login, audit, cast, close,
 * exclusions, freeze, shuffles, threshold decryption, register, signature
 * audit, retention purge) with the application connected as the restricted
 * {@code voting_app} role instead of the database owner.
 *
 * <p>If any grant in V3 is missing, a step here fails with "permission
 * denied". Flyway still migrates as the owner through its own connection.
 */
@TestPropertySource(properties = {
    "spring.flyway.user=postgres",
    "spring.flyway.password=",
    "spring.datasource.hikari.connection-init-sql=SET ROLE voting_app"
})
class EndToEndAsAppRoleTest extends EndToEndElectionTest {
}
