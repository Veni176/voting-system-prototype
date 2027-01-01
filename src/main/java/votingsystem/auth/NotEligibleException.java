package votingsystem.auth;

import votingsystem.registry.Eligibility;

/** The person proved who they are, but the register says they may not vote. */
public class NotEligibleException extends RuntimeException {
    private final Eligibility.Status reason;

    public NotEligibleException(Eligibility.Status reason) {
        super("Not eligible: " + reason);
        this.reason = reason;
    }

    public Eligibility.Status reason() { return reason; }
}
