package votingsystem.auth;

import org.springframework.stereotype.Service;
import votingsystem.config.VotingProperties;
import votingsystem.identity.SignedChallenge;
import votingsystem.identity.VoterKeyService;
import votingsystem.registry.Eligibility;
import votingsystem.registry.EligibilityRegistry;

import java.time.LocalDate;
import java.util.UUID;

/**
 * Voter login: the one place where identity providers meet the register.
 * The national ID exists only inside {@link #login}; everything after it sees
 * the voter key and the district.
 *
 * <p>A voter logs in once, not per election. Anyone the register lists as a
 * voter may log in; which elections they then see depends on their district
 * (see {@code BallotService}). Someone from a city with no election running
 * logs in fine and simply sees that there is nothing to vote on.
 */
@Service
public class LoginService {

    private final EidAuthenticator eid;
    private final SessionService sessions;
    private final EligibilityRegistry registry;
    private final VoterKeyService keys;
    private final VotingProperties props;

    public LoginService(EidAuthenticator eid, SessionService sessions, EligibilityRegistry registry,
                        VoterKeyService keys, VotingProperties props) {
        this.eid = eid;
        this.sessions = sessions;
        this.registry = registry;
        this.keys = keys;
        this.props = props;
    }

    /** Step 1: a fresh challenge. */
    public NonceService.Issued challenge() {
        return eid.challenge();
    }

    /** Step 2: check the signed challenge and the register, and open a session. */
    public VoterSession login(String issuer, String nonce, SignedChallenge signed) {
        EidAuthenticator.Signer signer = eid.authenticate(issuer, nonce, LoginPayload.voterBytes(nonce), signed);
        String nationalId = signer.nationalId();
        // Age is measured today. Casting checks it again against each election's day.
        Eligibility e = registry.check(nationalId, LocalDate.now(props.zone()));
        if (!e.eligible()) throw new NotEligibleException(e.status());
        return sessions.create(keys.voterKey(nationalId), e.districtId(), signer.name());
    }

    public void logout(UUID sessionId) {
        sessions.delete(sessionId);
    }
}
