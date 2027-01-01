package votingsystem.board;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A voter checks their own ballot with the code they were shown after voting:
 * {@code <receipt hash>-<tracker>}.
 *
 * <ul>
 *   <li>The <b>receipt hash</b> (SHA-256 of the encrypted ballot) finds the
 *       ballot on the bulletin board: it was received and not changed.</li>
 *   <li>The <b>tracker</b> is the random code sealed inside the encrypted
 *       ballot. After the mix and decryption it appears in the published
 *       register next to the candidate the ballot was counted for.</li>
 * </ul>
 *
 * The mix deliberately breaks the link between a board entry and its
 * decrypted vote, so the hash alone can't show the candidate; the tracker,
 * which only the voter has, can.
 *
 * <p>No login: the path is outside {@code /api}, so the voter's session cookie
 * (path {@code /api}) isn't sent and the request doesn't say who is checking.
 * The tracker is 96 random bits, so a code can't be guessed.
 *
 * <p>This does not make the check anonymous towards the server. The request
 * holds both halves of the code, and until the voter links are deleted
 * ({@code TallyService.purgeVoterLinks}) the receipt hash leads through
 * {@code signed_ballots} to the voter. Nothing here stores the request, but a
 * server or proxy that logged it could link a voter to their vote. See
 * {@code docs/anonymity.md}.
 *
 * <pre>GET /public/ballot/{code}</pre>
 */
@RestController
public class BallotCheckController {

    private static final Pattern CODE = Pattern.compile("([0-9a-f]{64})-?([0-9a-f]{24})");

    private final JdbcTemplate jdbc;

    public BallotCheckController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** {@code status}: VALID, INVALID_CANDIDATE or DUPLICATE_TRACKER, as in the register. */
    public record CountedAs(int candidateCode, String candidateLabel, String status) { }

    /**
     * {@code excluded}: left out because the voter also voted in person.
     * {@code linksPurged}: the voter–ballot links were deleted after the count, so
     * {@code excluded} can no longer be known (it reads false).
     * {@code counted}: this contest's register is published; then {@code countedAs}
     * is the register row with this tracker, or null if there is none.
     */
    public record BallotCheck(String electionName, String electionStatus, String contestName, String districtName,
                              long boardSeq, boolean excluded, boolean linksPurged, boolean counted, CountedAs countedAs) { }

    @GetMapping("/public/ballot/{code}")
    public BallotCheck check(@PathVariable String code) {
        Matcher m = CODE.matcher(code.trim().toLowerCase(Locale.ROOT).replaceAll("\\s", ""));
        if (!m.matches()) throw new IllegalArgumentException("Invalid ballot code");
        String receipt = m.group(1), tracker = m.group(2);

        record Entry(UUID contestId, long seq, String election, String electionStatus, String contest, String district) { }
        Entry e = jdbc.query("""
            SELECT b.contest_id, b.seq, el.name, el.status::text, c.name, d.name
            FROM bulletin_board b
            JOIN contests c ON c.id = b.contest_id
            JOIN elections el ON el.id = c.election_id
            JOIN districts d ON d.id = c.district_id
            WHERE b.receipt_hash = ?""",
            rs -> rs.next() ? new Entry(rs.getObject(1, UUID.class), rs.getLong(2), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getString(6)) : null,
            receipt);
        if (e == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Ballot not found");

        Boolean excluded = jdbc.queryForObject("""
            SELECT EXISTS (SELECT 1 FROM signed_ballots
                           WHERE contest_id = ? AND board_seq = ? AND status = 'EXCLUDED_IN_PERSON')""",
            Boolean.class, e.contestId(), e.seq());
        Boolean purged = jdbc.queryForObject(
            "SELECT NOT EXISTS (SELECT 1 FROM signed_ballots WHERE contest_id = ?)", Boolean.class, e.contestId());
        Boolean counted = jdbc.queryForObject("""
            SELECT c.frozen_at IS NOT NULL AND (el.status = 'TALLIED'
                   OR EXISTS (SELECT 1 FROM register r WHERE r.contest_id = c.id))
            FROM contests c JOIN elections el ON el.id = c.election_id WHERE c.id = ?""",
            Boolean.class, e.contestId());
        CountedAs as = !Boolean.TRUE.equals(counted) ? null : jdbc.query("""
            SELECT r.candidate_code, COALESCE(k.label, ''), r.status::text
            FROM register r LEFT JOIN candidates k ON k.contest_id = r.contest_id AND k.code = r.candidate_code
            WHERE r.contest_id = ? AND r.tracker = ? ORDER BY r.pos LIMIT 1""",
            rs -> rs.next() ? new CountedAs(rs.getInt(1), rs.getString(2), rs.getString(3)) : null,
            e.contestId(), tracker);
        return new BallotCheck(e.election(), e.electionStatus(), e.contest(), e.district(), e.seq(),
            Boolean.TRUE.equals(excluded), Boolean.TRUE.equals(purged), Boolean.TRUE.equals(counted), as);
    }
}
