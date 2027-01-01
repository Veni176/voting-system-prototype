package votingsystem.registry;

/**
 * The register's answer about one person on one election day.
 * Only {@code districtId} travels further (into the session); nothing else
 * from the register is kept.
 */
public record Eligibility(Status status, String districtId) {

    public enum Status { ELIGIBLE, NOT_IN_REGISTER, UNDERAGE, DISQUALIFIED }

    public boolean eligible() { return status == Status.ELIGIBLE; }

    public static Eligibility of(Status status) { return new Eligibility(status, null); }
}
