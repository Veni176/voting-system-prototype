package votingsystem.lifecycle;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import votingsystem.crypto.ElGamalGroup;
import votingsystem.crypto.ShamirSecretSharing;
import votingsystem.setup.Candidate;
import votingsystem.setup.Contest;
import votingsystem.setup.District;
import votingsystem.setup.Election;
import votingsystem.setup.ElectionKind;
import votingsystem.setup.ElectionSetupService;
import votingsystem.tally.SimulatedTrusteeStore;
import votingsystem.tally.TallyService;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Election authority endpoints (setup, lifecycle open/close, in-person exclusions,
 * contest freeze, register publication, signature audit export, and retention purge).
 */
@RestController
@RequestMapping("/admin")
public class AdminController {

    private final ElectionSetupService setup;
    private final ElectionLifecycleService lifecycle;
    private final TallyService tally;
    private final SimulatedTrusteeStore simulatedTrustees;
    private final AuditLogService auditLog;
    private final JdbcTemplate jdbc;

    public AdminController(ElectionSetupService setup, ElectionLifecycleService lifecycle,
                           TallyService tally, SimulatedTrusteeStore simulatedTrustees,
                           AuditLogService auditLog, JdbcTemplate jdbc) {
        this.setup = setup;
        this.lifecycle = lifecycle;
        this.tally = tally;
        this.simulatedTrustees = simulatedTrustees;
        this.auditLog = auditLog;
        this.jdbc = jdbc;
    }

    /** {@code kind}: an {@link ElectionKind} name (default LOCAL); {@code districtIds}: the areas it runs in. */
    public record CreateElectionRequest(String name, String kind, List<String> districtIds, Instant opensAt, Instant closesAt,
                                        String groupParams, String publicKey,
                                        Integer threshold, List<String> trustees) { }
    public record CreateElectionResponse(UUID id, String name, String status, String keyFingerprint,
                                         int threshold, int totalTrustees) { }
    public record CreateDistrictRequest(String id, String name, String kind, String parentId) { }
    public record AreasRequest(List<String> districtIds) { }
    public record CreateContestRequest(String districtId, String name, String kind) { }
    public record CreateCandidateRequest(short code, String label) { }
    public record RegisterCitizenRequest(String nationalId, LocalDate birthDate, boolean eligible, String districtId) { }
    public record ExclusionsRequest(List<String> nationalIds) { }

    @PostMapping("/elections")
    @ResponseStatus(HttpStatus.CREATED)
    public CreateElectionResponse createElection(@RequestBody CreateElectionRequest req) {
        requireFutureEnd(req.opensAt(), req.closesAt());
        ElectionKind kind = parseKind(req.kind());
        boolean areasGiven = req.districtIds() != null && !req.districtIds().isEmpty();
        if (req.kind() != null && !areasGiven && !"COUNTRY".equals(kind.areaKind)) {
            throw new IllegalArgumentException("Choose at least one area");
        }
        String name = req.name() == null || req.name().isBlank() ? kind.title : req.name().trim();
        String gpJson = (req.groupParams() == null || req.groupParams().isBlank())
            ? ElGamalGroup.STANDARD_2048.toJson()
            : req.groupParams();

        ShamirSecretSharing.KeyCeremony ceremony = null;
        String publicKeyHex = req.publicKey();
        int threshold = req.threshold() == null ? 2 : req.threshold();
        List<String> trustees = (req.trustees() == null || req.trustees().isEmpty())
            ? List.of("trustee-1", "trustee-2", "trustee-3")
            : req.trustees();

        if (publicKeyHex == null || publicKeyHex.isBlank()) {
            ElGamalGroup group = ElGamalGroup.fromJson(gpJson);
            ceremony = ShamirSecretSharing.deal(group, threshold, trustees);
            publicKeyHex = ceremony.publicKeyHex();
        }

        Election e = setup.createElection(name, kind, req.opensAt(), req.closesAt(), gpJson, publicKeyHex);
        if (areasGiven || (req.kind() != null && "COUNTRY".equals(kind.areaKind))) {
            setup.addContestsFor(e.getId(), req.districtIds());
        }
        if (ceremony != null) {
            tally.saveCeremony(e.getId(), ceremony);
            simulatedTrustees.store(e.getId(), ceremony);
        }
        return new CreateElectionResponse(e.getId(), e.getName(), e.getStatus().name(),
            e.getKeyFingerprint(), threshold, trustees.size());
    }

    @PostMapping("/districts")
    @ResponseStatus(HttpStatus.CREATED)
    public District createDistrict(@RequestBody CreateDistrictRequest req) {
        return setup.createDistrict(req.id(), req.name(), req.kind(), req.parentId());
    }

