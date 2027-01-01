package votingsystem.mockeid;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import votingsystem.crypto.ElGamalGroup;
import votingsystem.crypto.ShamirSecretSharing;
import votingsystem.lifecycle.ElectionLifecycleService;
import votingsystem.setup.Contest;
import votingsystem.setup.Election;
import votingsystem.setup.ElectionKind;
import votingsystem.setup.ElectionSetupService;
import votingsystem.tally.SimulatedTrusteeStore;
import votingsystem.tally.TallyService;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Development only ({@code voting.mock-eid.enabled=true}).
 *
 * <ul>
 *   <li>{@code GET /mock-eid/people}: the demo population, so the login pages
 *       can offer "log in as …" buttons (public, like the rest of the mock eID).</li>
 *   <li>{@code POST /admin/demo-election}: a ready-made mayoral election running
 *       now in Sofia, Plovdiv and Ruse (not Burgas). Under {@code /admin}, so only
 *       a logged-in administrator can create it.</li>
 * </ul>
 */
@RestController
@ConditionalOnProperty(name = "voting.mock-eid.enabled", havingValue = "true")
public class DemoController {

    private final DemoPopulation population;
    private final ElectionSetupService setup;
    private final ElectionLifecycleService lifecycle;
    private final TallyService tally;
    private final SimulatedTrusteeStore simulatedTrustees;
    private final JdbcTemplate jdbc;
    private final TestCitizens testCitizens;

    public DemoController(DemoPopulation population, ElectionSetupService setup, ElectionLifecycleService lifecycle,
                          TallyService tally, SimulatedTrusteeStore simulatedTrustees, JdbcTemplate jdbc,
                          TestCitizens testCitizens) {
        this.testCitizens = testCitizens;
        this.population = population;
        this.setup = setup;
        this.lifecycle = lifecycle;
        this.tally = tally;
        this.simulatedTrustees = simulatedTrustees;
        this.jdbc = jdbc;
    }

    public record PersonView(String nationalId, String name, String pin, String districtName, String note,
                             boolean admin) { }

    @GetMapping("/mock-eid/people")
    public List<PersonView> people() {
        java.util.Map<String, String> names = new java.util.HashMap<>();
        jdbc.query("SELECT id, name FROM districts",
            (org.springframework.jdbc.core.RowCallbackHandler) rs -> names.put(rs.getString(1), rs.getString(2)));
        List<PersonView> out = new java.util.ArrayList<>(population.everyone().stream().map(p -> new PersonView(
            p.nationalId(), p.name(), DemoPopulation.PIN,
            p.districtId() == null ? null : names.get(p.districtId()),
            p.note(), isAdmin(p.nationalId()))).toList());
        // Test citizens added by an admin, each with their own PIN.
        java.util.Set<String> listed = new java.util.HashSet<>(out.stream().map(PersonView::nationalId).toList());
        for (TestCitizens.TestCitizen t : testCitizens.list()) {
            if (!listed.add(t.nationalId())) continue;
            out.add(new PersonView(t.nationalId(), t.name(), t.pin(), t.districtName(),
                t.eligible() ? "добавен от администратор" : "добавен от администратор, без право на глас",
                isAdmin(t.nationalId())));
        }
        return out;
    }

    private boolean isAdmin(String nationalId) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM administrators WHERE national_id = ?", Long.class, nationalId);
        return n != null && n > 0;
    }

    public record DemoElection(UUID electionId, String name, Instant closesAt) { }

    @PostMapping("/admin/demo-election")
    @ResponseStatus(HttpStatus.CREATED)
    public DemoElection createDemoElection() {
        ElGamalGroup group = ElGamalGroup.STANDARD_2048;
        ShamirSecretSharing.KeyCeremony ceremony = ShamirSecretSharing.deal(
            group, 2, List.of("ЦИК", "Гражданско общество", "Академична общност"));

        Instant now = Instant.now();
        Election e = setup.createElection(
            "Частични избори за кмет (" + UUID.randomUUID().toString().substring(0, 4) + ")", ElectionKind.MAYOR,
            now.minus(5, ChronoUnit.MINUTES), now.plus(8, ChronoUnit.HOURS),
            group.toJson(), ceremony.publicKeyHex());
        tally.saveCeremony(e.getId(), ceremony);
        simulatedTrustees.store(e.getId(), ceremony);

        mayor(e, DemoPopulation.SOFIA, "Кмет на Столична община", "Елена Георгиева", "Виктор Николов", "Мария Иванова");
        mayor(e, DemoPopulation.PLOVDIV, "Кмет на община Пловдив", "Стефан Димитров", "Радостина Колева");
        mayor(e, DemoPopulation.RUSE, "Кмет на община Русе", "Пламен Стоянов", "Десислава Атанасова");
        mayor(e, DemoPopulation.VIDIN, "Кмет на община Видин", "Огнян Цеков", "Петя Лазарова");
        mayor(e, DemoPopulation.SHUMEN, "Кмет на община Шумен", "Ахмед Юсеинов", "Красимира Христова", "Любомир Енчев");

        lifecycle.open(e.getId());
        return new DemoElection(e.getId(), e.getName(), e.getClosesAt());
    }

    private void mayor(Election e, String districtId, String name, String... candidates) {
        Contest c = setup.addContest(e.getId(), districtId, name, "MAYOR");
        for (int i = 0; i < candidates.length; i++) {
            setup.addCandidate(c.getId(), (short) (i + 1), candidates[i]);
        }
    }
}
