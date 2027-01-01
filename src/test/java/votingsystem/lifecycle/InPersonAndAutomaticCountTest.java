package votingsystem.lifecycle;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import votingsystem.PostgresTestBase;
import votingsystem.TestEgn;
import votingsystem.admin.AdminAuthController;
import votingsystem.admin.AdminService;
import votingsystem.auth.AuthController;
import votingsystem.auth.LoginPayload;
import votingsystem.auth.LoginService;
import votingsystem.auth.VoterSession;
import votingsystem.board.BoardHash;
import votingsystem.config.VotingProperties;
import votingsystem.crypto.BallotEncoding;
import votingsystem.crypto.ElGamal;
import votingsystem.crypto.ElGamalGroup;
import votingsystem.crypto.ShamirSecretSharing;
import votingsystem.identity.SignedChallenge;
import votingsystem.mockeid.MockEidProvider;
import votingsystem.setup.ElectionSetupService;
import votingsystem.tally.SimulatedTrusteeStore;
import votingsystem.tally.TallyService;

import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * While an election runs, admins list people who voted in person; when it
 * closes, the clock applies the list, mixes, decrypts and publishes the
 * results by itself, and a listed person's online vote is not counted.
 */
class InPersonAndAutomaticCountTest extends PostgresTestBase {

    @Autowired WebApplicationContext context;
    @Autowired ElectionSetupService setup;
    @Autowired ElectionLifecycleService lifecycle;
    @Autowired ElectionClock clock;
    @Autowired TallyService tally;
    @Autowired SimulatedTrusteeStore simulated;
    @Autowired VotingProperties props;
    @Autowired MockEidProvider eid;
    @Autowired LoginService login;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminService admins;

    MockMvc http;
    final ElGamalGroup group = ElGamalGroup.STANDARD_2048;
    ShamirSecretSharing.KeyCeremony ceremony;
    UUID electionId;
    UUID contestId;
    String district;

    @BeforeEach
    void setUp() {
        long adminId = jdbc.queryForObject(
            "INSERT INTO administrators (national_id, name) VALUES (?, 'In-person Admin') RETURNING id",
            Long.class, TestEgn.random());
        Cookie adminCookie = new Cookie(AdminAuthController.ADMIN_COOKIE, admins.createSession(adminId).sessionId().toString());
        http = MockMvcBuilders.webAppContextSetup(context).defaultRequest(get("/").cookie(adminCookie)).build();

        ceremony = ShamirSecretSharing.deal(group, 2, List.of("T1", "T2", "T3"));
        Instant now = Instant.now();
        electionId = setup.createElection("In-person test", now.minus(1, ChronoUnit.HOURS), now.plus(2, ChronoUnit.HOURS),
            group.toJson(), ceremony.publicKeyHex()).getId();
        tally.saveCeremony(electionId, ceremony);
        simulated.store(electionId, ceremony);

        district = "IPV-" + UUID.randomUUID().toString().substring(0, 6);
        setup.createDistrict(district, "District " + district, "MUNICIPALITY");
        contestId = setup.addContest(electionId, district, "Mayor", "MAYOR").getId();
        setup.addCandidate(contestId, (short) 1, "Alice");
        setup.addCandidate(contestId, (short) 2, "Bob");
        lifecycle.open(electionId);
    }

    @Test
    void anInPersonVoteRemovesTheOnlineOneAndTheElectionCountsItselfWhenItCloses() throws Exception {
        String a = citizen(district), b = citizen(district), c = citizen(district), stayedHome = citizen(district);
        String elsewhere = citizen(otherDistrict());
        String aCode = vote(a, 1);
        vote(b, 2);
        String cCode = vote(c, 2);

        // The voter's ballot check, with no login: on the board, not counted yet.
        String before = checkBallot(aCode).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Boolean>read(before, "$.counted")).isFalse();
        assertThat(JsonPath.<Object>read(before, "$.countedAs")).isNull();
        assertThat(JsonPath.<String>read(before, "$.electionStatus")).isEqualTo("OPEN");

