package votingsystem.voting;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import votingsystem.PostgresTestBase;
import votingsystem.auth.LoginPayload;
import votingsystem.auth.LoginService;
import votingsystem.auth.VoterSession;
import votingsystem.board.BoardHash;
import votingsystem.board.BoardService;
import votingsystem.identity.SignedChallenge;
import votingsystem.identity.VoterKeyService;
import votingsystem.mockeid.MockEidProvider;
import votingsystem.setup.ElectionSetupService;
import votingsystem.setup.ElectionWindow;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Ballot style, prepare/cast, and the attacks the cast transaction must stop. */
class CastServiceTest extends PostgresTestBase {

    @Autowired ElectionSetupService setup;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockEidProvider eid;
    @Autowired LoginService login;
    @Autowired CastService casting;
    @Autowired BallotService ballots;
    @Autowired BoardService board;
    @Autowired VoterKeyService keys;

    VotingFixture f;
    String egn;
    VoterSession session;

    @BeforeEach
    void setUp() {
        f = new VotingFixture(setup, jdbc, eid, login, casting);
        egn = f.newVoter(f.sofia);
        session = f.logIn(egn);
    }

    // ------------------------------------------------------------ ballot style

    @Test
    void ballotShowsOnlyMyDistrictsContests() {
        BallotService.Ballot b = ballots.ballotFor(session);
        assertThat(b.districtId()).isEqualTo(f.sofia);
        BallotService.ElectionBallot mine = b.elections().stream()
            .filter(e -> e.electionId().equals(f.election)).findFirst().orElseThrow();
        assertThat(mine.contests()).extracting(BallotService.ContestView::id)
            .containsExactlyInAnyOrder(f.sofiaMayor.getId(), f.sofiaCouncil.getId());
        assertThat(mine.contests().get(0).candidates()).extracting(BallotService.CandidateView::code)
            .containsExactly((short) 1, (short) 2);
        assertThat(mine.publicKey()).isNotBlank();
    }

    @Test
    void anotherDistrictsContestCanNeitherBePreparedNorCast() {
        byte[] ct = VotingFixture.fakeCiphertext();
        assertThatThrownBy(() -> casting.prepare(session, f.plovdivMayor.getId(), BoardHash.receipt(ct)))
            .isInstanceOf(VotingExceptions.NotYourContest.class);
        assertThatThrownBy(() -> casting.cast(session, f.plovdivMayor.getId(), "qes", ct, "x".repeat(43),
                f.sign(egn, "anything")))
            .isInstanceOf(VotingExceptions.NotYourContest.class);
        assertThat(f.boardSize(f.plovdivMayor.getId())).isZero();
    }

    // ----------------------------------------------------------------- casting

    @Test
    void castingStoresBoardEntryAndSignedEnvelopeTogether() {
        byte[] ct = VotingFixture.fakeCiphertext();
        CastService.Receipt r = f.vote(session, egn, f.sofiaMayor.getId(), ct);

        assertThat(r.seq()).isEqualTo(1);
        assertThat(r.receiptHash()).isEqualTo(BoardHash.receipt(ct));
        assertThat(f.boardSize(f.sofiaMayor.getId())).isEqualTo(1);
        assertThat(board.firstBrokenSeq(f.sofiaMayor.getId())).isEqualTo(-1);

        var row = jdbc.queryForMap("SELECT voter_key, board_seq, signature FROM signed_ballots WHERE contest_id = ?",
            f.sofiaMayor.getId());
        assertThat(row.get("voter_key")).isEqualTo(keys.voterKey(egn));
        assertThat(row.get("board_seq")).isEqualTo(1L);
        // The stored envelope can be decoded and still carries the certificate for auditors.
        assertThat(SignatureContainer.decode((byte[]) row.get("signature")).certificateChain()).hasSize(1);
        // The public board row has no voter reference at all.
        assertThat(jdbc.queryForMap("SELECT * FROM bulletin_board WHERE contest_id = ?", f.sofiaMayor.getId()))
            .doesNotContainKey("voter_key");
    }

    @Test
    void votingTwiceInOneContestIsRefusedAndLeavesNoTrace() {
        f.vote(session, egn, f.sofiaMayor.getId(), VotingFixture.fakeCiphertext());
        assertThatThrownBy(() -> f.vote(session, egn, f.sofiaMayor.getId(), VotingFixture.fakeCiphertext()))
            .isInstanceOf(VotingExceptions.AlreadyVoted.class);
        assertThat(f.boardSize(f.sofiaMayor.getId())).isEqualTo(1);
    }

