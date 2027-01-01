package votingsystem.setup;

/** Errors raised by {@link ElectionSetupService}. */
public final class SetupExceptions {
    private SetupExceptions() { }

    /** The requested election, district, contest or candidate does not exist. */
    public static class NotFound extends RuntimeException {
        public NotFound(String what, Object id) { super(what + " not found: " + id); }
    }

    /** The election has left SETUP, so its contests and candidates are fixed. */
    public static class SetupLocked extends RuntimeException {
        public SetupLocked(Object electionId, ElectionStatus status) {
            super("election " + electionId + " is " + status + "; setup changes are only allowed in SETUP");
        }
    }
}
