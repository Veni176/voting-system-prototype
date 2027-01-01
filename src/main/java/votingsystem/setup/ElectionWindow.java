package votingsystem.setup;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import votingsystem.config.VotingProperties;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Answers "may voters act in this election right now?": status OPEN and the
 * current time inside [opens_at, closes_at). Read fresh from the database on
 * every call, because status changes are made by SQL elsewhere.
 */
@Component
public class ElectionWindow {

    public static class NotOpen extends RuntimeException {
        public NotOpen(String message) { super(message); }
    }

    /** The open election, with the calendar day used for age checks. */
    public record OpenElection(UUID id, LocalDate electionDay) { }

    private final JdbcTemplate jdbc;
    private final VotingProperties props;

    public ElectionWindow(JdbcTemplate jdbc, VotingProperties props) {
        this.jdbc = jdbc;
        this.props = props;
    }

    public OpenElection requireOpen(UUID electionId) {
        return jdbc.query(
            "SELECT status::text, opens_at, closes_at FROM elections WHERE id = ?",
            rs -> {
                if (!rs.next()) throw new NotOpen("No such election");
                if (!"OPEN".equals(rs.getString(1))) throw new NotOpen("Election is not open");
                Instant opens = rs.getObject(2, Timestamp.class).toInstant();
                Instant closes = rs.getObject(3, Timestamp.class).toInstant();
                Instant now = Instant.now();
                if (now.isBefore(opens) || !now.isBefore(closes)) {
                    throw new NotOpen("Outside the voting window");
                }
                return new OpenElection(electionId, opens.atZone(props.zone()).toLocalDate());
            },
            electionId);
    }
}