    /** Adds the election type's contests to more areas (SETUP only). */
    @PostMapping("/elections/{id}/areas")
    @ResponseStatus(HttpStatus.CREATED)
    public List<ContestView> addAreas(@PathVariable UUID id, @RequestBody AreasRequest req) {
        if (req.districtIds() == null || req.districtIds().isEmpty()) throw new IllegalArgumentException("Choose at least one area");
        var added = setup.addContestsFor(id, req.districtIds());
        auditLog.record("AREAS_ADDED", java.util.Map.of("electionId", id.toString(), "districtIds", req.districtIds()));
        return added.stream()
            .map(c -> new ContestView(c.getId(), id, c.getDistrict().getId(), c.getName(), c.getKind(), c.getGenesisHash()))
            .toList();
    }

    /** The election types an admin can choose, for the create form. */
    @GetMapping("/election-kinds")
    public List<KindView> electionKinds() {
        return java.util.Arrays.stream(ElectionKind.values())
            .map(k -> new KindView(k.name(), k.title, k.areaKind, k.contestKinds)).toList();
    }

    public record KindView(String id, String title, String areaKind, List<String> contestKinds) { }

    private static ElectionKind parseKind(String kind) {
        if (kind == null || kind.isBlank()) return ElectionKind.LOCAL;
        try {
            return ElectionKind.valueOf(kind);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown election type");
        }
    }

    @PostMapping("/elections/{id}/contests")
    @ResponseStatus(HttpStatus.CREATED)
    public ContestView addContest(@PathVariable UUID id, @RequestBody CreateContestRequest req) {
        Contest c = setup.addContest(id, req.districtId(), req.name(), req.kind());
        return new ContestView(c.getId(), id, req.districtId(), c.getName(), c.getKind(), c.getGenesisHash());
    }

    public record ContestView(UUID id, UUID electionId, String districtId, String name, String kind, String genesisHash) { }

    @PostMapping("/contests/{contestId}/candidates")
    @ResponseStatus(HttpStatus.CREATED)
    public Candidate addCandidate(@PathVariable UUID contestId, @RequestBody CreateCandidateRequest req) {
        Candidate c = setup.addCandidate(contestId, req.code(), req.label());
        auditLog.record("CANDIDATE_ADDED", contestDetails(contestId, "code", req.code(), "label", c.getLabel()));
        return c;
    }

    @PostMapping("/citizens")
    @ResponseStatus(HttpStatus.CREATED)
    public void addCitizen(@RequestBody RegisterCitizenRequest req) {
        jdbc.update("""
            INSERT INTO citizens (national_id, birth_date, eligible, district_id)
            VALUES (?, ?, ?, ?)
            ON CONFLICT (national_id) DO UPDATE
            SET birth_date = EXCLUDED.birth_date, eligible = EXCLUDED.eligible,
                district_id = EXCLUDED.district_id, updated_at = now()""",
            req.nationalId(), Date.valueOf(req.birthDate()), req.eligible(), req.districtId());
    }

    public record Countable(boolean automatic) { }

    /** Whether this election will be counted by itself when it closes (its trustee shares were saved). */
    @GetMapping("/elections/{id}/countable")
    public Countable countable(@PathVariable UUID id) {
        return new Countable(simulatedTrustees.get(id) != null);
    }

    /** Opens an election now. Every ballot needs a candidate, as when the clock opens it. */
    @PostMapping("/elections/{id}/open")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void open(@PathVariable UUID id) {
        Boolean incomplete = jdbc.queryForObject("""
            SELECT NOT EXISTS (SELECT 1 FROM contests WHERE election_id = ?)
                OR EXISTS (SELECT 1 FROM contests c WHERE c.election_id = ?
                           AND NOT EXISTS (SELECT 1 FROM candidates k WHERE k.contest_id = c.id))""",
            Boolean.class, id, id);
        if (Boolean.TRUE.equals(incomplete)) throw new IllegalArgumentException("Every ballot needs at least one candidate");
        lifecycle.open(id);
    }

    @PostMapping("/elections/{id}/close")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void close(@PathVariable UUID id) {
        lifecycle.close(id);
    }

    // ------------------------------------------------ editing (only while in SETUP)

    public record UpdateElectionRequest(String name, Instant opensAt, Instant closesAt) { }

    /** Name and voting window; allowed only before the election opens. */
    @PutMapping("/elections/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateElection(@PathVariable UUID id, @RequestBody UpdateElectionRequest req) {
        var changes = new java.util.LinkedHashMap<String, Object>();
        changes.put("electionId", id.toString());
        if (req.name() != null && !req.name().isBlank()) {
            setup.renameElection(id, req.name().trim());
            changes.put("name", req.name().trim());
        }
        if (req.opensAt() != null && req.closesAt() != null) {
            requireFutureEnd(req.opensAt(), req.closesAt());
            setup.rescheduleElection(id, req.opensAt(), req.closesAt());
            changes.put("opensAt", req.opensAt().toString());
            changes.put("closesAt", req.closesAt().toString());
        }
        auditLog.record("ELECTION_EDITED", changes);
    }

    @GetMapping("/districts")
    public List<DistrictView> districts() {
        // How many people the population register has under each code, so an admin can see
        // which municipality codes are really in use.
        java.util.Map<String, Long> citizens = new java.util.HashMap<>();
        jdbc.query("SELECT district_id, count(*) FROM citizens GROUP BY district_id",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> citizens.put(rs.getString(1), rs.getLong(2)));
        return setup.allDistricts().stream()
            .sorted(java.util.Comparator.comparing(District::getName))
            .map(d -> new DistrictView(d.getId(), d.getName(), d.getKind(), d.getParentId(),
                citizens.getOrDefault(d.getId(), 0L)))
            .toList();
    }

