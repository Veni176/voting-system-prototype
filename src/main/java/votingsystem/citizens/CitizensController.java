package votingsystem.citizens;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import votingsystem.identity.IdentityException;
import votingsystem.identity.NationalIdNormalizer;
import votingsystem.setup.SetupExceptions;
import votingsystem.voting.BallotService;

import java.time.LocalDate;
import java.time.Period;
import java.time.ZoneId;
import java.util.List;

/**
 * Admin search over the population register (behind {@code AdminAuthInterceptor}).
 *
 * <pre>
 * GET /admin/citizens?districtId=PDV   everyone who votes in that area: a municipality's own
 *                                      citizens, a МИР's municipalities, or the whole country
 * GET /admin/citizens/{nationalId}     one citizen and every area they vote in
 * </pre>
 */
@RestController
@RequestMapping("/admin/citizens")
public class CitizensController {

    /** At most this many rows per area search, so the whole country doesn't come back in one page. */
    static final int LIMIT = 500;
    private static final int VOTING_AGE = 18;

    private final JdbcTemplate jdbc;
    private final BallotService ballots;
    private final ZoneId zone;

    public CitizensController(JdbcTemplate jdbc, BallotService ballots,
                              @org.springframework.beans.factory.annotation.Value("${voting.zone:Europe/Sofia}") String zone) {
        this.jdbc = jdbc;
        this.ballots = ballots;
        this.zone = ZoneId.of(zone);
    }

    /** {@code canVote}: 18 or older today and not disqualified. */
    public record CitizenRow(String nationalId, LocalDate birthDate, int age, boolean eligible, boolean canVote,
                             String districtId, String districtName) { }

    public record AreaSearch(String districtId, String districtName, String kind, long total, boolean truncated,
                             List<CitizenRow> citizens) { }

    public record Area(String id, String name, String kind) { }

    public record CitizenDetail(CitizenRow citizen, List<Area> areas) { }

    @GetMapping
    public AreaSearch byArea(@RequestParam String districtId) {
        Area area = area(districtId);
        String where = switch (area.kind()) {
            case "COUNTRY" -> "TRUE";
            case "REGION" -> "c.district_id IN (SELECT id FROM districts WHERE parent_id = ?)";
            default -> "c.district_id = ?";
        };
        Object[] args = "COUNTRY".equals(area.kind()) ? new Object[0] : new Object[] { area.id() };
        Long total = jdbc.queryForObject("SELECT count(*) FROM citizens c WHERE " + where, Long.class, args);
        List<CitizenRow> rows = jdbc.query("""
            SELECT c.national_id, c.birth_date, c.eligible, c.district_id, d.name
            FROM citizens c JOIN districts d ON d.id = c.district_id
            WHERE\s""" + where + " ORDER BY d.name, c.national_id LIMIT " + LIMIT,
            (rs, n) -> row(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getBoolean(3),
                rs.getString(4), rs.getString(5)), args);
        long t = total == null ? 0 : total;
        return new AreaSearch(area.id(), area.name(), area.kind(), t, t > rows.size(), rows);
    }

    @GetMapping("/{nationalId}")
    public CitizenDetail byNationalId(@PathVariable String nationalId) {
        String egn;
        try {
            egn = NationalIdNormalizer.normalize(nationalId);
        } catch (IdentityException e) {
            throw new IllegalArgumentException("Invalid national ID");
        }
        CitizenRow c = jdbc.query("""
            SELECT c.national_id, c.birth_date, c.eligible, c.district_id, d.name
            FROM citizens c JOIN districts d ON d.id = c.district_id WHERE c.national_id = ?""",
            rs -> rs.next() ? row(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getBoolean(3),
                rs.getString(4), rs.getString(5)) : null, egn);
        if (c == null) throw new SetupExceptions.NotFound("citizen", "******" + egn.substring(6));
        List<Area> areas = ballots.areasOf(c.districtId()).stream().map(this::area).toList();
        return new CitizenDetail(c, areas);
    }

    private Area area(String id) {
        Area a = jdbc.query("SELECT id, name, kind FROM districts WHERE id = ?",
            rs -> rs.next() ? new Area(rs.getString(1), rs.getString(2), rs.getString(3)) : null, id);
        if (a == null) throw new SetupExceptions.NotFound("district", id);
        return a;
    }

    private CitizenRow row(String egn, LocalDate born, boolean eligible, String districtId, String districtName) {
        int age = Period.between(born, LocalDate.now(zone)).getYears();
        return new CitizenRow(egn, born, age, eligible, eligible && age >= VOTING_AGE, districtId, districtName);
    }
}
