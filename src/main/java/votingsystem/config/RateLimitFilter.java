package votingsystem.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple per-IP fixed-window rate limiter on {@code /api/auth/**}, {@code /mock-eid/**} and {@code /public/**}
 * to slow credential-stuffing and challenge-flooding attacks.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    private record Window(long minuteEpoch, int count) { }

    private final HardeningProperties props;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicLong lastSweepMinute = new java.util.concurrent.atomic.AtomicLong();

    public RateLimitFilter(HardeningProperties props) {
        this.props = props;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        int limit = props.authRateLimitPerMinute();
        String path = req.getRequestURI();
        if (limit > 0 && (path.startsWith("/api/auth/") || path.startsWith("/mock-eid/") || path.startsWith("/public/"))) {
            String ip = req.getRemoteAddr() == null ? "unknown" : req.getRemoteAddr();
            long minute = Instant.now().getEpochSecond() / 60;
            long last = lastSweepMinute.get();
            if (last != minute && lastSweepMinute.compareAndSet(last, minute)) {
                evictOlderThan(minute);                     // one thread per new minute does it
            }
            Window updated = windows.compute(ip, (k, w) ->
                (w == null || w.minuteEpoch() != minute)
                    ? new Window(minute, 1)
                    : new Window(minute, w.count() + 1));
            if (updated.count() > limit) {
                res.setStatus(429);
                res.setContentType("application/json");
                res.getWriter().write("{\"error\":\"Too many requests\"}");
                return;
            }
        }
        chain.doFilter(req, res);
    }

    public void reset() {
        windows.clear();
    }

    /**
     * Drops counters from minutes that are over. Without this the map keeps
     * one entry per IP ever seen and grows without limit (memory exhaustion
     * by an attacker cycling addresses). Called by the maintenance job and,
     * cheaply, at most once per minute from the request path.
     */
    public int evictStale() {
        return evictOlderThan(Instant.now().getEpochSecond() / 60);
    }

    int evictOlderThan(long minute) {
        int before = windows.size();
        windows.values().removeIf(w -> w.minuteEpoch() < minute);
        return before - windows.size();
    }

    int trackedClients() {
        return windows.size();
    }
}
