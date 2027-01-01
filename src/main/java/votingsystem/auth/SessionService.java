package votingsystem.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import votingsystem.config.VotingProperties;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** Short-lived voter sessions, stored in the {@code sessions} table. */
@Service
public class SessionService {

    private final JdbcTemplate jdbc;
    private final VotingProperties props;

    public SessionService(JdbcTemplate jdbc, VotingProperties props) {
        this.jdbc = jdbc;
        this.props = props;
    }

    /** The session id is a random UUID (122 random bits), used as the cookie value. */
    public VoterSession create(String voterKey, String districtId) {
        return create(voterKey, districtId, null);
    }

    public VoterSession create(String voterKey, String districtId, String displayName) {
        UUID id = UUID.randomUUID();
        Instant expires = Instant.now().plus(props.sessionTtl());
        jdbc.update("""
            INSERT INTO sessions (id, voter_key, district_id, expires_at, display_name)
            VALUES (?, ?, ?, ?, ?)""", id, voterKey, districtId, Timestamp.from(expires), displayName);
        return new VoterSession(id, voterKey, districtId, expires, displayName);
    }

    /** The session if it exists and hasn't expired. */
    public Optional<VoterSession> find(UUID id) {
        return jdbc.query("""
            SELECT id, voter_key, district_id, expires_at, display_name FROM sessions
            WHERE id = ? AND expires_at > now()""",
            (rs, n) -> new VoterSession(
                rs.getObject(1, UUID.class), rs.getString(2).trim(),
                rs.getString(3), rs.getTimestamp(4).toInstant(), rs.getString(5)),
            id).stream().findFirst();
    }

    public void delete(UUID id) {
        jdbc.update("DELETE FROM sessions WHERE id = ?", id);
    }

    /** Removes expired sessions; to be called periodically. */
    public int purgeExpired() {
        return jdbc.update("DELETE FROM sessions WHERE expires_at <= now()");
    }
}
