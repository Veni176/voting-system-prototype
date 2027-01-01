package votingsystem.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;
import votingsystem.PostgresTestBase;

import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The database roles, attacked directly. These hold even if the Java code
 * has a bug, because PostgreSQL itself refuses the statement.
 *
 * <p>Whether {@code voting_app} has *enough* privileges is proven separately by
 * {@code EndToEndAsAppRoleTest}, which runs a whole election as that role.
 */
class DatabaseRolesTest extends PostgresTestBase {

    static final Set<String> PRIVATE_TABLES = Set.of("citizens", "sessions", "nonces", "signed_ballots", "audit_log");

    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;

    /** Runs {@code sql} as {@code role} in its own transaction and expects PostgreSQL to refuse it. */
    void refused(String role, String sql, String expectedMessage) {
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> {
            jdbc.execute("SET LOCAL ROLE " + role);
            jdbc.execute(sql);
        }))
            .as("%s: %s", role, sql)
            .isInstanceOf(DataAccessException.class)
            .rootCause().hasMessageContaining(expectedMessage);
    }

    // ----------------------------------------------------------- voting_app

    @Test
    void appRoleCannotRewriteTheBoard() {
        for (String table : List.of("bulletin_board")) {
            refused("voting_app", "UPDATE " + table + " SET ciphertext = 'x'", "permission denied");
            refused("voting_app", "DELETE FROM " + table, "permission denied");
            refused("voting_app", "TRUNCATE " + table, "permission denied");
        }
    }

    @Test
    void appRoleCannotDisableTheAppendOnlyTriggers() {
        // Only the table owner can; the app isn't the owner.
        refused("voting_app", "ALTER TABLE bulletin_board DISABLE TRIGGER bulletin_board_no_update", "must be owner");
    }

    @Test
    void appRoleCannotEditOrEraseTheAuditLog() {
        refused("voting_app", "UPDATE audit_log SET event = 'nothing happened'", "permission denied");
        refused("voting_app", "DELETE FROM audit_log", "permission denied");
        refused("voting_app", "TRUNCATE audit_log", "permission denied");
    }

    @Test
    void appRoleCannotChangeTheSchemaOrMigrationHistory() {
        refused("voting_app", "CREATE TABLE sneaky (x int)", "permission denied");
        refused("voting_app", "DROP TABLE register", "must be owner");
        refused("voting_app", "SELECT count(*) FROM flyway_schema_history", "permission denied");
        refused("voting_app", "DELETE FROM flyway_schema_history", "permission denied");
    }

    @Test
    void everyTableAndViewIsGrantedToTheAppRole() {
        // Fails when a future migration adds a table and forgets its GRANT.
        List<String> ungranted = jdbc.queryForList("""
            SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = 'public' AND c.relkind IN ('r', 'v')
              AND c.relname <> 'flyway_schema_history'
              AND NOT has_table_privilege('voting_app', c.oid, 'SELECT')""", String.class);
        assertThat(ungranted).as("tables voting_app cannot read").isEmpty();
    }

    @Test
    void appRoleHasNoTruncateAnywhere() {
        List<String> truncatable = jdbc.queryForList("""
            SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = 'public' AND c.relkind = 'r'
              AND has_table_privilege('voting_app', c.oid, 'TRUNCATE')""", String.class);
        assertThat(truncatable).isEmpty();
    }

    // -------------------------------------------------------- public_reader

    @Test
    void publicReaderHasNoAccessAtAllToPrivateTables() {
        for (String table : PRIVATE_TABLES) {
            Boolean any = jdbc.queryForObject("""
                SELECT has_table_privilege('public_reader', ?, 'SELECT')
                    OR has_table_privilege('public_reader', ?, 'INSERT')
                    OR has_table_privilege('public_reader', ?, 'UPDATE')
                    OR has_table_privilege('public_reader', ?, 'DELETE')""",
                Boolean.class, table, table, table, table);
            assertThat(any).as("public_reader on %s", table).isFalse();
        }
    }

    @Test
    void publicReaderCannotWriteAnything() {
        List<String> writable = jdbc.queryForList("""
            SELECT c.relname FROM pg_class c JOIN pg_namespace n ON n.oid = c.relnamespace
            WHERE n.nspname = 'public' AND c.relkind = 'r'
              AND (has_table_privilege('public_reader', c.oid, 'INSERT')
                OR has_table_privilege('public_reader', c.oid, 'UPDATE')
                OR has_table_privilege('public_reader', c.oid, 'DELETE')
                OR has_table_privilege('public_reader', c.oid, 'TRUNCATE'))""", String.class);
        assertThat(writable).isEmpty();
        refused("public_reader", "INSERT INTO districts (id, name, kind) VALUES ('X', 'X', 'X')", "permission denied");
    }
}