    public record DistrictView(String id, String name, String kind, String parentId, long citizens) { }

    public record RegionRequest(String parentId) { }

    /** Moves a municipality to another МИР (or out of any, with an empty parentId). */
    @PutMapping("/districts/{id}/region")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setRegion(@PathVariable String id, @RequestBody RegionRequest req) {
        setup.setRegion(id, req.parentId());
    }

    public record RenameRequest(String name) { }
    public record RelabelRequest(String label) { }

    /** Renames a ballot (SETUP only). */
    @PutMapping("/contests/{contestId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void renameContest(@PathVariable UUID contestId, @RequestBody RenameRequest req) {
        if (req.name() == null || req.name().isBlank()) throw new IllegalArgumentException("A name is required");
        setup.renameContest(contestId, req.name().trim());
        auditLog.record("CONTEST_RENAMED", contestDetails(contestId, "name", req.name().trim()));
    }

    /** Renames a candidate; the ballot number stays (SETUP only). */
    @PutMapping("/contests/{contestId}/candidates/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void relabelCandidate(@PathVariable UUID contestId, @PathVariable short code, @RequestBody RelabelRequest req) {
        if (req.label() == null || req.label().isBlank()) throw new IllegalArgumentException("A name is required");
        setup.relabelCandidate(contestId, code, req.label().trim());
        auditLog.record("CANDIDATE_RENAMED", contestDetails(contestId, "code", code, "label", req.label().trim()));
    }

    @DeleteMapping("/contests/{contestId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteContest(@PathVariable UUID contestId) {
        var details = contestDetails(contestId);
        setup.deleteContest(contestId);
        auditLog.record("CONTEST_DELETED", details);
    }

    @DeleteMapping("/contests/{contestId}/candidates/{code}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeCandidate(@PathVariable UUID contestId, @PathVariable short code) {
        setup.removeCandidate(contestId, code);
        auditLog.record("CANDIDATE_REMOVED", contestDetails(contestId, "code", code));
    }

    /** Log details for a change to one ballot: its election, id and name, plus extra key/value pairs. */
    private java.util.Map<String, Object> contestDetails(UUID contestId, Object... extra) {
        var d = new java.util.LinkedHashMap<String, Object>();
        jdbc.query("SELECT election_id, name FROM contests WHERE id = ?", rs -> {
            d.put("electionId", rs.getObject(1, UUID.class).toString());
            d.put("contest", rs.getString(2));
        }, contestId);
        d.put("contestId", contestId.toString());
        for (int i = 0; i + 1 < extra.length; i += 2) d.put((String) extra[i], extra[i + 1]);
        return d;
    }

    private static void requireFutureEnd(Instant opensAt, Instant closesAt) {
        if (opensAt == null || closesAt == null) throw new IllegalArgumentException("Start and end time are required");
        if (!closesAt.isAfter(opensAt)) throw new IllegalArgumentException("closes_at must be after opens_at");
        if (!closesAt.isAfter(Instant.now())) throw new IllegalArgumentException("The end time must be in the future");
    }

    @PostMapping("/contests/{contestId}/exclusions")
    public ElectionLifecycleService.ExclusionResult importContestExclusions(
            @PathVariable UUID contestId, @RequestBody ExclusionsRequest req) {
        return lifecycle.importExclusions(contestId, req.nationalIds());
    }

    @PostMapping("/elections/{id}/exclusions")
    public ElectionLifecycleService.ElectionExclusionResult importElectionExclusions(
            @PathVariable UUID id, @RequestBody ExclusionsRequest req) {
        return lifecycle.importElectionExclusions(id, req.nationalIds());
    }

    @PostMapping("/contests/{contestId}/freeze")
    public ElectionLifecycleService.FreezeResult freeze(@PathVariable UUID contestId) {
        return lifecycle.freezeContest(contestId);
    }

    @PostMapping("/contests/{contestId}/publish-register")
    public TallyService.PublishResult publishRegister(@PathVariable UUID contestId) {
        return tally.publishRegister(contestId);
    }

    @GetMapping("/contests/{contestId}/audit-export")
    public TallyService.SignatureAuditReport auditExport(@PathVariable UUID contestId) {
        return tally.auditSignedBallots(contestId);
    }

    @PostMapping("/contests/{contestId}/purge-voter-links")
    public PurgeResponse purgeVoterLinks(@PathVariable UUID contestId) {
        return new PurgeResponse(contestId, tally.purgeVoterLinks(contestId));
    }

    public record PurgeResponse(UUID contestId, int purgedSignedBallots) { }

    @GetMapping("/elections/{id}/audit-log")
    public List<AuditLogService.LogEntry> auditLog(@PathVariable UUID id) {
        return auditLog.forContestOrElection(id);
    }
}
