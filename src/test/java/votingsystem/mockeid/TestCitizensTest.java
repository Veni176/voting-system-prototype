package votingsystem.mockeid;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import votingsystem.HttpLogin;
import votingsystem.PostgresTestBase;
import votingsystem.admin.AdminAuthController;
import votingsystem.auth.AuthController;
import votingsystem.identity.NationalIdNormalizer;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The admin page's "Тестови граждани": register entry + test eID card, kept across restarts. */
class TestCitizensTest extends PostgresTestBase {

    @Autowired WebApplicationContext context;
    @Autowired TestCitizens testCitizens;
    @Autowired MockEidProvider eid;
    MockMvc http;
    Cookie admin;

    @BeforeEach
    void setUp() throws Exception {
        http = MockMvcBuilders.webAppContextSetup(context).build();
        String peter = DemoPopulation.PEOPLE.stream().filter(p -> p.name().equals("Петър Георгиев"))
            .findFirst().orElseThrow().nationalId();
        admin = HttpLogin.cookie(http, "/api/auth/admin", peter, DemoPopulation.PIN, AdminAuthController.ADMIN_COOKIE);
    }

    String add(String json, int expectedStatus) throws Exception {
        return http.perform(post("/admin/test-citizens").cookie(admin).contentType(MediaType.APPLICATION_JSON).content(json))
            .andExpect(status().is(expectedStatus))
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void anAddedTestCitizenGetsAValidEgnAndCanLogInAndSeeTheirName() throws Exception {
        String res = add("""
            {"name":"Тодор Василев","birthDate":"2003-06-12","districtId":"%s","pin":"4321","eligible":true}"""
            .formatted(DemoPopulation.PLOVDIV), 201);
        String egn = JsonPath.read(res, "$.nationalId");

        // A valid ЕГН for 12 June 2003: month + 40.
        assertThat(egn).startsWith("034612");
        assertThat(NationalIdNormalizer.checkDigitValid(egn)).isTrue();
        assertThat(JsonPath.<String>read(res, "$.born")).isEqualTo("2003-06-12");

        Cookie voter = HttpLogin.cookie(http, "/api/auth", egn, "4321", AuthController.SESSION_COOKIE);
        String ballot = http.perform(get("/api/ballot").cookie(voter)).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(JsonPath.<String>read(ballot, "$.voterName")).isEqualTo("Тодор Василев");
        assertThat(JsonPath.<String>read(ballot, "$.districtId")).isEqualTo(DemoPopulation.PLOVDIV);

        // The login page lists them with their own PIN.
        String people = http.perform(get("/mock-eid/people")).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(JsonPath.<List<String>>read(people, "$[?(@.nationalId == '" + egn + "')].pin")).containsExactly("4321");
    }

    @Test
    void cardsAreIssuedAgainAfterARestart() throws Exception {
        String egn = JsonPath.read(add("""
            {"name":"Рестарт Тестов","birthDate":"1980-01-15","districtId":"%s","pin":"5555"}"""
            .formatted(DemoPopulation.PLOVDIV), 201), "$.nationalId");
        // A restart loses the in-memory card; here it is revoked instead, with the same effect.
        eid.revoke(egn);
        assertThat(HttpLogin.attempt(http, "/api/auth", egn, "5555").getStatus()).isEqualTo(401);

        assertThat(testCitizens.reissueAll()).isPositive();        // what startup does
        assertThat(HttpLogin.attempt(http, "/api/auth", egn, "5555").getStatus()).isEqualTo(200);
    }

    @Test
    void aGivenEgnMustMatchTheBirthDateAndHaveTheRightCheckDigit() throws Exception {
        String nine = "850612554";
        String good = nine + NationalIdNormalizer.checkDigit(nine);
        String wrongDigit = nine + ((NationalIdNormalizer.checkDigit(nine) + 1) % 10);
        String body = """
            {"nationalId":"%s","name":"Х","birthDate":"%s","districtId":"%s","pin":"1234"}""";

        add(body.formatted(wrongDigit, "1985-06-12", DemoPopulation.SOFIA), 400);
        add(body.formatted(good, "1985-06-13", DemoPopulation.SOFIA), 400);
        assertThat(JsonPath.<String>read(add(body.formatted(good, "1985-06-12", DemoPopulation.SOFIA), 201),
            "$.nationalId")).isEqualTo(good);
    }

    @Test
    void anUnderageTestCitizenCannotLogInToVote() throws Exception {
        LocalDate fifteen = LocalDate.now().minusYears(15);
        String egn = JsonPath.read(add("""
            {"name":"Млад Тестов","birthDate":"%s","districtId":"%s","pin":"1234"}"""
            .formatted(fifteen, DemoPopulation.SOFIA), 201), "$.nationalId");
        assertThat(HttpLogin.attempt(http, "/api/auth", egn, "1234").getStatus()).isEqualTo(403);
    }

    @Test
    void removingTheCardStopsTheLoginButKeepsTheRegisterEntry() throws Exception {
        String egn = JsonPath.read(add("""
            {"name":"Без Карта","birthDate":"1990-02-02","districtId":"%s","pin":"1234"}"""
            .formatted(DemoPopulation.SOFIA), 201), "$.nationalId");
        http.perform(delete("/admin/test-citizens/" + egn).cookie(admin)).andExpect(status().isNoContent());

        assertThat(HttpLogin.attempt(http, "/api/auth", egn, "1234").getStatus()).isEqualTo(401);
        http.perform(get("/admin/citizens/" + egn).cookie(admin)).andExpect(status().isOk());
        http.perform(delete("/admin/test-citizens/" + egn).cookie(admin)).andExpect(status().isNotFound());
    }

    @Test
    void onlyAdminsCanAddTestCitizens() throws Exception {
        http.perform(post("/admin/test-citizens").contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andExpect(status().isUnauthorized());
        http.perform(get("/admin/test-citizens")).andExpect(status().isUnauthorized());
    }

    @Test
    void theEgnDatePartFollowsTheCenturyRule() {
        assertThat(TestCitizens.datePart(LocalDate.of(1985, 6, 12))).isEqualTo("850612");
        assertThat(TestCitizens.datePart(LocalDate.of(2005, 6, 12))).isEqualTo("054612");
        assertThat(TestCitizens.datePart(LocalDate.of(1899, 6, 12))).isEqualTo("992612");
        assertThat(TestCitizens.birthDate("0546120000")).isEqualTo(LocalDate.of(2005, 6, 12));
    }
}
