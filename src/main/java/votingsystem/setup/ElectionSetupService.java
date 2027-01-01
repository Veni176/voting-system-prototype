package votingsystem.setup;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import votingsystem.crypto.Hashes;
import votingsystem.setup.SetupExceptions.NotFound;
import votingsystem.setup.SetupExceptions.SetupLocked;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Create, read, update and delete for the setup tables, through JPA.
 *
 * <p>Rule enforced here: once an election leaves SETUP, its contests and
 * candidates are frozen. Changing a candidate list after voters have seen it
 * (or after ballots were encrypted with its codes) would corrupt the election.
 *
 * <p>Creating a contest also creates its bulletin-board head with plain JDBC.
 * Both run in one Spring transaction, so they succeed or fail together.
 */
@Service
public class ElectionSetupService {

    private final ElectionRepository elections;
    private final DistrictRepository districts;
    private final ContestRepository contests;
    private final CandidateRepository candidates;
    private final JdbcTemplate jdbc;

    public ElectionSetupService(ElectionRepository elections, DistrictRepository districts,
                                ContestRepository contests, CandidateRepository candidates,
                                JdbcTemplate jdbc) {
        this.elections = elections;
        this.districts = districts;
        this.contests = contests;
        this.candidates = candidates;
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------- elections

    /** The fingerprint is computed here, never accepted from the caller. */
    @Transactional
    public Election createElection(String name, Instant opensAt, Instant closesAt,
                                   String groupParamsJson, String publicKeyHex) {
        return createElection(name, ElectionKind.LOCAL, opensAt, closesAt, groupParamsJson, publicKeyHex);
    }

    @Transactional
    public Election createElection(String name, ElectionKind kind, Instant opensAt, Instant closesAt,
                                   String groupParamsJson, String publicKeyHex) {
        if (!closesAt.isAfter(opensAt)) throw new IllegalArgumentException("closes_at must be after opens_at");
        Election e = new Election(name, opensAt, closesAt, groupParamsJson, publicKeyHex,
            Hashes.sha256Hex(publicKeyHex)).withKind(kind);
        return elections.save(e);
    }

    @Transactional(readOnly = true)
    public Election election(UUID id) {
        return elections.findById(id).orElseThrow(() -> new NotFound("election", id));
    }

    @Transactional
    public Election renameElection(UUID id, String name) {
        Election e = requireSetup(id);
        e.rename(name);                           // JPA writes the change at commit
        return e;
    }

    @Transactional
    public Election rescheduleElection(UUID id, Instant opensAt, Instant closesAt) {
        Election e = requireSetup(id);
        e.reschedule(opensAt, closesAt);
        return e;
    }

    // ------------------------------------------------------------- districts

    @Transactional
    public District createDistrict(String id, String name, String kind) {
        return createDistrict(id, name, kind, null);
    }

    /** {@code parentId}: the region a municipality belongs to (or null). */
    @Transactional
    public District createDistrict(String id, String name, String kind, String parentId) {
        District d = new District(id, name, kind);
        d.moveUnder(checkedRegion(d, parentId));
        return districts.save(d);
    }

    /** Puts a municipality in a МИР, or in none when {@code parentId} is empty. */
    @Transactional
    public District setRegion(String id, String parentId) {
        District d = districts.findById(id).orElseThrow(() -> new NotFound("district", id));
        d.moveUnder(checkedRegion(d, parentId));
        return d;
    }

    private String checkedRegion(District d, String parentId) {
        if (parentId == null || parentId.isBlank()) return null;
        if (!"MUNICIPALITY".equals(d.getKind())) throw new IllegalArgumentException("Only a municipality belongs to a region");
        District parent = districts.findById(parentId).orElseThrow(() -> new NotFound("district", parentId));
        if (!"REGION".equals(parent.getKind())) throw new IllegalArgumentException("A municipality can only belong to a region");
        return parentId;
    }

    @Transactional(readOnly = true)
    public List<District> allDistricts() {
        return districts.findAll();
    }

    @Transactional
    public District renameDistrict(String id, String name) {
        District d = districts.findById(id).orElseThrow(() -> new NotFound("district", id));
        d.rename(name);
        return d;
    }

    // -------------------------------------------------------------- contests

    @Transactional
    public Contest addContest(UUID electionId, String districtId, String name, String kind) {
        Election e = requireSetup(electionId);
        District d = districts.findById(districtId).orElseThrow(() -> new NotFound("district", districtId));
        if (!d.getKind().equals(e.getKind().areaKind)) {
            throw new IllegalArgumentException("This type of election is not held in this kind of area");
        }
        if (!e.getKind().contestKinds.contains(kind)) {
            throw new IllegalArgumentException("This type of election has no such contest");
        }

        UUID id = UUID.randomUUID();
        // Each contest's chain starts from a hash unique to this election key and
        // this contest, so board entries can't be moved between contests.
        String genesis = Hashes.sha256Hex(e.getKeyFingerprint() + ":" + id);

        Contest c = contests.saveAndFlush(new Contest(id, e, d, name, kind, genesis));
        // saveAndFlush sends the INSERT now, so the foreign key below can see it.
        jdbc.update("INSERT INTO board_heads (contest_id, seq, hash) VALUES (?, 0, ?)", id, genesis);
        return c;
    }

    /**
     * Adds every contest the election's type has to each of the given areas,
     * named automatically ("Кмет на община Пловдив"). For a whole-country
     * election, an empty list means the country.
     */
    @Transactional
    public List<Contest> addContestsFor(UUID electionId, List<String> districtIds) {
        Election e = requireSetup(electionId);
        List<String> areas = districtIds == null ? List.of() : districtIds;
        if (areas.isEmpty() && "COUNTRY".equals(e.getKind().areaKind)) {
            areas = districts.findAll().stream().filter(d -> "COUNTRY".equals(d.getKind())).map(District::getId).toList();
        }
        List<Contest> out = new java.util.ArrayList<>();
        for (String districtId : areas) {
            District d = districts.findById(districtId).orElseThrow(() -> new NotFound("district", districtId));
            for (String contestKind : e.getKind().contestKinds) {
                out.add(addContest(electionId, districtId, ElectionKind.contestName(contestKind, d), contestKind));
            }
        }
        return out;
    }

    /** The voter's ballot style: the contests of one district in one election. */
    @Transactional(readOnly = true)
    public List<Contest> contestsFor(UUID electionId, String districtId) {
        return contests.findByElectionIdAndDistrictIdOrderByName(electionId, districtId);
    }

    @Transactional
    public Contest renameContest(UUID contestId, String name) {
        Contest c = contest(contestId);
        requireSetup(c.getElection().getId());
        c.rename(name);
        return c;
    }

    @Transactional
    public void deleteContest(UUID contestId) {
        Contest c = contest(contestId);
        requireSetup(c.getElection().getId());
        candidates.deleteAll(candidates.findByIdContestIdOrderByIdCode(contestId));
        candidates.flush();
        jdbc.update("DELETE FROM board_heads WHERE contest_id = ? AND seq = 0", contestId);
        contests.delete(c);
    }

    // ------------------------------------------------------------ candidates

    @Transactional
    public Candidate addCandidate(UUID contestId, short code, String label) {
        Contest c = contest(contestId);
        requireSetup(c.getElection().getId());
        if (label == null || label.isBlank()) throw new IllegalArgumentException("A name is required");
        if (code < 1) throw new IllegalArgumentException("The ballot number must be at least 1");
        // save() would quietly overwrite an existing candidate with the same number.
        if (candidates.existsById(new Candidate.Key(contestId, code))) {
            throw new IllegalArgumentException("This ballot number is already used");
        }
        return candidates.save(new Candidate(contestId, code, label.trim()));
    }

    @Transactional(readOnly = true)
    public List<Candidate> candidates(UUID contestId) {
        return candidates.findByIdContestIdOrderByIdCode(contestId);
    }

    @Transactional
    public Candidate relabelCandidate(UUID contestId, short code, String label) {
        Contest c = contest(contestId);
        requireSetup(c.getElection().getId());
        Candidate cand = candidates.findById(new Candidate.Key(contestId, code))
            .orElseThrow(() -> new NotFound("candidate", contestId + "/" + code));
        cand.relabel(label);
        return cand;
    }

    @Transactional
    public void removeCandidate(UUID contestId, short code) {
        Contest c = contest(contestId);
        requireSetup(c.getElection().getId());
        candidates.deleteById(new Candidate.Key(contestId, code));
    }

    // --------------------------------------------------------------- helpers

    private Contest contest(UUID id) {
        return contests.findById(id).orElseThrow(() -> new NotFound("contest", id));
    }

    /**
     * Reads the status straight from the database, not from a cached entity:
     * lifecycle changes are made by plain SQL elsewhere, and the row is locked
     * (FOR SHARE) so the election can't be opened while this change commits.
     */
    private Election requireSetup(UUID electionId) {
        String status = jdbc.query(
            "SELECT status::text FROM elections WHERE id = ? FOR SHARE",
            rs -> rs.next() ? rs.getString(1) : null, electionId);
        if (status == null) throw new NotFound("election", electionId);
        if (!ElectionStatus.SETUP.name().equals(status)) {
            throw new SetupLocked(electionId, ElectionStatus.valueOf(status));
        }
        return election(electionId);
    }
}