    @Test
    void aSecondLoginFromAnotherDeviceCantVoteAgain() {
        f.vote(session, egn, f.sofiaMayor.getId(), VotingFixture.fakeCiphertext());
        VoterSession phone = f.logIn(egn);                            // same person, new session
        assertThatThrownBy(() -> f.vote(phone, egn, f.sofiaMayor.getId(), VotingFixture.fakeCiphertext()))
            .isInstanceOf(VotingExceptions.AlreadyVoted.class);
    }

    @Test
    void theAlreadyVotedCheckIsTheDatabaseConstraintNotJustThePrecheck() {
        // Bypass prepare's friendly check: prepare first, then let another cast land, then cast.
        byte[] ct1 = VotingFixture.fakeCiphertext();
        byte[] ct2 = VotingFixture.fakeCiphertext();
        CastService.Prepared p1 = casting.prepare(session, f.sofiaMayor.getId(), BoardHash.receipt(ct1));
        CastService.Prepared p2 = casting.prepare(session, f.sofiaMayor.getId(), BoardHash.receipt(ct2));
        casting.cast(session, f.sofiaMayor.getId(), "qes", ct1, p1.nonce(), f.sign(egn, p1.payload()));
        assertThatThrownBy(() ->
                casting.cast(session, f.sofiaMayor.getId(), "qes", ct2, p2.nonce(), f.sign(egn, p2.payload())))
            .isInstanceOf(VotingExceptions.AlreadyVoted.class);
        assertThat(f.boardSize(f.sofiaMayor.getId())).isEqualTo(1);
    }

    @Test
    void oneVoteInEachOfMyContestsIsFine() {
        f.vote(session, egn, f.sofiaMayor.getId(), VotingFixture.fakeCiphertext());
        f.vote(session, egn, f.sofiaCouncil.getId(), VotingFixture.fakeCiphertext());
        assertThat(casting.status(session)).allMatch(CastService.ContestStatus::voted);
    }

    @Test
    void statusShowsOnlyMyOwnState() {
        String other = f.newVoter(f.sofia);
        f.vote(f.logIn(other), other, f.sofiaMayor.getId(), VotingFixture.fakeCiphertext());
        assertThat(casting.status(session)).noneMatch(CastService.ContestStatus::voted);
    }

    // ---------------------------------------------------------------- attacks

    @Test
    void changingTheCiphertextAfterSigningIsRejected() {
        byte[] ct = VotingFixture.fakeCiphertext();
        CastService.Prepared p = casting.prepare(session, f.sofiaMayor.getId(), BoardHash.receipt(ct));
        SignedChallenge sig = f.sign(egn, p.payload());
        byte[] tampered = ct.clone();
        tampered[0] ^= 1;
        assertThatThrownBy(() -> casting.cast(session, f.sofiaMayor.getId(), "qes", tampered, p.nonce(), sig))
            .isInstanceOf(VotingExceptions.BallotRejected.class);
        assertThat(f.boardSize(f.sofiaMayor.getId())).isZero();
    }

    @Test
    void someoneElseSigningMyBallotIsRejected() {
        String other = f.newVoter(f.sofia);
        byte[] ct = VotingFixture.fakeCiphertext();
        CastService.Prepared p = casting.prepare(session, f.sofiaMayor.getId(), BoardHash.receipt(ct));
        SignedChallenge byOther = f.sign(other, p.payload());       // valid signature, wrong person
        assertThatThrownBy(() -> casting.cast(session, f.sofiaMayor.getId(), "qes", ct, p.nonce(), byOther))
            .isInstanceOf(VotingExceptions.BallotRejected.class)
            .hasMessageContaining("not the logged-in voter");
    }

    @Test
    void aLoginSignatureCannotBeUsedAsABallotSignature() {
        String loginNonce = login.challenge().nonce();
        SignedChallenge loginSig = f.sign(egn, LoginPayload.voterText(loginNonce));
        byte[] ct = VotingFixture.fakeCiphertext();
        CastService.Prepared p = casting.prepare(session, f.sofiaMayor.getId(), BoardHash.receipt(ct));
        assertThatThrownBy(() -> casting.cast(session, f.sofiaMayor.getId(), "qes", ct, p.nonce(), loginSig))
            .isInstanceOf(VotingExceptions.BallotRejected.class);
    }

