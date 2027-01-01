package votingsystem.tally;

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
import votingsystem.crypto.BallotEncoding;
import votingsystem.crypto.ElGamal;
import votingsystem.crypto.ElGamalCiphertext;
import votingsystem.crypto.ElGamalGroup;
import votingsystem.crypto.ShamirSecretSharing;
import votingsystem.crypto.VerifiableShuffle;
import votingsystem.identity.SignedChallenge;
import votingsystem.lifecycle.ElectionLifecycleService;
import votingsystem.mockeid.MockEidProvider;
import votingsystem.setup.Contest;
import votingsystem.setup.ElectionSetupService;
import votingsystem.voting.BallotPayload;
import votingsystem.voting.CastService;

import java.math.BigInteger;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full end-to-end election test:
 * real 2048-bit ElGamal, Schnorr PoK, in-person exclusions,
 * contest freeze, 3-trustee verifiable shuffle + Shamir DLEQ threshold decryption,
 * public board/register/tally endpoints, signature audit export, and retention purge.
 */
class EndToEndElectionTest extends PostgresTestBase {

    @Autowired WebApplicationContext context;
    @Autowired ElectionSetupService setup;
    @Autowired ElectionLifecycleService lifecycle;
    @Autowired TallyService tally;
    @Autowired SimulatedTrusteeStore simulated;
    @Autowired MockEidProvider eid;
    @Autowired LoginService login;
    @Autowired CastService casting;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminService admins;

    MockMvc http;
    final ElGamalGroup group = ElGamalGroup.STANDARD_2048;
    ShamirSecretSharing.KeyCeremony ceremony;
    UUID electionId;
    String district;
    UUID contestId;

    @BeforeEach
    void setUp() {
        // The admin and trustee calls below need an admin session (VS_ADMIN cookie).
        // How an admin gets one through the eID login is tested in AdminLoginTest.
        long adminId = jdbc.queryForObject(
            "INSERT INTO administrators (national_id, name) VALUES (?, 'E2E Admin') RETURNING id",
            Long.class, TestEgn.random());
        Cookie adminCookie = new Cookie(AdminAuthController.ADMIN_COOKIE,
            admins.createSession(adminId).sessionId().toString());
        http = MockMvcBuilders.webAppContextSetup(context).defaultRequest(get("/").cookie(adminCookie)).build();
        ceremony = ShamirSecretSharing.deal(group, 2, List.of("T1", "T2", "T3"));

        Instant now = Instant.now();
        electionId = setup.createElection(
            "E2E Election",
            now.minus(1, ChronoUnit.HOURS),
            now.plus(2, ChronoUnit.HOURS),
            group.toJson(),
            ceremony.publicKeyHex()).getId();
        tally.saveCeremony(electionId, ceremony);
        simulated.store(electionId, ceremony);

        district = "E2E-" + UUID.randomUUID().toString().substring(0, 6);
        setup.createDistrict(district, "District " + district, "MUNICIPALITY");
        Contest c = setup.addContest(electionId, district, "Mayor", "MAYOR");
        contestId = c.getId();
        setup.addCandidate(contestId, (short) 1, "Alice");
        setup.addCandidate(contestId, (short) 2, "Bob");
        lifecycle.open(electionId);
    }

    private String enrollVoter() {
        String egn = TestEgn.random();
        jdbc.update("INSERT INTO citizens (national_id, birth_date, eligible, district_id) VALUES (?, ?, true, ?)",
            egn, Date.valueOf(LocalDate.now().minusYears(30)), district);
        eid.enroll("PNOBG-" + egn, "Voter " + egn, "1234", true);
        return egn;
    }

    private Cookie loginCookie(String egn) {
        String nonce = login.challenge().nonce();
        var r = eid.sign(egn, "1234", LoginPayload.voterBytes(nonce));
        List<byte[]> chain = r.chain().stream().map(c -> {
            try { return c.getEncoded(); } catch (Exception e) { throw new IllegalStateException(e); }
        }).toList();
        VoterSession s = login.login("qes", nonce, new SignedChallenge(r.signature(), chain));
        return new Cookie(AuthController.SESSION_COOKIE, s.id().toString());
    }