        // The admin enters c (voted online too) and someone who didn't vote online.
        addInPerson(c).andExpect(status().isCreated());
        String added = addInPerson(stayedHome).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(added, "$.nationalIdMasked")).isEqualTo("******" + stayedHome.substring(6));
        // Adding says nothing about online votes; the ID itself is never stored.
        assertThat(added).doesNotContain(stayedHome);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM in_person_voters WHERE voter_key = ? OR national_id_masked = ?",
            Long.class, stayedHome, stayedHome)).isZero();

        addInPerson(c).andExpect(status().isConflict());                       // already listed
        addInPerson(elsewhere).andExpect(status().isBadRequest());             // votes in another area
        addInPerson("1234567891").andExpect(status().isBadRequest());          // wrong check digit
        addInPerson(TestEgn.random()).andExpect(status().isNotFound());        // not in the register

        // A wrong entry can be removed while the election runs.
        String wrong = citizen(district);
        String wrongEntry = addInPerson(wrong).andReturn().getResponse().getContentAsString();
        http.perform(delete("/admin/elections/" + electionId + "/in-person/" + JsonPath.read(wrongEntry, "$.id")))
            .andExpect(status().isNoContent());
        assertThat(JsonPath.<List<Object>>read(listInPerson(), "$")).hasSize(2);

        // After a restart the shares come back from the database, sealed with the pepper.
        var reloaded = new SimulatedTrusteeStore(jdbc, lifecycle, tally, props).get(electionId);
        assertThat(reloaded).isNotNull();
        assertThat(reloaded.shares()).extracting(ShamirSecretSharing.TrusteeShare::secretShare)
            .containsExactlyElementsOf(ceremony.shares().stream().map(ShamirSecretSharing.TrusteeShare::secretShare).toList());
        assertThat(reloaded.commitments()).isEqualTo(ceremony.commitments());

        // The end time passes: the clock closes the election, then counts it.
        jdbc.update("UPDATE elections SET closes_at = now() - interval '1 second' WHERE id = ?", electionId);
        clock.tick();
        addInPerson(citizen(district)).andExpect(status().isConflict());       // too late to change the list
        clock.count();

        assertThat(jdbc.queryForObject("SELECT status::text FROM elections WHERE id = ?", String.class, electionId))
            .isEqualTo("TALLIED");
        Map<Short, Long> votes = new java.util.HashMap<>();
        jdbc.query("SELECT candidate_code, votes FROM tally WHERE contest_id = ?",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> votes.put(rs.getShort(1), rs.getLong(2)), contestId);
        assertThat(votes).containsEntry((short) 1, 1L).containsEntry((short) 2, 1L);   // c's online vote for 2 is gone

        String exclusions = http.perform(get("/api/contests/" + contestId + "/exclusions"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Integer>read(exclusions, "$.imports[0].submittedCount")).isEqualTo(2);
        assertThat(JsonPath.<Integer>read(exclusions, "$.imports[0].matchedCount")).isEqualTo(1);

        // After the count, the code shows who the ballot was counted for.
        String after = checkBallot(aCode).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Boolean>read(after, "$.counted")).isTrue();
        assertThat(JsonPath.<Integer>read(after, "$.countedAs.candidateCode")).isEqualTo(1);
        assertThat(JsonPath.<String>read(after, "$.countedAs.candidateLabel")).isEqualTo("Alice");
        assertThat(JsonPath.<String>read(after, "$.countedAs.status")).isEqualTo("VALID");
        // c also voted in person: the online ballot is on the board but was left out.
        String cAfter = checkBallot(cCode).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Boolean>read(cAfter, "$.excluded")).isTrue();
        assertThat(JsonPath.<Object>read(cAfter, "$.countedAs")).isNull();
        // The right receipt with someone else's tracker finds no vote; bad and unknown codes are refused.
        String mixed = aCode.substring(0, 65) + cCode.substring(65);
        assertThat(JsonPath.<Object>read(checkBallot(mixed).andReturn().getResponse().getContentAsString(), "$.countedAs")).isNull();
        checkBallot("abc").andExpect(status().isBadRequest());
        checkBallot("0".repeat(64) + "-" + "0".repeat(24)).andExpect(status().isNotFound());

        // A second count changes nothing.
        clock.count();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM register WHERE contest_id = ?", Long.class, contestId))
            .isEqualTo(2L);
    }

    @Test
    void theListCannotBeChangedBeforeTheElectionOpens() throws Exception {
        Instant now = Instant.now();
        UUID future = setup.createElection("Later", now.plus(1, ChronoUnit.DAYS), now.plus(2, ChronoUnit.DAYS),
            group.toJson(), ceremony.publicKeyHex()).getId();
        http.perform(post("/admin/elections/" + future + "/in-person").contentType(MediaType.APPLICATION_JSON)
                .content("{\"nationalId\":\"%s\"}".formatted(citizen(district))))
            .andExpect(status().isConflict());
    }

    // ------------------------------------------------------------------ helpers

    private org.springframework.test.web.servlet.ResultActions addInPerson(String egn) throws Exception {
        return http.perform(post("/admin/elections/" + electionId + "/in-person").contentType(MediaType.APPLICATION_JSON)
            .content("{\"nationalId\":\"%s\"}".formatted(egn)));
    }

    private String listInPerson() throws Exception {
        return http.perform(get("/admin/elections/" + electionId + "/in-person"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private String otherDistrict() {
        String id = "IPO-" + UUID.randomUUID().toString().substring(0, 6);
        setup.createDistrict(id, "Other " + id, "MUNICIPALITY");
        return id;
    }

    private String citizen(String districtId) {
        String egn = TestEgn.random();
        jdbc.update("INSERT INTO citizens (national_id, birth_date, eligible, district_id) VALUES (?, ?, true, ?)",
            egn, Date.valueOf(LocalDate.now().minusYears(30)), districtId);
        eid.enroll("PNOBG-" + egn, "Voter " + egn, "1234", true);
        return egn;
    }

    /** The public check, with no cookies at all (the default admin cookie is not sent). */
    private org.springframework.test.web.servlet.ResultActions checkBallot(String code) throws Exception {
        return MockMvcBuilders.webAppContextSetup(context).build().perform(get("/public/ballot/" + code));
    }

    /** Casts a real ballot and returns the voter's code, "<receipt hash>-<tracker>". */
    private String vote(String egn, int candidate) throws Exception {
        String nonce = login.challenge().nonce();
        var r = eid.sign(egn, "1234", LoginPayload.voterBytes(nonce));
        List<byte[]> chain = r.chain().stream().map(x -> {
            try { return x.getEncoded(); } catch (Exception e) { throw new IllegalStateException(e); }
        }).toList();
        VoterSession s = login.login("qes", nonce, new SignedChallenge(r.signature(), chain));
        Cookie cookie = new Cookie(AuthController.SESSION_COOKIE, s.id().toString());

        String tracker = BallotEncoding.randomTracker();
        var enc = ElGamal.encrypt(group, ceremony.publicKey(), contestId, tracker, (short) candidate);
        byte[] ct = enc.ciphertext().toBytes();
        String prep = http.perform(post("/api/vote/prepare").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                .content("{\"contestId\":\"%s\",\"ciphertextHash\":\"%s\"}".formatted(contestId, BoardHash.receipt(ct))))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        var sig = eid.sign(egn, "1234", JsonPath.<String>read(prep, "$.payload").getBytes(StandardCharsets.UTF_8));
        Base64.Encoder b64 = Base64.getEncoder();
        http.perform(post("/api/vote/cast").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content("""
                {"contestId":"%s","issuer":"qes","ciphertext":"%s","nonce":"%s","signature":"%s","certificateChain":["%s"]}"""
                .formatted(contestId, b64.encodeToString(ct), JsonPath.read(prep, "$.nonce"),
                    b64.encodeToString(sig.signature()), b64.encodeToString(sig.chain().get(0).getEncoded()))))
            .andExpect(status().isOk());
        return BoardHash.receipt(ct) + "-" + tracker;
    }
}
