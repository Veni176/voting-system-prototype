package votingsystem.voting;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import votingsystem.auth.VoterSession;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The register as a logged-in voter sees it: only elections held where they
 * vote (their municipality, its МИР, the whole country), and only those
 * elections' contests. A voter from Burgas can't look anything up in Plovdiv.
 *
 * <pre>
 * GET /api/my/elections                          elections in my area that have closed
 * GET /api/my/register?electionId=..&amp;tracker=..  what my tracker code shows, plus the results
 * </pre>
 */
@RestController
@RequestMapping("/api/my")
public class MyRegisterController {

    private final JdbcTemplate jdbc;
    private final BallotService ballots;

    public MyRegisterController(JdbcTemplate jdbc, BallotService ballots) {
        this.jdbc = jdbc;
        this.ballots = ballots;
    }

    public record MyElection(UUID id, String name, String kind, String status, Instant closesAt) { }

    /** One register row matching the code. */
    public record Match(String contestName, int candidateCode, String candidateLabel, String status) { }

    public record CandidateResult(int code, String label, long votes) { }

    public record ContestResult(UUID contestId, String contestName, long validCount, long invalidCount,
                                List<CandidateResult> candidates) { }

    /** {@code results} and {@code matches} are empty until the election is counted. */
    public record Lookup(UUID electionId, String electionName, String status, List<Match> matches,
                         List<ContestResult> results) { }

    /** Elections in my area that are closed or counted, newest first. Running ones are on the vote page. */
    @GetMapping("/elections")
    public List<MyElection> elections(VoterSession s) {
        String[] areas = ballots.areasOf(s.districtId()).toArray(String[]::new);
        return jdbc.query("""
            SELECT e.id, e.name, e.kind, e.status::text, e.closes_at FROM elections e
            WHERE e.status IN ('CLOSED', 'MIXING', 'TALLIED')
              AND EXISTS (SELECT 1 FROM contests c WHERE c.election_id = e.id AND c.district_id = ANY (?))
            ORDER BY e.closes_at DESC""",
            (rs, n) -> new MyElection(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3),
                rs.getString(4), rs.getTimestamp(5).toInstant()),
            (Object) areas);
    }

    @GetMapping("/register")
    public Lookup register(VoterSession s, @RequestParam UUID electionId,
                           @RequestParam(required = false) String tracker) {
        MyElection e = elections(s).stream().filter(x -> x.id().equals(electionId)).findFirst()
            .orElseThrow(VotingExceptions.NotYourContest::new);   // not in my area (or not closed yet)
        if (!"TALLIED".equals(e.status())) {
            return new Lookup(e.id(), e.name(), e.status(), List.of(), List.of());
        }
        String[] areas = ballots.areasOf(s.districtId()).toArray(String[]::new);
        List<UUID> myContests = jdbc.queryForList(
            "SELECT id FROM contests WHERE election_id = ? AND district_id = ANY (?) ORDER BY name",
            UUID.class, electionId, areas);

        List<Match> matches = List.of();
        String t = tracker == null ? "" : tracker.trim().toLowerCase();
        if (!t.isEmpty()) {
            matches = jdbc.query("""
                SELECT c.name, r.candidate_code, COALESCE(k.label, ''), r.status::text
                FROM register r
                JOIN contests c ON c.id = r.contest_id
                LEFT JOIN candidates k ON k.contest_id = r.contest_id AND k.code = r.candidate_code
                WHERE r.contest_id = ANY (?) AND r.tracker = ?
                ORDER BY c.name""",
                (rs, n) -> new Match(rs.getString(1), rs.getInt(2), rs.getString(3), rs.getString(4)),
                myContests.toArray(UUID[]::new), t);
        }

        List<ContestResult> results = myContests.stream().map(this::result).toList();
        return new Lookup(e.id(), e.name(), e.status(), matches, results);
    }

    private ContestResult result(UUID contestId) {
        String name = jdbc.queryForObject("SELECT name FROM contests WHERE id = ?", String.class, contestId);
        List<CandidateResult> cands = jdbc.query(
            "SELECT candidate_code, label, votes FROM tally WHERE contest_id = ? ORDER BY votes DESC, candidate_code",
            (rs, n) -> new CandidateResult(rs.getInt(1), rs.getString(2), rs.getLong(3)), contestId);
        long valid = cands.stream().mapToLong(CandidateResult::votes).sum();
        Long invalid = jdbc.queryForObject(
            "SELECT count(*) FROM register WHERE contest_id = ? AND status <> 'VALID'", Long.class, contestId);
        return new ContestResult(contestId, name, valid, invalid == null ? 0 : invalid, cands);
    }
}
