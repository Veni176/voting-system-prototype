package votingsystem.voting;

/** Reasons a ballot is refused. */
public final class VotingExceptions {
    private VotingExceptions() { }

    /** This voter already has a ballot in this contest. */
    public static class AlreadyVoted extends RuntimeException {
        public AlreadyVoted() { super("You have already voted in this contest"); }
    }

    /** The contest isn't on this voter's ballot (another district or election). */
    public static class NotYourContest extends RuntimeException {
        public NotYourContest() { super("This contest is not on your ballot"); }
    }

    /**
     * The ballot failed a cryptographic or binding check (signature, signer,
     * nonce, size). The real reason is in {@link #getMessage()} for the log;
     * voters see only "Ballot rejected".
     */
    public static class BallotRejected extends RuntimeException {
        public BallotRejected(String reason) { super(reason); }
        public BallotRejected(String reason, Throwable cause) { super(reason, cause); }
    }

    /** The register changed (district or eligibility) since login; log in again. */
    public static class RegisterChanged extends RuntimeException {
        public RegisterChanged(String reason) { super(reason); }
    }
}
