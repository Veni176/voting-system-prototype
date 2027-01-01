package votingsystem.mockeid;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import votingsystem.admin.AdminProperties;
import votingsystem.identity.NationalIdNormalizer;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Development only ({@code voting.mock-eid.enabled=true}): a small population
 * register, standing in for GRAO, and a test eID card for each person.
 *
 * <p>The areas themselves (every municipality and МИР) come from migration V6;
 * this adds people in a spread of them. Sofia, Plovdiv, Ruse, Видин and Шумен
 * get a demo mayoral election (see {@code DemoController}); the rest show a
 * voter whose municipality has no election. One 16-year-old shows the age
 * check, and one person deprived of the vote shows the "disqualified" check.
 * Петър Георгиев is also an administrator, to show that an admin votes like
 * anyone else and does admin work through the separate admin login.
 *
 * <p>Runs at every startup: the register rows are upserted, and the cards are
 * re-issued because the mock eID keeps them in memory only. Every card's PIN is
 * 1234. People listed in {@code VOTING_BOOTSTRAP_ADMINS} also get a card, so the
 * first admin can log in.
 */
@Component
@Order(10)
@ConditionalOnProperty(name = "voting.mock-eid.enabled", havingValue = "true")
public class DemoPopulation implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoPopulation.class);

    public static final String PIN = "1234";

    /** Official ЕКАТТЕ municipality codes (see V6) of the cities used in the demo. */
    public static final String SOFIA = "SOF46", PLOVDIV = "PDV22", RUSE = "RSE27", BURGAS = "BGS04",
        VIDIN = "VID09", SHUMEN = "SHU30";

    /** {@code eligible = false}: deprived of the right to vote (the register's "disqualified"). */
    public record Person(String nationalId, String name, LocalDate born, String districtId, String note,
                         boolean admin, boolean eligible) { }

    /** The EGN's first six digits are the birth date (month + 40 for people born from 2000). */
    public static final List<Person> PEOPLE = List.of(
        person("850314000", "Иван Петров", "1985-03-14", SOFIA, null),
        person("910722111", "Анна Стоянова", "1991-07-22", SOFIA, null),
        new Person(egn("790505333"), "Петър Георгиев", LocalDate.parse("1979-05-05"), SOFIA, "също администратор", true, true),
        person("104520444", "Калина Иванова", "2010-05-20", SOFIA, "на 16 години, без право на глас"),
        person("781105222", "Георги Тодоров", "1978-11-05", PLOVDIV, null),
        person("880212555", "Мария Димитрова", "1988-02-12", PLOVDIV, null),
        person("820930666", "Николай Колев", "1982-09-30", RUSE, null),
        person("950418777", "Елица Маринова", "1995-04-18", BURGAS, null),
        person("760823121", "Цветан Младенов", "1976-08-23", VIDIN, null),
        person("990117244", "Даниела Петкова", "1999-01-17", VIDIN, null),
        person("870609363", "Хасан Мехмедов", "1987-06-09", SHUMEN, null),
        person("930311484", "Росица Костадинова", "1993-03-11", SHUMEN, null),
        person("810227505", "Димитър Ангелов", "1981-02-27", "VAR06", null),
        person("970730626", "Теодора Николова", "1997-07-30", "VAR06", null),
        new Person(egn("740915747"), "Борис Неделчев", LocalDate.parse("1974-09-15"), "VAR06",
            "лишен от право на глас", false, false),
        person("890404868", "Стоян Илиев", "1989-04-04", "VTR04", null),
        person("920819989", "Милена Стоянова", "1992-08-19", "SZR31", null),
        person("830122101", "Атанас Китанов", "1983-01-22", "BLG03", null),
        person("960605222", "Валентина Цветкова", "1996-06-05", "PVN24", null),
        person("780312343", "Илия Чавдаров", "1978-03-12", "SML31", null),
        person("900928464", "Красимир Попов", "1990-09-28", "PDV01", "Асеновград: МИР 17, не 16"),
        person("045103585", "Ралица Великова", "2004-11-03", "DOB28", null),
        person("860717606", "Емил Танев", "1986-07-17", "HKV34", null));

    private static Person person(String nineDigits, String name, String born, String district, String note) {
        return new Person(egn(nineDigits), name, LocalDate.parse(born), district, note, false, true);
    }

    private static String egn(String nineDigits) {
        return nineDigits + NationalIdNormalizer.checkDigit(nineDigits);
    }

    private final JdbcTemplate jdbc;
    private final MockEidProvider eid;
    private final AdminProperties adminProps;
    private final TestCitizens testCitizens;
    private final List<Person> bootstrapAdmins = new ArrayList<>();

    public DemoPopulation(JdbcTemplate jdbc, MockEidProvider eid, AdminProperties adminProps,
                          TestCitizens testCitizens) {
        this.jdbc = jdbc;
        this.eid = eid;
        this.adminProps = adminProps;
        this.testCitizens = testCitizens;
    }

    @Override
    public void run(ApplicationArguments args) {
        for (Person p : PEOPLE) {
            jdbc.update("""
                INSERT INTO citizens (national_id, birth_date, eligible, district_id) VALUES (?, ?, ?, ?)
                ON CONFLICT (national_id) DO UPDATE
                SET birth_date = EXCLUDED.birth_date, eligible = EXCLUDED.eligible,
                    district_id = EXCLUDED.district_id, updated_at = now()""",
                p.nationalId(), Date.valueOf(p.born()), p.eligible(), p.districtId());
            eid.enroll("PNOBG-" + p.nationalId(), p.name(), PIN, true);
            if (p.admin()) {
                jdbc.update("""
                    INSERT INTO administrators (national_id, name) VALUES (?, ?)
                    ON CONFLICT (national_id) DO NOTHING""", p.nationalId(), p.name());
            }
        }
        // Cards for the configured first admins, so they can log in to the admin portal.
        for (votingsystem.admin.AdminProperties.BootstrapAdmin b : adminProps.bootstrapAdmins()) {
            String egn = b.nationalId(), name = b.name();
            if (PEOPLE.stream().anyMatch(p -> p.nationalId().equals(egn))) continue;
            eid.enroll("PNOBG-" + egn, name, PIN, true);
            bootstrapAdmins.add(new Person(egn, name, null, null, "администратор от настройката", true, true));
        }
        // Test citizens an administrator added: their cards are lost at every restart, so issue them again.
        int added = testCitizens.reissueAll();
        log.info("Demo register ready: {} people (test eID PIN {}), plus {} test citizens added by admins",
            PEOPLE.size(), PIN, added);
    }

    /** Everyone with a test card, for the login pages' "log in as" buttons. */
    public List<Person> everyone() {
        List<Person> all = new ArrayList<>(PEOPLE);
        all.addAll(bootstrapAdmins);
        return all;
    }
}
