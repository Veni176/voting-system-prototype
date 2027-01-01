package votingsystem.lifecycle;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import votingsystem.tally.SimulatedTrusteeStore;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Opens and closes elections by themselves, at the start and end time the
 * admins set. Runs every 15 seconds.
 *
 * <ul>
 *   <li><b>Open:</b> an election still in SETUP whose start time has come and
 *       whose end time hasn't. It must have at least one contest, and every
 *       contest at least one candidate; otherwise it stays in SETUP (the admin
 *       page warns about this) and opens as soon as it is complete, if its
 *       end time hasn't passed by then.</li>
 *   <li><b>Close:</b> an OPEN election whose end time has passed.</li>
 *   <li><b>Count:</b> right after, every closed election is counted: the
 *       in-person list is applied, each contest's ballots are mixed by the
 *       simulated trustees and decrypted, and the results are published
 *       ({@link #count()}). An election whose trustee shares were never saved
 *       (created before V7) can't be counted this way and is skipped.</li>
 * </ul>
 *
 * <p>Voting is refused outside the window anyway ({@code ElectionWindow}), so
 * a few seconds' delay here never lets a late ballot in. Transitions go
 * through {@link ElectionLifecycleService}, which only moves an election from
 * the expected state, so a tick racing an admin's "close early" is harmless.
 * The operations log records them as done by "system".
 */
@Component
public class ElectionClock {

    private static final Logger log = LoggerFactory.getLogger(ElectionClock.class);

    private final JdbcTemplate jdbc;
    private final ElectionLifecycleService lifecycle;
    private final SimulatedTrusteeStore trustees;
    /** Elections already reported as impossible to count, so the log says it once. */
    private final Set<UUID> uncountable = ConcurrentHashMap.newKeySet();

    public ElectionClock(JdbcTemplate jdbc, ElectionLifecycleService lifecycle, SimulatedTrusteeStore trustees) {
        this.jdbc = jdbc;
        this.lifecycle = lifecycle;
        this.trustees = trustees;
    }

    public record Tick(int opened, int closed) { }

    @Scheduled(fixedDelayString = "PT15S")
    public void scheduledTick() {
        tick();
        count();
    }

    /**
     * Counts every contest of a closed election that has no published results
     * yet. Returns how many contests were counted. A failure is logged and
     * retried at the next tick.
     */
    public int count() {
        int counted = 0;
        for (UUID electionId : jdbc.queryForList(
                "SELECT id FROM elections WHERE status IN ('CLOSED', 'MIXING') ORDER BY closes_at", UUID.class)) {
            if (trustees.get(electionId) == null) {
                if (uncountable.add(electionId)) {
                    log.warn("Election {} can't be counted automatically: its trustee shares were not saved", electionId);
                }
                continue;
            }
            for (UUID contestId : jdbc.queryForList("""
                    SELECT c.id FROM contests c
                    WHERE c.election_id = ?
                      AND (c.frozen_at IS NULL
                           -- frozen with ballots to count (an empty contest has nothing in the register)
                           OR (EXISTS (SELECT 1 FROM signed_ballots s WHERE s.contest_id = c.id AND s.status = 'ACCEPTED')
                               AND NOT EXISTS (SELECT 1 FROM register r WHERE r.contest_id = c.id)))
                    ORDER BY c.name""", UUID.class, electionId)) {
                try {
                    trustees.simulateFullTally(contestId);
                    counted++;
                } catch (RuntimeException e) {
                    log.warn("Counting contest {} failed, will retry: {}", contestId, e.toString());
                }
            }
        }
        return counted;
    }

    public Tick tick() {
        int opened = 0;
        for (UUID id : jdbc.queryForList("""
                SELECT e.id FROM elections e
                WHERE e.status = 'SETUP' AND e.opens_at <= now() AND e.closes_at > now()
                  AND EXISTS (SELECT 1 FROM contests c WHERE c.election_id = e.id)
                  AND NOT EXISTS (SELECT 1 FROM contests c WHERE c.election_id = e.id
                                  AND NOT EXISTS (SELECT 1 FROM candidates k WHERE k.contest_id = c.id))""",
                UUID.class)) {
            try {
                lifecycle.open(id);
                opened++;
            } catch (ElectionLifecycleService.InvalidState raced) {
                log.debug("Election {} changed state before it could be opened", id);
            }
        }
        int closed = 0;
        for (UUID id : jdbc.queryForList(
                "SELECT id FROM elections WHERE status = 'OPEN' AND closes_at <= now()", UUID.class)) {
            try {
                lifecycle.close(id);
                closed++;
            } catch (ElectionLifecycleService.InvalidState raced) {
                log.debug("Election {} changed state before it could be closed", id);
            }
        }
        return new Tick(opened, closed);
    }
}
