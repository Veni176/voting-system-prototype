package votingsystem.voting;

import org.springframework.jdbc.core.JdbcTemplate;
import votingsystem.TestEgn;
import votingsystem.auth.LoginPayload;
import votingsystem.auth.LoginService;
import votingsystem.auth.VoterSession;
import votingsystem.identity.SignedChallenge;
import votingsystem.mockeid.MockEidProvider;
import votingsystem.setup.Contest;
import votingsystem.setup.ElectionSetupService;

import java.security.cert.X509Certificate;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * An open election with two districts: "Sofia" (mayor + council) and
 * "Plovdiv" (mayor), each with candidates, and helpers to make voters, log
 * them in and sign ballots with their mock eID.
 */
class VotingFixture {

    static final String PIN = "2468";

    final ElectionSetupService setup;
    final JdbcTemplate jdbc;
    final MockEidProvider eid;
    final LoginService login;
    final CastService casting;

    final UUID election;
    final String sofia;
    final String plovdiv;
    final Contest sofiaMayor;
    final Contest sofiaCouncil;
    final Contest plovdivMayor;

    VotingFixture(ElectionSetupService setup, JdbcTemplate jdbc, MockEidProvider eid,
                  LoginService login, CastService casting) {
        this.setup = setup;
        this.jdbc = jdbc;
        this.eid = eid;
        this.login = login;
        this.casting = casting;

        Instant now = Instant.now();
        election = setup.createElection("Local elections", now.minus(1, ChronoUnit.HOURS),
            now.plus(1, ChronoUnit.HOURS), "{}", "pk-" + UUID.randomUUID()).getId();
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        sofia = setup.createDistrict("SOF" + suffix, "Sofia " + suffix, "MUNICIPALITY").getId();
        plovdiv = setup.createDistrict("PDV" + suffix, "Plovdiv " + suffix, "MUNICIPALITY").getId();

        sofiaMayor = setup.addContest(election, sofia, "Mayor", "MAYOR");
        sofiaCouncil = setup.addContest(election, sofia, "Council", "COUNCIL");
        plovdivMayor = setup.addContest(election, plovdiv, "Mayor", "MAYOR");
        for (Contest c : List.of(sofiaMayor, sofiaCouncil, plovdivMayor)) {
            setup.addCandidate(c.getId(), (short) 1, "Alice " + c.getName());
            setup.addCandidate(c.getId(), (short) 2, "Bob " + c.getName());
        }
        jdbc.update("UPDATE elections SET status = 'OPEN' WHERE id = ?", election);
    }

    /** A registered, eligible adult with an eID; returns their EGN. */
    String newVoter(String district) {
        String egn = TestEgn.random();
        jdbc.update("INSERT INTO citizens (national_id, birth_date, eligible, district_id) VALUES (?, ?, true, ?)",
            egn, Date.valueOf(LocalDate.now().minusYears(30)), district);
        eid.enroll("PNOBG-" + egn, "Voter " + egn, PIN, true);
        return egn;
    }

    VoterSession logIn(String egn) {
        String nonce = login.challenge().nonce();
        return login.login("qes", nonce, sign(egn, LoginPayload.voterText(nonce)));
    }

    SignedChallenge sign(String egn, String payloadText) {
        var r = eid.sign(egn, PIN, payloadText.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        return new SignedChallenge(r.signature(), der(r.chain()));
    }

    /** Stand-in ciphertext for elections without a real ElGamal group: random bytes. */
    static byte[] fakeCiphertext() {
        byte[] b = new byte[96];
        ThreadLocalRandom.current().nextBytes(b);
        return b;
    }

    /** The full browser flow: prepare, sign the returned payload with the eID, cast. */
    CastService.Receipt vote(VoterSession s, String egn, UUID contestId, byte[] ciphertext) {
        CastService.Prepared p = casting.prepare(s, contestId, votingsystem.board.BoardHash.receipt(ciphertext));
        return casting.cast(s, contestId, "qes", ciphertext, p.nonce(), sign(egn, p.payload()));
    }

    static List<byte[]> der(List<X509Certificate> chain) {
        return chain.stream().map(c -> {
            try { return c.getEncoded(); } catch (Exception e) { throw new IllegalStateException(e); }
        }).toList();
    }

    long boardSize(UUID contestId) {
        return jdbc.queryForObject("SELECT count(*) FROM bulletin_board WHERE contest_id = ?", Long.class, contestId);
    }

    long ballotsOf(UUID contestId) {
        return jdbc.queryForObject("SELECT count(*) FROM signed_ballots WHERE contest_id = ?", Long.class, contestId);
    }
}
