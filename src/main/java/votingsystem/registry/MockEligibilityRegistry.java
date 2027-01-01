package votingsystem.registry;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Date;
import java.time.LocalDate;
import java.time.Period;

/**
 * Answers from the mock {@code citizens} table. Rules: listed in the register,
 * not disqualified, and at least 18 years old on election day.
 */
@Component
public class MockEligibilityRegistry implements EligibilityRegistry {

    static final int VOTING_AGE = 18;

    private final JdbcTemplate jdbc;

    public MockEligibilityRegistry(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Eligibility check(String nationalId, LocalDate electionDay) {
        return jdbc.query(
            "SELECT birth_date, eligible, district_id FROM citizens WHERE national_id = ?",
            rs -> {
                if (!rs.next()) return Eligibility.of(Eligibility.Status.NOT_IN_REGISTER);
                LocalDate born = rs.getObject("birth_date", Date.class).toLocalDate();
                if (Period.between(born, electionDay).getYears() < VOTING_AGE) {
                    return Eligibility.of(Eligibility.Status.UNDERAGE);
                }
                if (!rs.getBoolean("eligible")) return Eligibility.of(Eligibility.Status.DISQUALIFIED);
                return new Eligibility(Eligibility.Status.ELIGIBLE, rs.getString("district_id"));
            },
            nationalId);
    }
}
