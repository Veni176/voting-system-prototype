package votingsystem.admin;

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
import votingsystem.HttpLogin;
import votingsystem.PostgresTestBase;
import votingsystem.TestEgn;
import votingsystem.auth.LoginPayload;
import votingsystem.lifecycle.AuditLogService;
import votingsystem.mockeid.MockEidProvider;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The admin portal's own login and the admin list. Every way in should work
 * only for a person on the list, with their own eID, through the admin login.
 */
class AdminLoginTest extends PostgresTestBase {

    static final String PIN = "1234";

    @Autowired WebApplicationContext context;
    @Autowired MockEidProvider eid;
    @Autowired JdbcTemplate jdbc;
    @Autowired AdminService admins;
    @Autowired AuditLogService auditLog;

    MockMvc http;
    String adminEgn;
    long adminId;

    @BeforeEach
    void setUp() {
        http = MockMvcBuilders.webAppContextSetup(context).build();
        adminEgn = TestEgn.random();
        eid.enroll("PNOBG-" + adminEgn, "Admin " + adminEgn, PIN, true);
        adminId = jdbc.queryForObject("INSERT INTO administrators (national_id, name) VALUES (?, ?) RETURNING id",
            Long.class, adminEgn, "Админ " + adminEgn.substring(6));
    }

    Cookie adminLogin(String egn) throws Exception {
        return HttpLogin.cookie(http, "/api/auth/admin", egn, PIN, AdminAuthController.ADMIN_COOKIE);
    }

