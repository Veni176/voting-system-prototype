package votingsystem.admin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import votingsystem.identity.IdentityException;
import votingsystem.identity.NationalIdNormalizer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Settings for the admin portal ({@code voting.admin.*}).
 *
 * @param sessionTtl how long an admin session lasts (fixed, not extended by activity)
 * @param bootstrap  the first administrators, added at startup:
 *                   {@code "EGN:Name,EGN:Name"} (the name part is optional)
 */
@ConfigurationProperties(prefix = "voting.admin")
public record AdminProperties(Duration sessionTtl, String bootstrap) {

    private static final Logger log = LoggerFactory.getLogger(AdminProperties.class);

    public AdminProperties {
        if (sessionTtl == null) sessionTtl = Duration.ofMinutes(30);
        if (bootstrap == null) bootstrap = "";
    }

    /** One valid entry of the {@code bootstrap} setting. */
    public record BootstrapAdmin(String nationalId, String name) { }

    /**
     * The valid entries of {@code VOTING_BOOTSTRAP_ADMINS}. A bad entry (not 10
     * digits, wrong check digit) is skipped with a warning instead of stopping
     * the application: a typo in a setting shouldn't take the site down.
     * The warning names the entry's position and its last 4 digits, not the
     * whole personal number.
     */
    public List<BootstrapAdmin> bootstrapAdmins() {
        List<BootstrapAdmin> out = new ArrayList<>();
        String[] entries = bootstrap.split(",");
        for (int i = 0; i < entries.length; i++) {
            String entry = entries[i].trim();
            if (entry.isEmpty()) continue;
            String[] parts = entry.split(":", 2);
            String raw = parts[0].trim();
            String name = parts.length > 1 && !parts[1].isBlank() ? parts[1].trim() : "Администратор";
            try {
                out.add(new BootstrapAdmin(NationalIdNormalizer.normalize(raw), name));
            } catch (IdentityException e) {
                log.warn("VOTING_BOOTSTRAP_ADMINS entry {} ({}, ending in {}) is skipped: {}.{}",
                    i + 1, name, last4(raw), e.getMessage(), hint(raw));
            }
        }
        return out;
    }

    private static String last4(String raw) {
        String digits = raw.replaceAll("\\D", "");
        return digits.length() >= 4 ? digits.substring(digits.length() - 4) : "?";
    }

    /** For a made-up test number: what the last digit has to be. */
    private static String hint(String raw) {
        String digits = raw.replaceAll("\\D", "");
        if (digits.length() != 10) return " An EGN has exactly 10 digits.";
        return " For these first nine digits the last digit must be "
            + NationalIdNormalizer.checkDigit(digits.substring(0, 9)) + ".";
    }
}