    @Test
    void aCastNonceWorksOnlyOnceAndOnlyForItsSession() {
        byte[] ct = VotingFixture.fakeCiphertext();
        CastService.Prepared p = casting.prepare(session, f.sofiaMayor.getId(), BoardHash.receipt(ct));
        SignedChallenge sig = f.sign(egn, p.payload());

        VoterSession other = f.logIn(egn);                           // a different session of the same voter
        assertThatThrownBy(() -> casting.cast(other, f.sofiaMayor.getId(), "qes", ct, p.nonce(), sig))
            .isInstanceOf(VotingExceptions.BallotRejected.class);

        casting.cast(session, f.sofiaMayor.getId(), "qes", ct, p.nonce(), sig);
        assertThatThrownBy(() -> casting.cast(session, f.sofiaMayor.getId(), "qes", ct, p.nonce(), sig))
            .isInstanceOfAny(VotingExceptions.BallotRejected.class, VotingExceptions.AlreadyVoted.class);
    }

    @Test
    void aBallotSignedForOneContestCantBeCastInAnother() {
        byte[] ct = VotingFixture.fakeCiphertext();
        CastService.Prepared p = casting.prepare(session, f.sofiaMayor.getId(), BoardHash.receipt(ct));
        SignedChallenge sig = f.sign(egn, p.payload());
        assertThatThrownBy(() -> casting.cast(session, f.sofiaCouncil.getId(), "qes", ct, p.nonce(), sig))
            .isInstanceOf(VotingExceptions.BallotRejected.class);
    }

    @Test
    void aRevokedCardCantCastEvenWithAValidSession() {
        byte[] ct = VotingFixture.fakeCiphertext();
        CastService.Prepared p = casting.prepare(session, f.sofiaMayor.getId(), BoardHash.receipt(ct));
        SignedChallenge sig = f.sign(egn, p.payload());
        eid.revoke(egn);
        assertThatThrownBy(() -> casting.cast(session, f.sofiaMayor.getId(), "qes", ct, p.nonce(), sig))
            .isInstanceOf(VotingExceptions.BallotRejected.class);
    }

    @Test
    void movingDistrictAfterLoginBlocksTheCast() {
        jdbc.update("UPDATE citizens SET district_id = ? WHERE national_id = ?", f.plovdiv, egn);
        assertThatThrownBy(() -> f.vote(session, egn, f.sofiaMayor.getId(), VotingFixture.fakeCiphertext()))
            .isInstanceOf(VotingExceptions.RegisterChanged.class);
    }

    @Test
    void noCastingAfterTheElectionCloses() {
        byte[] ct = VotingFixture.fakeCiphertext();
        CastService.Prepared p = casting.prepare(session, f.sofiaMayor.getId(), BoardHash.receipt(ct));
        SignedChallenge sig = f.sign(egn, p.payload());
        jdbc.update("UPDATE elections SET status = 'CLOSED' WHERE id = ?", f.election);
        assertThatThrownBy(() -> casting.cast(session, f.sofiaMayor.getId(), "qes", ct, p.nonce(), sig))
            .isInstanceOf(ElectionWindow.NotOpen.class);
    }

    @Test
    void emptyOrHugeCiphertextIsRejected() {
        assertThatThrownBy(() -> casting.cast(session, f.sofiaMayor.getId(), "qes", new byte[0], "n", null))
            .isInstanceOf(VotingExceptions.BallotRejected.class);
        assertThatThrownBy(() -> casting.cast(session, f.sofiaMayor.getId(), "qes",
                new byte[CastService.MAX_CIPHERTEXT_BYTES + 1], "n", null))
            .isInstanceOf(VotingExceptions.BallotRejected.class);
        assertThatThrownBy(() -> casting.prepare(session, f.sofiaMayor.getId(), "not-a-hash"))
            .isInstanceOf(VotingExceptions.BallotRejected.class);
    }

    // -------------------------------------------------------------- concurrency

