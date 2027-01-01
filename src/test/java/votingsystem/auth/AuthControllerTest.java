package votingsystem.auth;

import com.jayway.jsonpath.JsonPath;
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
import votingsystem.setup.ElectionSetupService;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The same flow over HTTP, the way the browser does it:
 * enroll at the mock eID, get a challenge, sign it with the "card", log in.
 */
class AuthControllerTest extends PostgresTestBase {

    @Autowired WebApplicationContext context;
    @Autowired ElectionSetupService setup;
    @Autowired JdbcTemplate jdbc;

    MockMvc http;
    UUID election;
    String district;
    String egn;

    @BeforeEach
    void setUp() throws Exception {
        http = MockMvcBuilders.webAppContextSetup(context).build();
        Instant now = Instant.now();
        election = setup.createElection("HTTP test", now.minus(1, ChronoUnit.HOURS), now.plus(1, ChronoUnit.HOURS),
            "{}", "pk-" + UUID.randomUUID()).getId();
        jdbc.update("UPDATE elections SET status = 'OPEN' WHERE id = ?", election);
        district = "H" + UUID.randomUUID().toString().substring(0, 6);
        setup.createDistrict(district, district, "MUNICIPALITY");

        egn = TestEgn.random();
        jdbc.update("INSERT INTO citizens (national_id, birth_date, eligible, district_id) VALUES (?, ?, true, ?)",
            egn, Date.valueOf(LocalDate.now().minusYears(25)), district);
        postJson("/mock-eid/enroll", "{\"nationalId\":\"%s\",\"name\":\"Http Voter\",\"pin\":\"4321\"}".formatted(egn), 201);
    }

    String postJson(String url, String json, int expectedStatus) throws Exception {
        return http.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json))
            .andExpect(status().is(expectedStatus))
            .andReturn().getResponse().getContentAsString();
    }

    /** Challenge + sign; returns the login request body. */
    String signedLoginBody() throws Exception {
        String challenge = postJson("/api/auth/challenge", "{}", 200);
        String nonce = JsonPath.read(challenge, "$.nonce");
        String payload = JsonPath.read(challenge, "$.payload");
        assertThat(payload).isEqualTo(LoginPayload.voterText(nonce));

        String signed = postJson("/mock-eid/sign",
            "{\"nationalId\":\"%s\",\"pin\":\"4321\",\"payload\":\"%s\"}".formatted(egn, payload), 200);
        String signature = JsonPath.read(signed, "$.signature");
        List<String> chain = JsonPath.read(signed, "$.certificateChain");

        return """
            {"issuer":"qes","nonce":"%s","signature":"%s","certificateChain":["%s"]}"""
            .formatted(nonce, signature, chain.get(0));
    }

    @Test
    void loginSetsASafeSessionCookieAndReturnsTheDistrict() throws Exception {
        var response = http.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(signedLoginBody()))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.districtId").value(district))
            .andReturn().getResponse();

        String cookie = response.getHeader("Set-Cookie");
        assertThat(cookie).startsWith(AuthController.SESSION_COOKIE + "=")
            .contains("HttpOnly").contains("Secure").contains("SameSite=Strict").contains("Path=/api");
        // The response never echoes the national ID.
        assertThat(response.getContentAsString()).doesNotContain(egn);
    }

    @Test
    void replayedLoginGetsAGenericError() throws Exception {
        String body = signedLoginBody();
        postJson("/api/auth/login", body, 200);
        String error = postJson("/api/auth/login", body, 401);
        // Same vague message whatever the reason, so attackers can't probe.
        assertThat(JsonPath.<String>read(error, "$.error")).isEqualTo("Login failed");
    }

    @Test
    void wrongPinAtTheEidIsRefused() throws Exception {
        String challenge = postJson("/api/auth/challenge", "{}", 200);
        String payload = JsonPath.read(challenge, "$.payload");
        postJson("/mock-eid/sign", "{\"nationalId\":\"%s\",\"pin\":\"0000\",\"payload\":\"%s\"}".formatted(egn, payload), 401);
    }

    @Test
    void aVoterWithNoElectionInTheirDistrictLogsInAndSeesAnEmptyBallot() throws Exception {
        // The election in setUp has no contest in this voter's district (like a Burgas
        // voter on a day with mayoral elections only in Sofia, Plovdiv and Ruse).
        var res = http.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content(signedLoginBody())).andExpect(status().isOk()).andReturn().getResponse();
        String ballot = http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/ballot")
                .cookie(res.getCookie(AuthController.SESSION_COOKIE)))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<String>read(ballot, "$.districtId")).isEqualTo(district);
        assertThat(JsonPath.<List<Object>>read(ballot, "$.elections")).isEmpty();
    }

    @Test
    void logoutClearsTheCookieAndDeletesTheSession() throws Exception {
        var login = http.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
            .content(signedLoginBody())).andReturn().getResponse();
        String sessionId = login.getCookie(AuthController.SESSION_COOKIE).getValue();

        var logout = http.perform(post("/api/auth/logout")
                .cookie(new jakarta.servlet.http.Cookie(AuthController.SESSION_COOKIE, sessionId)))
            .andExpect(status().isNoContent()).andReturn().getResponse();

        assertThat(logout.getHeader("Set-Cookie")).contains("Max-Age=0");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM sessions WHERE id = ?::uuid", Long.class, sessionId))
            .isZero();
    }
}
