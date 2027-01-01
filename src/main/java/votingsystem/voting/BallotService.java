package votingsystem.voting;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import votingsystem.auth.VoterSession;
import votingsystem.setup.CandidateRepository;
import votingsystem.setup.Contest;
import votingsystem.setup.ContestRepository;
import votingsystem.setup.DistrictRepository;
import votingsystem.setup.Election;
import votingsystem.setup.ElectionRepository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Builds the voter's ballot: the contests in the voter's district of every
 * election that is running right now.
 *
 * <p>Example: mayoral elections run today in Sofia, Plovdiv and Ruse. A voter
 * registered in Plovdiv sees only the Plovdiv mayor contest; a voter from
 * Burgas sees nothing. The district comes from the session (which got it from
 * the register), so there is no request parameter a voter could change to see
 * another city.
 */
@Service
public class BallotService {

    private final ElectionRepository elections;
    private final ContestRepository contests;
    private final CandidateRepository candidates;
    private final DistrictRepository districts;
    private final JdbcTemplate jdbc;

    public BallotService(ElectionRepository elections, ContestRepository contests, CandidateRepository candidates,
                         DistrictRepository districts, JdbcTemplate jdbc) {
        this.elections = elections;
        this.contests = contests;
        this.candidates = candidates;
        this.districts = districts;
        this.jdbc = jdbc;
    }

    public record CandidateView(short code, String label) { }

    public record ContestView(UUID id, String name, String kind, List<CandidateView> candidates) { }

    /** One running election: the key and group the browser encrypts with, and this voter's contests in it. */
    public record ElectionBallot(UUID electionId, String electionName, Instant closesAt, String publicKey,
                                 String groupParams, String keyFingerprint, List<ContestView> contests) { }

    /** Everything the voter may vote on right now; {@code elections} is empty if nothing runs in their district. */
    public record Ballot(String districtId, String districtName, String voterName, List<ElectionBallot> elections) { }

    @Transactional(readOnly = true)
    public Ballot ballotFor(VoterSession s) {
        List<ElectionBallot> running = new ArrayList<>();
        List<String> areas = areasOf(s.districtId());
        for (UUID electionId : runningElectionIds()) {
            List<ContestView> views = areas.stream()
                .flatMap(area -> contests.findByElectionIdAndDistrictIdOrderByName(electionId, area).stream())
                .map(c -> new ContestView(c.getId(), c.getName(), c.getKind(),
                    candidates.findByIdContestIdOrderByIdCode(c.getId()).stream()
                        .map(k -> new CandidateView(k.getCode(), k.getLabel())).toList()))
                .toList();
            if (views.isEmpty()) continue;               // this election has nothing in the voter's district
            Election e = elections.findById(electionId).orElseThrow();
            running.add(new ElectionBallot(e.getId(), e.getName(), e.getClosesAt(), e.getPublicKey(),
                e.getGroupParams(), e.getKeyFingerprint(), views));
        }
        String districtName = districts.findById(s.districtId()).map(d -> d.getName()).orElse(s.districtId());
        return new Ballot(s.districtId(), districtName, s.displayName(), running);
    }

    /**
     * Where a voter votes: their municipality, the regions above it (nearest
     * first), and the whole country. A presidential contest is on everyone's
     * ballot even if their municipality has no region set.
     */
    public List<String> areasOf(String districtId) {
        List<String> areas = new ArrayList<>(jdbc.queryForList("""
            WITH RECURSIVE up(id, parent_id, depth) AS (
                SELECT id, parent_id, 0 FROM districts WHERE id = ?
                UNION ALL
                SELECT d.id, d.parent_id, up.depth + 1 FROM districts d JOIN up ON d.id = up.parent_id
                WHERE up.depth < 5)
            SELECT id FROM up ORDER BY depth""", String.class, districtId));
        for (String country : jdbc.queryForList("SELECT id FROM districts WHERE kind = 'COUNTRY' ORDER BY id", String.class)) {
            if (!areas.contains(country)) areas.add(country);
        }
        return areas;
    }

    /** Elections voters may act in now: OPEN and inside their time window. */
    private List<UUID> runningElectionIds() {
        return jdbc.queryForList("""
            SELECT id FROM elections
            WHERE status = 'OPEN' AND opens_at <= now() AND closes_at > now()
            ORDER BY closes_at, name""", UUID.class);
    }

    /**
     * Throws unless the contest is in the session's district, and returns the
     * election it belongs to. Whether that election is running right now is
     * checked separately by the caller ({@code ElectionWindow}).
     */
    @Transactional(readOnly = true)
    public UUID requireOnBallot(VoterSession s, UUID contestId) {
        Contest c = contests.findById(contestId).orElseThrow(VotingExceptions.NotYourContest::new);
        if (!areasOf(s.districtId()).contains(c.getDistrict().getId())) {
            throw new VotingExceptions.NotYourContest();
        }
        return c.getElection().getId();
    }
}
