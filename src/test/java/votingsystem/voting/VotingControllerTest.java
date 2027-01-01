package votingsystem.voting;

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
import votingsystem.auth.AuthController;
import votingsystem.auth.LoginService;
import votingsystem.auth.VoterSession;
import votingsystem.board.BoardHash;
import votingsystem.identity.SignedChallenge;
import votingsystem.mockeid.MockEidProvider;
import votingsystem.setup.ElectionSetupService;

import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The voting endpoints over HTTP, with the session cookie, as the browser will use them. */
class VotingControllerTest extends PostgresTestBase {

    @Autowired WebApplicationContext context;
    @Autowired ElectionSetupService setup;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockEidProvider eid;
    @Autowired LoginService login;
    @Autowired CastService casting;

    MockMvc http;
    VotingFixture f;
    String egn;
    Cookie cookie;

    @BeforeEach
    void setUp() {
        http = MockMvcBuilders.webAppContextSetup(context).build();
        f = new VotingFixture(setup, jdbc, eid, login, casting);
        egn = f.newVoter(f.sofia);
        VoterSession s = f.logIn(egn);
        cookie = new Cookie(AuthController.SESSION_COOKIE, s.id().toString());
    }

    @Test
    void everyVotingEndpointNeedsASession() throws Exception {
        http.perform(get("/api/ballot")).andExpect(status().isUnauthorized());
        http.perform(get("/api/vote/status")).andExpect(status().isUnauthorized());
        http.perform(get("/api/ballot").cookie(new Cookie(AuthController.SESSION_COOKIE, "garbage")))
            .andExpect(status().isUnauthorized());
        http.perform(post("/api/vote/prepare").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void ballotListsOnlyMyDistrict() throws Exception {
        http.perform(get("/api/ballot").cookie(cookie))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.districtId").value(f.sofia))
            .andExpect(jsonPath("$.elections[?(@.electionId == '" + f.election + "')].contests[*].id",
                org.hamcrest.Matchers.containsInAnyOrder(f.sofiaMayor.getId().toString(), f.sofiaCouncil.getId().toString())))
            .andExpect(jsonPath("$.elections[*].contests[*].id", org.hamcrest.Matchers.not(
                org.hamcrest.Matchers.hasItem(f.plovdivMayor.getId().toString()))));
    }

    @Test
    void fullPrepareSignCastFlowReturnsAReceipt() throws Exception {
        byte[] ct = VotingFixture.fakeCiphertext();
        String hash = BoardHash.receipt(ct);

        String prepared = http.perform(post("/api/vote/prepare").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                .content("{\"contestId\":\"%s\",\"ciphertextHash\":\"%s\"}".formatted(f.sofiaMayor.getId(), hash)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String nonce = JsonPath.read(prepared, "$.nonce");
        String payload = JsonPath.read(prepared, "$.payload");
        assertThat(payload).isEqualTo(BallotPayload.text(f.election, f.sofiaMayor.getId(), nonce, hash));

        SignedChallenge sig = f.sign(egn, payload);
        Base64.Encoder b64 = Base64.getEncoder();
        String castBody = """
            {"contestId":"%s","issuer":"qes","ciphertext":"%s","nonce":"%s","signature":"%s","certificateChain":["%s"]}"""
            .formatted(f.sofiaMayor.getId(), b64.encodeToString(ct), nonce,
                b64.encodeToString(sig.signature()), b64.encodeToString(sig.certificateChain().get(0)));

        http.perform(post("/api/vote/cast").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(castBody))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.seq").value(1))
            .andExpect(jsonPath("$.receiptHash").value(hash));

        // Same request again: 409, not a second ballot.
        http.perform(post("/api/vote/cast").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(castBody))
            .andExpect(status().is4xxClientError());
        http.perform(get("/api/vote/status").cookie(cookie))
            .andExpect(jsonPath("$[?(@.contestId == '%s')].voted".formatted(f.sofiaMayor.getId())).value(true));
    }

    @Test
    void otherDistrictsContestIsForbidden() throws Exception {
        http.perform(post("/api/vote/prepare").cookie(cookie).contentType(MediaType.APPLICATION_JSON)
                .content("{\"contestId\":\"%s\",\"ciphertextHash\":\"%s\"}"
                    .formatted(f.plovdivMayor.getId(), "a".repeat(64))))
            .andExpect(status().isForbidden());
    }

    @Test
    void rejectedBallotsGetAGenericMessage() throws Exception {
        byte[] ct = VotingFixture.fakeCiphertext();
        String body = """
            {"contestId":"%s","issuer":"qes","ciphertext":"%s","nonce":"%s","signature":"AAAA","certificateChain":[]}"""
            .formatted(f.sofiaMayor.getId(), Base64.getEncoder().encodeToString(ct), "n".repeat(43));
        http.perform(post("/api/vote/cast").cookie(cookie).contentType(MediaType.APPLICATION_JSON).content(body))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.error").value("Ballot rejected"));
    }
}
