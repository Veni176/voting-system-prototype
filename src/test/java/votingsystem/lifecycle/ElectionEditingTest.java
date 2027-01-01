package votingsystem.lifecycle;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import votingsystem.PostgresTestBase;
import votingsystem.TestEgn;
import votingsystem.admin.AdminAuthController;
import votingsystem.admin.AdminService;
import votingsystem.setup.ElectionSetupService;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What the election page lets an admin change before an election opens, and the log it leaves. */
class ElectionEditingTest extends PostgresTestBase {

    @Autowired WebApplicationContext context;
    @Autowired ElectionSetupService setup;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminService admins;

    MockMvc http;
    UUID electionId;
    UUID contestId;

    @BeforeEach
    void setUp() throws Exception {
        long adminId = jdbc.queryForObject(
            "INSERT INTO administrators (national_id, name) VALUES (?, 'Editing Admin') RETURNING id",
            Long.class, TestEgn.random());
        Cookie cookie = new Cookie(AdminAuthController.ADMIN_COOKIE, admins.createSession(adminId).sessionId().toString());
        http = MockMvcBuilders.webAppContextSetup(context).defaultRequest(get("/").cookie(cookie)).build();

        String district = "EDT-" + UUID.randomUUID().toString().substring(0, 6);
        setup.createDistrict(district, "Община " + district, "MUNICIPALITY");
        Instant now = Instant.now();
        String body = call(post("/admin/elections"), """
            {"kind":"MAYOR","districtIds":["%s"],"opensAt":"%s","closesAt":"%s"}"""
            .formatted(district, now.plus(1, ChronoUnit.DAYS), now.plus(2, ChronoUnit.DAYS)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        electionId = UUID.fromString(JsonPath.read(body, "$.id"));
        contestId = jdbc.queryForObject("SELECT id FROM contests WHERE election_id = ?", UUID.class, electionId);
    }

    @Test
    void anAdminEditsTheElectionBeforeItOpensAndEveryChangeIsLogged() throws Exception {
        // A ballot with no candidate can't be opened.
        call(post("/admin/elections/" + electionId + "/open"), "").andExpect(status().isBadRequest());

        call(post("/admin/contests/" + contestId + "/candidates"), "{\"code\":1,\"label\":\"Alice\"}").andExpect(status().isCreated());
        // The same ballot number again is refused instead of replacing Alice.
        call(post("/admin/contests/" + contestId + "/candidates"), "{\"code\":1,\"label\":\"Mallory\"}").andExpect(status().isBadRequest());
        call(post("/admin/contests/" + contestId + "/candidates"), "{\"code\":2,\"label\":\" \"}").andExpect(status().isBadRequest());
        call(post("/admin/contests/" + contestId + "/candidates"), "{\"code\":2,\"label\":\"Bob\"}").andExpect(status().isCreated());

        call(put("/admin/contests/" + contestId + "/candidates/1"), "{\"label\":\"Alice Smith\"}").andExpect(status().isNoContent());
        call(put("/admin/contests/" + contestId), "{\"name\":\"Кмет — нов\"}").andExpect(status().isNoContent());
        call(put("/admin/contests/" + contestId), "{\"name\":\"\"}").andExpect(status().isBadRequest());
        call(delete("/admin/contests/" + contestId + "/candidates/2"), "").andExpect(status().isNoContent());
        call(put("/admin/elections/" + electionId), "{\"name\":\"Renamed\"}").andExpect(status().isNoContent());

        assertThat(jdbc.queryForObject("SELECT label FROM candidates WHERE contest_id = ? AND code = 1", String.class, contestId))
            .isEqualTo("Alice Smith");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM candidates WHERE contest_id = ?", Long.class, contestId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT name FROM contests WHERE id = ?", String.class, contestId)).isEqualTo("Кмет — нов");

        // Every change is in the election's log, with who made it.
        String log = http.perform(get("/admin/elections/" + electionId + "/audit-log"))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<String> events = JsonPath.read(log, "$[*].event");
        assertThat(events).contains("CANDIDATE_ADDED", "CANDIDATE_RENAMED", "CONTEST_RENAMED", "CANDIDATE_REMOVED", "ELECTION_EDITED");
        assertThat(log).contains("Editing Admin");

        // Opening now works, and then nothing can be changed.
        call(post("/admin/elections/" + electionId + "/open"), "").andExpect(status().isNoContent());
        call(put("/admin/contests/" + contestId + "/candidates/1"), "{\"label\":\"Eve\"}").andExpect(status().isConflict());
        call(post("/admin/contests/" + contestId + "/candidates"), "{\"code\":3,\"label\":\"Eve\"}").andExpect(status().isConflict());
        call(delete("/admin/contests/" + contestId), "").andExpect(status().isConflict());

        // Stopping early closes it.
        call(post("/admin/elections/" + electionId + "/close"), "").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT status::text FROM elections WHERE id = ?", String.class, electionId)).isEqualTo("CLOSED");
    }

    private ResultActions call(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder req, String json) throws Exception {
        return http.perform(req.contentType(MediaType.APPLICATION_JSON).content(json.isEmpty() ? "{}" : json));
    }
}
