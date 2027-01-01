package votingsystem.mockeid;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import votingsystem.HttpLogin;
import votingsystem.PostgresTestBase;
import votingsystem.admin.AdminAuthController;
import votingsystem.auth.AuthController;

import org.springframework.http.MediaType;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The scenario the system is built for, end to end over HTTP with the demo
 * register: mayoral elections run today in Sofia, Plovdiv and Ruse.
 * <ul>
 *   <li>Each voter sees only their own city's contest.</li>
 *   <li>A voter from Burgas logs in and sees no running election.</li>
 *   <li>A 16-year-old can't log in to vote.</li>
 *   <li>An admin creates the election through the admin login, and votes
 *       through the ordinary voter login like everyone else.</li>
 * </ul>
 */
class DemoSeedTest extends PostgresTestBase {

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate jdbc;
    MockMvc http;

    static DemoPopulation.Person person(String name) {
        return DemoPopulation.PEOPLE.stream().filter(p -> p.name().equals(name)).findFirst().orElseThrow();
    }

    String body(org.springframework.test.web.servlet.ResultActions r) throws Exception {
        return r.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    Cookie voter(String name) throws Exception {
        return HttpLogin.cookie(http, "/api/auth", person(name).nationalId(), DemoPopulation.PIN,
            AuthController.SESSION_COOKIE);
    }

    /** The contest names this voter sees in the given election. */
    List<String> contestsSeenBy(Cookie voter, String electionId) throws Exception {
        String ballot = body(http.perform(get("/api/ballot").cookie(voter)).andExpect(status().isOk()));
        return JsonPath.read(ballot, "$.elections[?(@.electionId == '" + electionId + "')].contests[*].name");
    }

    @BeforeEach
    void setUp() {
        http = MockMvcBuilders.webAppContextSetup(context).build();
    }

    /** Elections opened here would otherwise stay on the ballots of later tests (a presidential one on everyone's). */
    @AfterEach
    void closeWhatWeOpened() {
        jdbc.update("UPDATE elections SET status = 'CLOSED' WHERE status = 'OPEN'");
    }

    @Test
    void eachCitySeesOnlyItsOwnMayorAndBurgasSeesNothing() throws Exception {
        Cookie admin = HttpLogin.cookie(http, "/api/auth/admin", person("Петър Георгиев").nationalId(),
            DemoPopulation.PIN, AdminAuthController.ADMIN_COOKIE);
        String created = body(http.perform(post("/admin/demo-election").cookie(admin)).andExpect(status().isCreated()));
        String electionId = JsonPath.read(created, "$.electionId");

        assertThat(contestsSeenBy(voter("Иван Петров"), electionId)).containsExactly("Кмет на Столична община");
        assertThat(contestsSeenBy(voter("Георги Тодоров"), electionId)).containsExactly("Кмет на община Пловдив");
        assertThat(contestsSeenBy(voter("Николай Колев"), electionId)).containsExactly("Кмет на община Русе");
        // A voter in Видин votes only for the Видин mayor, never the Шумен one, and the other way round.
        assertThat(contestsSeenBy(voter("Цветан Младенов"), electionId)).containsExactly("Кмет на община Видин");
        assertThat(contestsSeenBy(voter("Хасан Мехмедов"), electionId)).containsExactly("Кмет на община Шумен");
        assertThat(contestsSeenBy(voter("Димитър Ангелов"), electionId)).isEmpty();

        // Burgas: logs in fine, but no election is running there.
        String burgas = body(http.perform(get("/api/ballot").cookie(voter("Елица Маринова"))).andExpect(status().isOk()));
        assertThat(JsonPath.<String>read(burgas, "$.districtName")).isEqualTo("Община Бургас");
        assertThat(JsonPath.<List<Map<String, Object>>>read(burgas, "$.elections")).isEmpty();
    }

    @Test
    void everyBulgarianMunicipalityAndConstituencyIsThere() throws Exception {
        String districts = body(http.perform(get("/admin/districts").cookie(admin())).andExpect(status().isOk()));
        // Other tests add their own areas with random codes; count only the official ones.
        List<String> municipalities = JsonPath.read(districts, "$[?(@.kind == 'MUNICIPALITY')].id");
        assertThat(municipalities.stream().filter(id -> id.matches("[A-Z]{3}\\d{2}"))).hasSize(265);
        List<String> regions = JsonPath.read(districts, "$[?(@.kind == 'REGION')].id");
        assertThat(regions.stream().filter(id -> id.matches("MIR\\d{2}"))).hasSize(31);
        // Every official municipality is in a МИР; Plovdiv city is МИР 16, the rest of the province МИР 17.
        List<Object> withoutRegion = JsonPath.read(districts,
            "$[?(@.kind == 'MUNICIPALITY' && @.parentId == null)].id");
        assertThat(withoutRegion.stream().map(String::valueOf).filter(id -> id.matches("[A-Z]{3}\\d{2}"))).isEmpty();
        assertThat(JsonPath.<List<String>>read(districts, "$[?(@.id == 'PDV01')].parentId")).containsExactly("MIR17");
        assertThat(JsonPath.<List<String>>read(districts, "$[?(@.id == 'RSE27')].parentId")).containsExactly("MIR19");
        assertThat(JsonPath.<List<String>>read(districts, "$[?(@.id == 'MIR18')].name")).containsExactly("МИР 18 – Разград");
    }

    @Test
    void someoneDeprivedOfTheVoteCannotLogInToVote() throws Exception {
        var res = HttpLogin.attempt(http, "/api/auth", person("Борис Неделчев").nationalId(), DemoPopulation.PIN);
        assertThat(res.getStatus()).isEqualTo(403);
        assertThat(res.getContentAsString(StandardCharsets.UTF_8)).contains("DISQUALIFIED");
    }

    @Test
    void aSixteenYearOldCannotLogInToVote() throws Exception {
        var res = HttpLogin.attempt(http, "/api/auth", person("Калина Иванова").nationalId(), DemoPopulation.PIN);
        assertThat(res.getStatus()).isEqualTo(403);
        assertThat(res.getContentAsString(StandardCharsets.UTF_8)).contains("UNDERAGE");
    }

    @Test
    void anAdminVotesThroughTheOrdinaryLoginAndTheTwoSessionsStaySeparate() throws Exception {
        DemoPopulation.Person peter = person("Петър Георгиев");
        Cookie admin = HttpLogin.cookie(http, "/api/auth/admin", peter.nationalId(), DemoPopulation.PIN,
            AdminAuthController.ADMIN_COOKIE);
        String electionId = JsonPath.read(
            body(http.perform(post("/admin/demo-election").cookie(admin)).andExpect(status().isCreated())),
            "$.electionId");

        // As a citizen of Sofia he sees the Sofia contest, like any other Sofia voter.
        Cookie asVoter = voter("Петър Георгиев");
        assertThat(contestsSeenBy(asVoter, electionId)).containsExactly("Кмет на Столична община");

        // The admin session can't be used to vote, and the voter session can't reach the admin API.
        http.perform(get("/api/ballot").cookie(admin)).andExpect(status().isUnauthorized());
        http.perform(get("/admin/districts").cookie(asVoter)).andExpect(status().isUnauthorized());
    }

    @Test
    void theDemoElectionCannotBeCreatedWithoutAnAdminSession() throws Exception {
        http.perform(post("/admin/demo-election")).andExpect(status().isUnauthorized());
        http.perform(post("/admin/demo-election").cookie(voter("Иван Петров"))).andExpect(status().isUnauthorized());
    }

    Cookie admin() throws Exception {
        return HttpLogin.cookie(http, "/api/auth/admin", person("Петър Георгиев").nationalId(),
            DemoPopulation.PIN, AdminAuthController.ADMIN_COOKIE);
    }

    /** Creates an election of {@code kind} in {@code areas}, gives every contest a candidate, and opens it. */
    String createAndOpen(Cookie admin, String kind, String areasJson) throws Exception {
        Instant now = Instant.now();
        String created = body(http.perform(post("/admin/elections").cookie(admin).contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"kind":"%s","districtIds":%s,"opensAt":"%s","closesAt":"%s"}"""
                    .formatted(kind, areasJson, now.minusSeconds(60), now.plusSeconds(3600))))
            .andExpect(status().isCreated()));
        String id = JsonPath.read(created, "$.id");
        String detail = body(http.perform(get("/api/elections/" + id).cookie(admin)).andExpect(status().isOk()));
        for (String contestId : JsonPath.<List<String>>read(detail, "$.contests[*].id")) {
            http.perform(post("/admin/contests/" + contestId + "/candidates").cookie(admin)
                    .contentType(MediaType.APPLICATION_JSON).content("{\"code\":1,\"label\":\"Кандидат\"}"))
                .andExpect(status().isCreated());
        }
        http.perform(post("/admin/elections/" + id + "/open").cookie(admin)).andExpect(status().isNoContent());
        return id;
    }

    @Test
    void localElectionsGetMayorAndCouncilPerChosenMunicipalityNamedAutomatically() throws Exception {
        Cookie admin = admin();
        String id = createAndOpen(admin, "LOCAL", "[\"PDV22\",\"RSE27\"]");

        String detail = body(http.perform(get("/api/elections/" + id).cookie(admin)));
        assertThat(JsonPath.<String>read(detail, "$.kind")).isEqualTo("LOCAL");
        assertThat(JsonPath.<String>read(detail, "$.name")).isEqualTo("Местни избори");
        assertThat(contestsSeenBy(voter("Георги Тодоров"), id))
            .containsExactlyInAnyOrder("Кмет на община Пловдив", "Общински съвет — Община Пловдив");
        assertThat(contestsSeenBy(voter("Иван Петров"), id)).isEmpty();
    }

    @Test
    void parliamentRunsPerConstituencyAndEachVoterSeesTheirOwn() throws Exception {
        String id = createAndOpen(admin(), "PARLIAMENT", "[\"MIR23\",\"MIR16\",\"MIR19\",\"MIR02\"]");

        assertThat(contestsSeenBy(voter("Георги Тодоров"), id)).containsExactly("Народно събрание — МИР 16 – Пловдив-град");
        assertThat(contestsSeenBy(voter("Иван Петров"), id)).containsExactly("Народно събрание — МИР 23 – София");
        assertThat(contestsSeenBy(voter("Елица Маринова"), id)).containsExactly("Народно събрание — МИР 2 – Бургас");
    }

    @Test
    void aPresidentialElectionIsOnEveryonesBallot() throws Exception {
        String id = createAndOpen(admin(), "PRESIDENT", "[]");
        for (String who : List.of("Иван Петров", "Георги Тодоров", "Николай Колев", "Елица Маринова")) {
            assertThat(contestsSeenBy(voter(who), id)).as(who).containsExactly("Президент и вицепрезидент на републиката");
        }
    }

    @Test
    void anElectionTypeCannotRunInTheWrongKindOfArea() throws Exception {
        Cookie admin = admin();
        Instant now = Instant.now();
        // Mayoral election in a constituency, parliament in a municipality: both refused.
        for (String bad : List.of("{\"kind\":\"MAYOR\",\"districtIds\":[\"MIR16\"]", "{\"kind\":\"PARLIAMENT\",\"districtIds\":[\"PDV22\"]")) {
            http.perform(post("/admin/elections").cookie(admin).contentType(MediaType.APPLICATION_JSON)
                    .content(bad + ",\"opensAt\":\"%s\",\"closesAt\":\"%s\"}".formatted(now.plusSeconds(60), now.plusSeconds(3600))))
                .andExpect(status().isBadRequest());
        }
        // A local election needs at least one municipality.
        http.perform(post("/admin/elections").cookie(admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"MAYOR\",\"districtIds\":[],\"opensAt\":\"%s\",\"closesAt\":\"%s\"}"
                    .formatted(now.plusSeconds(60), now.plusSeconds(3600))))
            .andExpect(status().isBadRequest());
    }

    @Test
    void theVoterSeesTheirNameFromTheEid() throws Exception {
        String ballot = body(http.perform(get("/api/ballot").cookie(voter("Мария Димитрова"))).andExpect(status().isOk()));
        assertThat(JsonPath.<String>read(ballot, "$.voterName")).isEqualTo("Мария Димитрова");
    }

    @Test
    void theBallotCheckIsGone() throws Exception {
        Cookie v = voter("Иван Петров");
        int s = http.perform(post("/api/vote/audit").cookie(v).contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andReturn().getResponse().getStatus();
        assertThat(s).isIn(404, 405);
        assertThat(http.perform(get("/api/audits/" + java.util.UUID.randomUUID())).andReturn().getResponse().getStatus())
            .isIn(404, 405);
    }

    @Test
    void votersGetTheirPageAndNothingElse() throws Exception {
        Cookie v = voter("Иван Петров");
        // The administrators' pages send a voter to the admin login.
        for (String page : List.of("/admin-elections.html", "/admin-election.html", "/admin-register.html",
                "/admin-search.html", "/admin-admins.html")) {
            http.perform(get(page).cookie(v))
                .andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl("/admin-login.html"));
        }
        // The full board, register and tally of every contest are closed to voters too.
        String anyContest = java.util.UUID.randomUUID().toString();
        for (String api : List.of("/api/elections", "/api/board/" + anyContest + "/head", "/api/register/" + anyContest,
                "/api/tally/" + anyContest, "/api/contests/" + anyContest + "/mix")) {
            http.perform(get(api).cookie(v)).andExpect(status().isUnauthorized());
        }
        // The register search is for admins only.
        http.perform(get("/admin/citizens?districtId=SOF46").cookie(v)).andExpect(status().isUnauthorized());
        // Their own page, the admin login page and their APIs work.
        http.perform(get("/vote.html").cookie(v)).andExpect(status().isOk());
        http.perform(get("/admin-login.html")).andExpect(status().isOk());
        http.perform(get("/api/my/elections").cookie(v)).andExpect(status().isOk());
        // An admin can open the administrators' pages.
        http.perform(get("/admin-elections.html").cookie(admin())).andExpect(status().isOk());
    }

    @Test
    void adminsSearchTheRegisterByAreaAndByNationalId() throws Exception {
        Cookie admin = admin();
        // A municipality and its МИР both list the Plovdiv voters, and only them.
        for (String area : List.of("PDV22", "MIR16")) {
            String body = http.perform(get("/admin/citizens?districtId=" + area).cookie(admin))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
            List<String> districts = JsonPath.read(body, "$.citizens[*].districtId");
            assertThat(districts).hasSizeGreaterThanOrEqualTo(2).containsOnly("PDV22");
        }
        // The 16-year-old is in the register but can't vote.
        String sofia = http.perform(get("/admin/citizens?districtId=SOF46").cookie(admin))
            .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        List<Boolean> canVote = JsonPath.read(sofia, "$.citizens[*].canVote");
        assertThat(canVote).contains(true, false);

        String georgi = DemoPopulation.PEOPLE.stream().filter(p -> p.name().equals("Георги Тодоров"))
            .findFirst().orElseThrow().nationalId();
        String one = http.perform(get("/admin/citizens/" + georgi).cookie(admin))
            .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        List<String> areas = JsonPath.read(one, "$.areas[*].id");
        assertThat(areas).containsExactly("PDV22", "MIR16", "BG");

        http.perform(get("/admin/citizens/123").cookie(admin)).andExpect(status().isBadRequest());
        http.perform(get("/admin/citizens?districtId=NOPE").cookie(admin)).andExpect(status().isNotFound());
    }

    @Test
    void theRegisterOnlyOffersElectionsFromTheVotersArea() throws Exception {
        Cookie admin = admin();
        String plovdiv = createAndOpen(admin, "MAYOR", "[\"PDV22\"]");
        http.perform(post("/admin/elections/" + plovdiv + "/close").cookie(admin)).andExpect(status().isNoContent());

        List<String> forPlovdiv = JsonPath.read(
            body(http.perform(get("/api/my/elections").cookie(voter("Мария Димитрова")))), "$[*].id");
        List<String> forBurgas = JsonPath.read(
            body(http.perform(get("/api/my/elections").cookie(voter("Елица Маринова")))), "$[*].id");
        assertThat(forPlovdiv).contains(plovdiv);
        assertThat(forBurgas).doesNotContain(plovdiv);

        // Not counted yet: the Plovdiv voter gets the election but no register rows.
        String r = body(http.perform(get("/api/my/register").cookie(voter("Мария Димитрова"))
            .param("electionId", plovdiv).param("tracker", "abc")).andExpect(status().isOk()));
        assertThat(JsonPath.<String>read(r, "$.status")).isEqualTo("CLOSED");
        assertThat(JsonPath.<List<Object>>read(r, "$.matches")).isEmpty();
        // The Burgas voter can't search it at all.
        http.perform(get("/api/my/register").cookie(voter("Елица Маринова"))
            .param("electionId", plovdiv).param("tracker", "abc")).andExpect(status().is4xxClientError());
    }

    @Test
    void adminsSeeHowManyCitizensEachCodeHasAndCanMoveAMunicipalityToAnotherMir() throws Exception {
        Cookie admin = admin();
        String districts = body(http.perform(get("/admin/districts").cookie(admin)).andExpect(status().isOk()));
        assertThat(JsonPath.<List<Integer>>read(districts, "$[?(@.id == 'PDV22')].citizens")).containsExactly(2);
        assertThat(JsonPath.<List<String>>read(districts, "$[?(@.id == 'PDV22')].parentId")).containsExactly("MIR16");

        String code = "MIRT" + java.util.UUID.randomUUID().toString().substring(0, 4);
        http.perform(post("/admin/districts").cookie(admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":\"%s\",\"name\":\"МИР тест %s\",\"kind\":\"REGION\"}".formatted(code, code)))
            .andExpect(status().isCreated());
        try {
            http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/admin/districts/BGS04/region")
                    .cookie(admin).contentType(MediaType.APPLICATION_JSON).content("{\"parentId\":\"%s\"}".formatted(code)))
                .andExpect(status().isNoContent());
            String id = createAndOpen(admin, "PARLIAMENT", "[\"" + code + "\"]");
            assertThat(contestsSeenBy(voter("Елица Маринова"), id)).containsExactly("Народно събрание — МИР тест " + code);
            // A МИР can't be put inside another МИР.
            http.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/admin/districts/" + code + "/region")
                    .cookie(admin).contentType(MediaType.APPLICATION_JSON).content("{\"parentId\":\"MIR16\"}"))
                .andExpect(status().isBadRequest());
        } finally {
            jdbc.update("UPDATE districts SET parent_id = 'MIR02' WHERE id = 'BGS04'");
        }
    }

    @Test
    void theLoginPageListsTheDemoPeople() throws Exception {
        String people = body(http.perform(get("/mock-eid/people")).andExpect(status().isOk()));
        List<String> names = JsonPath.read(people, "$[*].name");
        assertThat(names).contains("Иван Петров", "Елица Маринова", "Петър Георгиев");
        assertThat(JsonPath.<List<Boolean>>read(people, "$[?(@.name == 'Петър Георгиев')].admin")).containsExactly(true);
    }
}