    @Test
    void anAdminLogsInWithTheirEidAndReachesTheAdminApi() throws Exception {
        Cookie c = adminLogin(adminEgn);
        assertThat(c.isHttpOnly()).isTrue();
        assertThat(c.getSecure()).isTrue();
        String me = http.perform(get("/api/auth/admin/me").cookie(c)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(JsonPath.<Integer>read(me, "$.id").longValue()).isEqualTo(adminId);
        http.perform(get("/admin/districts").cookie(c)).andExpect(status().isOk());
        http.perform(get("/admin/administrators").cookie(c)).andExpect(status().isOk());
    }

    @Test
    void aCitizenWhoIsNotAnAdminIsRefused() throws Exception {
        String citizen = TestEgn.random();
        eid.enroll("PNOBG-" + citizen, "Citizen", PIN, true);
        var res = HttpLogin.attempt(http, "/api/auth/admin", citizen, PIN);
        assertThat(res.getStatus()).isEqualTo(403);
        assertThat(res.getContentAsString()).contains("Not an administrator");
        assertThat(res.getCookie(AdminAuthController.ADMIN_COOKIE)).isNull();
    }

    @Test
    void aVoterLoginSignatureDoesNotOpenTheAdminPortal() throws Exception {
        // The admin signs the *voter* login text and presents it at the admin login.
        String ch = http.perform(post("/api/auth/admin/challenge")).andReturn().getResponse().getContentAsString();
        String nonce = JsonPath.read(ch, "$.nonce");
        var res = HttpLogin.attemptWithPayload(http, "/api/auth/admin", adminEgn, PIN, nonce,
            LoginPayload.voterText(nonce));
        assertThat(res.getStatus()).isEqualTo(401);
    }

    @Test
    void withoutAValidAdminSessionEveryAdminAndTrusteeEndpointIsClosed() throws Exception {
        http.perform(get("/admin/districts")).andExpect(status().isUnauthorized());
        http.perform(post("/trustee/" + UUID.randomUUID() + "/simulate-tally")).andExpect(status().isUnauthorized());
        http.perform(get("/admin/districts").cookie(new Cookie(AdminAuthController.ADMIN_COOKIE, "not-a-uuid")))
            .andExpect(status().isUnauthorized());
        http.perform(get("/admin/districts").cookie(new Cookie(AdminAuthController.ADMIN_COOKIE, UUID.randomUUID().toString())))
            .andExpect(status().isUnauthorized());
        http.perform(get("/api/auth/admin/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void anExpiredAdminSessionIsClosed() throws Exception {
        Cookie c = adminLogin(adminEgn);
        jdbc.update("UPDATE admin_sessions SET expires_at = now() - interval '1 second' WHERE id = ?::uuid", c.getValue());
        http.perform(get("/admin/districts").cookie(c)).andExpect(status().isUnauthorized());
    }

    @Test
    void removingAnAdminEndsTheirSessionsAtOnce() throws Exception {
        String otherEgn = TestEgn.random();
        eid.enroll("PNOBG-" + otherEgn, "Other", PIN, true);
        Cookie me = adminLogin(adminEgn);

        String added = http.perform(post("/admin/administrators").cookie(me).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nationalId\":\"%s\",\"name\":\"Друг Админ\"}".formatted(otherEgn)))
            .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(JsonPath.<String>read(added, "$.nationalIdMasked")).isEqualTo("******" + otherEgn.substring(6));
        long otherId = JsonPath.<Integer>read(added, "$.id").longValue();

        Cookie other = adminLogin(otherEgn);
        http.perform(get("/admin/districts").cookie(other)).andExpect(status().isOk());

        http.perform(delete("/admin/administrators/" + otherId).cookie(me)).andExpect(status().isNoContent());
        http.perform(get("/admin/districts").cookie(other)).andExpect(status().isUnauthorized());

        // The operations log says who did it, by name, without personal numbers.
        List<String> details = jdbc.queryForList(
            "SELECT details::text FROM audit_log WHERE event IN ('ADMIN_ADDED', 'ADMIN_REMOVED') AND details->>'admin' = 'Друг Админ'",
            String.class);
        assertThat(details).hasSize(2).allSatisfy(d -> {
            assertThat(d).contains("админ №" + adminId);
            assertThat(d).doesNotContain(otherEgn).doesNotContain(adminEgn);
        });
    }

    @Test
    void anAdminCannotRemoveThemselves() throws Exception {
        Cookie me = adminLogin(adminEgn);
        http.perform(delete("/admin/administrators/" + adminId).cookie(me)).andExpect(status().isConflict());
    }

    @Test
    void addingTheSamePersonTwiceIsRefused() throws Exception {
        Cookie me = adminLogin(adminEgn);
        http.perform(post("/admin/administrators").cookie(me).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nationalId\":\"%s\",\"name\":\"Пак\"}".formatted(adminEgn)))
            .andExpect(status().isConflict());
    }

    @Test
    void theFirstAdminsComeFromTheSetting() {
        String first = TestEgn.random();
        new AdminService(jdbc, new AdminProperties(null, first + ":Първи Админ, "), auditLog).run(null);
        assertThat(admins.adminIdFor(first)).isPresent();
        assertThat(jdbc.queryForObject("SELECT name FROM administrators WHERE national_id = ?", String.class, first))
            .isEqualTo("Първи Админ");
    }

    @Test
    void aBadEntryInTheSettingIsSkippedAndTheRestStillWork() {
        String good = TestEgn.random();
        String bad = good.substring(0, 9) + ((good.charAt(9) - '0' + 1) % 10);   // wrong check digit
        var props = new AdminProperties(null, bad + ":Грешен, 12345:Къс, " + good + ":Верен");
        assertThat(props.bootstrapAdmins()).extracting(AdminProperties.BootstrapAdmin::nationalId).containsExactly(good);

        new AdminService(jdbc, props, auditLog).run(null);     // no exception: startup goes on
        assertThat(admins.adminIdFor(good)).isPresent();
        assertThat(admins.adminIdFor(bad)).isEmpty();
    }

    @Test
    void logoutEndsTheAdminSession() throws Exception {
        Cookie c = adminLogin(adminEgn);
        http.perform(post("/api/auth/admin/logout").cookie(c)).andExpect(status().isNoContent());
        http.perform(get("/admin/districts").cookie(c)).andExpect(status().isUnauthorized());
    }
}