    private String castBallot(Cookie cookie, String egn, String tracker, short candidateCode) throws Exception {
        var enc = ElGamal.encrypt(group, ceremony.publicKey(), contestId, tracker, candidateCode);
        byte[] ctBytes = enc.ciphertext().toBytes();
        String ctHash = BoardHash.receipt(ctBytes);

        String prep = http.perform(post("/api/vote/prepare").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                .content("{\"contestId\":\"%s\",\"ciphertextHash\":\"%s\"}".formatted(contestId, ctHash)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String nonce = JsonPath.read(prep, "$.nonce");
        String payload = JsonPath.read(prep, "$.payload");

        var sigRes = eid.sign(egn, "1234", payload.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        Base64.Encoder b64 = Base64.getEncoder();
        String castBody = """
            {"contestId":"%s","issuer":"qes","ciphertext":"%s","nonce":"%s","signature":"%s","certificateChain":["%s"]}"""
            .formatted(contestId, b64.encodeToString(ctBytes), nonce,
                b64.encodeToString(sigRes.signature()),
                b64.encodeToString(sigRes.chain().get(0).getEncoded()));

        String receipt = http.perform(post("/api/vote/cast").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                .content(castBody))
            .andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(receipt, "$.receiptHash");
    }

    @Test
    void fullElectionLifecycleShuffleThresholdTallyAndPurge() throws Exception {
        String v1 = enrollVoter();
        String v2 = enrollVoter();
        String v3 = enrollVoter();
        String v4 = enrollVoter();
        String nonVoter = enrollVoter();

        Cookie c1 = loginCookie(v1);
        Cookie c2 = loginCookie(v2);
        Cookie c3 = loginCookie(v3);
        Cookie c4 = loginCookie(v4);

        // 1. Plaintext-knowledge proof enforcement: ballot without valid PoK is rejected (422)
        var proofless = ElGamal.encrypt(group, ceremony.publicKey(), contestId, BallotEncoding.randomTracker(), (short) 2);
        ElGamalCiphertext noPok = proofless.ciphertext().withoutProof();
        byte[] noPokBytes = noPok.toBytes();
        String noPokHash = BoardHash.receipt(noPokBytes);
        String prepBad = http.perform(post("/api/vote/prepare").cookie(c1).contentType(MediaType.APPLICATION_JSON)
                .content("{\"contestId\":\"%s\",\"ciphertextHash\":\"%s\"}".formatted(contestId, noPokHash)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String badNonce = JsonPath.read(prepBad, "$.nonce");
        var badSig = eid.sign(v1, "1234",
            BallotPayload.bytes(electionId, contestId, badNonce, noPokHash));
        http.perform(post("/api/vote/cast").cookie(c1).contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"contestId":"%s","issuer":"qes","ciphertext":"%s","nonce":"%s","signature":"%s","certificateChain":["%s"]}"""
                    .formatted(contestId, Base64.getEncoder().encodeToString(noPokBytes), badNonce,
                        Base64.getEncoder().encodeToString(badSig.signature()),
                        Base64.getEncoder().encodeToString(badSig.chain().get(0).getEncoded()))))
            .andExpect(status().isUnprocessableContent());

        // 2. Cast ballots: v1->1, v2->99 (invalid candidate), v3->2, v4->1 (will be excluded in-person)
        String tr1 = BallotEncoding.randomTracker();
        String tr2 = BallotEncoding.randomTracker();
        String tr3 = BallotEncoding.randomTracker();
        String tr4 = BallotEncoding.randomTracker();

        String r1 = castBallot(c1, v1, tr1, (short) 1);
        castBallot(c2, v2, tr2, (short) 99);
        castBallot(c3, v3, tr3, (short) 2);
        castBallot(c4, v4, tr4, (short) 1);

        // 4. Close election, import in-person exclusions (v4 + nonVoter), freeze contest
        http.perform(post("/admin/elections/" + electionId + "/close")).andExpect(status().isNoContent());

        http.perform(post("/admin/contests/" + contestId + "/exclusions")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"nationalIds\":[\"%s\",\"%s\"]}".formatted(v4, nonVoter)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.submittedCount").value(2))
            .andExpect(jsonPath("$.matchedCount").value(1));

        http.perform(post("/admin/contests/" + contestId + "/freeze"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.itemCount").value(3));

        // 5. Reject tampered shuffle proof
        List<ElGamalCiphertext> stage0 = lifecycle.mixInputItems(contestId).stream()
            .map(it -> ElGamalCiphertext.fromBytes(it.ciphertext()).withoutProof())
            .toList();
        var goodMix1 = VerifiableShuffle.shuffleAndProve(group, ceremony.publicKey(), contestId, 1, stage0);
        // Flip a bit in proof tSum
        var badProof1 = new VerifiableShuffle.ShuffleProof(
            goodMix1.proof().n(), goodMix1.proof().cCommit(), goodMix1.proof().uCommit(),
            goodMix1.proof().bCommit(), goodMix1.proof().tU(), goodMix1.proof().tB(),
            goodMix1.proof().tSum().add(BigInteger.ONE).mod(group.p()),
            goodMix1.proof().tFinal(), goodMix1.proof().tC(), goodMix1.proof().tC1(), goodMix1.proof().tC2(),
            goodMix1.proof().zD(), goodMix1.proof().zT(), goodMix1.proof().zBeta(),
            goodMix1.proof().zRSum(), goodMix1.proof().zFinal(), goodMix1.proof().zR(), goodMix1.proof().zS());

        http.perform(post("/trustee/" + contestId + "/mix-stage")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"stageNo":1,"trustee":"T1","outputsJson":[%s],"proofJson":%s}"""
                    .formatted(
                        goodMix1.outputs().stream().map(o -> "\"" + o.toJson().replace("\"", "\\\"") + "\"")
                            .collect(java.util.stream.Collectors.joining(",")),
                        "\"" + badProof1.toJson().replace("\"", "\\\"") + "\"")))
            .andExpect(status().isBadRequest());

        // 6. Run 3-trustee simulated shuffle + threshold decryption + publish register
        http.perform(post("/trustee/" + contestId + "/simulate-tally"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.totalEntries").value(3))
            .andExpect(jsonPath("$.validCount").value(2))
            .andExpect(jsonPath("$.invalidCount").value(1))
            .andExpect(jsonPath("$.duplicateCount").value(0));

        // 7. Public board, mix, register & tally checks
        http.perform(get("/api/board/" + contestId + "/head"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.seq").value(4))
            .andExpect(jsonPath("$.chainIntact").value(true));

        http.perform(get("/api/contests/" + contestId + "/mix"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.stages.length()").value(3))
            .andExpect(jsonPath("$.decryptionShares.length()").value(2));

        http.perform(get("/api/register/" + contestId).param("tracker", tr1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].candidateCode").value(1))
            .andExpect(jsonPath("$[0].status").value("VALID"));

        http.perform(get("/api/register/" + contestId).param("tracker", tr4))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(0)); // excluded in-person

        http.perform(get("/api/tally/" + contestId))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("TALLIED"))
            .andExpect(jsonPath("$.totalValid").value(2))
            .andExpect(jsonPath("$.totalInvalid").value(1))
            .andExpect(jsonPath("$.candidates[?(@.code == 1)].votes").value(1))
            .andExpect(jsonPath("$.candidates[?(@.code == 2)].votes").value(1));

        // The voter's own register page: their code shows whom they voted for, plus the results.
        http.perform(get("/api/my/register").cookie(c1)
                .param("electionId", electionId.toString()).param("tracker", tr1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.matches.length()").value(1))
            .andExpect(jsonPath("$.matches[0].candidateCode").value(1))
            .andExpect(jsonPath("$.matches[0].candidateLabel").value("Alice"))
            .andExpect(jsonPath("$.matches[0].status").value("VALID"))
            .andExpect(jsonPath("$.results[0].validCount").value(2));
        http.perform(get("/api/my/elections").cookie(c1))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == '" + electionId + "')].status").value("TALLIED"));

        // A voter from another municipality can neither list nor search this election.
        String elsewhere = "E2X-" + UUID.randomUUID().toString().substring(0, 6);
        setup.createDistrict(elsewhere, "District " + elsewhere, "MUNICIPALITY");
        String outsider = TestEgn.random();
        jdbc.update("INSERT INTO citizens (national_id, birth_date, eligible, district_id) VALUES (?, ?, true, ?)",
            outsider, Date.valueOf(LocalDate.now().minusYears(30)), elsewhere);
        eid.enroll("PNOBG-" + outsider, "Outsider", "1234", true);
        Cookie co = loginCookie(outsider);
        http.perform(get("/api/my/elections").cookie(co))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[?(@.id == '" + electionId + "')]").isEmpty());
        http.perform(get("/api/my/register").cookie(co)
                .param("electionId", electionId.toString()).param("tracker", tr1))
            .andExpect(status().is4xxClientError());

        // 8. Signature audit export & post-tally retention purge
        http.perform(get("/admin/contests/" + contestId + "/audit-export"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.boardCount").value(4))
            .andExpect(jsonPath("$.signedCount").value(4))
            .andExpect(jsonPath("$.allVerified").value(true));

        http.perform(post("/admin/contests/" + contestId + "/purge-voter-links"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.purgedSignedBallots").value(4));

        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM signed_ballots WHERE contest_id = ?", Long.class, contestId)).isZero();
        // Public board and register remain intact after purge
        assertThat(jdbc.queryForObject(
            "SELECT count(*) FROM bulletin_board WHERE contest_id = ?", Long.class, contestId)).isEqualTo(4L);
    }
}
