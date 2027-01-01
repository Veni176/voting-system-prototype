package votingsystem.mockeid;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import votingsystem.identity.IdentityException;
import votingsystem.identity.NationalIdNormalizer;

import java.security.SecureRandom;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Test mode only: people an administrator adds to the population register
 * together with a test eID card (table {@code test_citizens}, V9). Their cards
 * are issued again at every start, since the mock eID keeps cards in memory.
 */
@Service
@ConditionalOnProperty(name = "voting.mock-eid.enabled", havingValue = "true")
public class TestCitizens {

    private final JdbcTemplate jdbc;
    private final MockEidProvider eid;
    private final SecureRandom random = new SecureRandom();

    public TestCitizens(JdbcTemplate jdbc, MockEidProvider eid) {
        this.jdbc = jdbc;
        this.eid = eid;
    }

    public record TestCitizen(String nationalId, String name, String pin, LocalDate born, String districtId,
                              String districtName, boolean eligible, Instant addedAt) { }

    /** A problem with what the admin entered; shown to them as is. */
    public static class Invalid extends IllegalArgumentException {
        public Invalid(String message) { super(message); }
    }

    public List<TestCitizen> list() {
        return jdbc.query("""
            SELECT t.national_id, t.name, t.pin, c.birth_date, c.district_id, d.name, c.eligible, t.added_at
            FROM test_citizens t
            JOIN citizens c ON c.national_id = t.national_id
            JOIN districts d ON d.id = c.district_id
            ORDER BY t.added_at DESC""",
            (rs, n) -> new TestCitizen(rs.getString(1), rs.getString(2), rs.getString(3),
                rs.getDate(4).toLocalDate(), rs.getString(5), rs.getString(6), rs.getBoolean(7),
                rs.getTimestamp(8).toInstant()));
    }

    /**
     * Adds (or updates) the person in the register and issues their card.
     * With no ЕГН given, a valid one is made from the birth date.
     *
     * @return the person as stored, with the ЕГН that was used
     */
    @Transactional
    public TestCitizen add(String nationalId, String name, LocalDate born, String districtId, String pin,
                           boolean eligible) {
        if (name == null || name.isBlank()) throw new Invalid("Name is required");
        if (born == null) throw new Invalid("Birth date is required");
        if (born.isAfter(LocalDate.now())) throw new Invalid("The birth date is in the future");
        if (pin == null || !pin.matches("\\d{4,8}")) throw new Invalid("PIN must be 4-8 digits");
        Integer areas = jdbc.queryForObject(
            "SELECT count(*) FROM districts WHERE id = ? AND kind = 'MUNICIPALITY'", Integer.class, districtId);
        if (areas == null || areas == 0) throw new Invalid("Choose a municipality");

        String egn;
        if (nationalId == null || nationalId.isBlank()) {
            egn = newEgn(born);
        } else {
            try {
                egn = NationalIdNormalizer.normalize(nationalId);
            } catch (IdentityException e) {
                throw new Invalid("Invalid ЕГН");
            }
            if (!born.equals(birthDate(egn))) throw new Invalid("The ЕГН does not match the birth date");
        }

        jdbc.update("""
            INSERT INTO citizens (national_id, birth_date, eligible, district_id) VALUES (?, ?, ?, ?)
            ON CONFLICT (national_id) DO UPDATE
            SET birth_date = EXCLUDED.birth_date, eligible = EXCLUDED.eligible,
                district_id = EXCLUDED.district_id, updated_at = now()""",
            egn, Date.valueOf(born), eligible, districtId);
        jdbc.update("""
            INSERT INTO test_citizens (national_id, name, pin) VALUES (?, ?, ?)
            ON CONFLICT (national_id) DO UPDATE SET name = EXCLUDED.name, pin = EXCLUDED.pin""",
            egn, name.strip(), pin);
        eid.enroll("PNOBG-" + egn, name.strip(), pin, true);
        return list().stream().filter(t -> t.nationalId().equals(egn)).findFirst().orElseThrow();
    }

    /**
     * Removes the person's test card (it is revoked) and their entry here. They
     * stay in the population register; to stop them voting, remove the
     * "has the right to vote" mark instead.
     */
    @Transactional
    public boolean removeCard(String nationalId) {
        int n = jdbc.update("DELETE FROM test_citizens WHERE national_id = ?", nationalId);
        if (n > 0) eid.revoke(nationalId);
        return n > 0;
    }

    /** At startup: a fresh card for everyone in the table. */
    public int reissueAll() {
        List<TestCitizen> all = list();
        for (TestCitizen t : all) eid.enroll("PNOBG-" + t.nationalId(), t.name(), t.pin(), true);
        return all.size();
    }

    // ------------------------------------------------------------------ ЕГН

    /** A valid ЕГН for this birth date that nobody in the register has yet. */
    String newEgn(LocalDate born) {
        String date = datePart(born);
        for (int attempt = 0; attempt < 200; attempt++) {
            String nine = date + String.format("%03d", random.nextInt(1000));
            String egn = nine + NationalIdNormalizer.checkDigit(nine);
            Integer taken = jdbc.queryForObject("SELECT count(*) FROM citizens WHERE national_id = ?", Integer.class, egn);
            if (taken != null && taken == 0) return egn;
        }
        throw new Invalid("No free ЕГН left for this birth date");
    }

    /** YYMMDD, with 20 added to the month for 1800–1899 and 40 for 2000 onwards. */
    static String datePart(LocalDate born) {
        int y = born.getYear(), m = born.getMonthValue();
        if (y < 1800 || y > 2099) throw new Invalid("The birth date must be between 1800 and 2099");
        if (y < 1900) m += 20;
        else if (y >= 2000) m += 40;
        return String.format("%02d%02d%02d", y % 100, m, born.getDayOfMonth());
    }

    /** The birth date the ЕГН's first six digits stand for. */
    static LocalDate birthDate(String egn) {
        int y = Integer.parseInt(egn.substring(0, 2)), m = Integer.parseInt(egn.substring(2, 4));
        int d = Integer.parseInt(egn.substring(4, 6));
        int century = 1900;
        if (m > 40) { m -= 40; century = 2000; } else if (m > 20) { m -= 20; century = 1800; }
        try {
            return LocalDate.of(century + y, m, d);
        } catch (java.time.DateTimeException e) {
            return null;
        }
    }
}