    @Test
    void twentyParallelCastsByOneVoterStoreExactlyOneBallot() throws Exception {
        // Prepare and sign 20 different ballots first, then fire all casts at the same instant.
        record Ready(byte[] ct, String nonce, SignedChallenge sig) { }
        List<Ready> ready = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            byte[] ct = VotingFixture.fakeCiphertext();
            CastService.Prepared p = casting.prepare(session, f.sofiaMayor.getId(), BoardHash.receipt(ct));
            ready.add(new Ready(ct, p.nonce(), f.sign(egn, p.payload())));
        }

        List<Object> outcomes = runAtOnce(ready.stream().<Callable<Object>>map(r -> () ->
            casting.cast(session, f.sofiaMayor.getId(), "qes", r.ct(), r.nonce(), r.sig())).toList());

        assertThat(outcomes).filteredOn(o -> o instanceof CastService.Receipt).hasSize(1);
        assertThat(outcomes).filteredOn(o -> o instanceof VotingExceptions.AlreadyVoted).hasSize(19);
        assertThat(f.ballotsOf(f.sofiaMayor.getId())).isEqualTo(1);
        assertThat(f.boardSize(f.sofiaMayor.getId())).isEqualTo(1);
        assertThat(board.firstBrokenSeq(f.sofiaMayor.getId())).isEqualTo(-1);
    }

    @Test
    void twentyVotersCastingAtOnceGetAGaplessIntactChain() throws Exception {
        record Ready(VoterSession s, byte[] ct, String nonce, SignedChallenge sig) { }
        List<Ready> ready = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            String voter = f.newVoter(f.sofia);
            VoterSession s = f.logIn(voter);
            byte[] ct = VotingFixture.fakeCiphertext();
            CastService.Prepared p = casting.prepare(s, f.sofiaCouncil.getId(), BoardHash.receipt(ct));
            ready.add(new Ready(s, ct, p.nonce(), f.sign(voter, p.payload())));
        }

        List<Object> outcomes = runAtOnce(ready.stream().<Callable<Object>>map(r -> () ->
            casting.cast(r.s(), f.sofiaCouncil.getId(), "qes", r.ct(), r.nonce(), r.sig())).toList());

        assertThat(outcomes).allMatch(o -> o instanceof CastService.Receipt);
        assertThat(outcomes).extracting(o -> ((CastService.Receipt) o).seq())
            .containsExactlyInAnyOrderElementsOf(java.util.stream.LongStream.rangeClosed(1, 20).boxed().toList());
        assertThat(board.firstBrokenSeq(f.sofiaCouncil.getId())).isEqualTo(-1);
    }

    /** Starts all tasks together; returns each result or the exception it threw. */
    static List<Object> runAtOnce(List<Callable<Object>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (Callable<Object> t : tasks) {
                futures.add(pool.submit(() -> {
                    start.await();
                    try { return t.call(); } catch (Exception e) { return e; }
                }));
            }
            start.countDown();
            List<Object> out = new ArrayList<>();
            for (Future<Object> fu : futures) out.add(fu.get());
            return out;
        } finally {
            pool.shutdownNow();
        }
    }

    // ------------------------------------------------------------ tamper check

    @Test
    void chainVerificationDetectsAnEditedEntry() {
        f.vote(session, egn, f.sofiaMayor.getId(), VotingFixture.fakeCiphertext());
        String other = f.newVoter(f.sofia);
        f.vote(f.logIn(other), other, f.sofiaMayor.getId(), VotingFixture.fakeCiphertext());

        // A database superuser can disable the append-only trigger; the chain still exposes it.
        jdbc.execute("ALTER TABLE bulletin_board DISABLE TRIGGER bulletin_board_no_update");
        try {
            jdbc.update("UPDATE bulletin_board SET ciphertext = ? WHERE contest_id = ? AND seq = 1",
                VotingFixture.fakeCiphertext(), f.sofiaMayor.getId());
        } finally {
            jdbc.execute("ALTER TABLE bulletin_board ENABLE TRIGGER bulletin_board_no_update");
        }
        assertThat(board.firstBrokenSeq(f.sofiaMayor.getId())).isEqualTo(1);
    }

    @Test
    void sessionsOfDifferentElectionsDontMix() {
        UUID otherContest = UUID.randomUUID();
        assertThatThrownBy(() -> ballots.requireOnBallot(session, otherContest))
            .isInstanceOf(VotingExceptions.NotYourContest.class);
    }
}
