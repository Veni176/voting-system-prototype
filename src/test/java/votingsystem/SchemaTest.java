package votingsystem;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Checks that the database itself enforces the rules the design relies on,
 * independently of any Java code. Each test builds its own election and
 * contest with fresh ids, because append-only tables can't be cleaned up.
 */
class SchemaTest extends PostgresTestBase {

    @Autowired JdbcTemplate db;

    UUID election;
    UUID contest;
    String district;

    @BeforeEach
    void freshElection() {
        election = UUID.randomUUID();
        contest = UUID.randomUUID();
        district = "D" + UUID.randomUUID().toString().substring(0, 8);

        db.update("""
            INSERT INTO elections (id, name, opens_at, closes_at, group_params, public_key, key_fingerprint)
            VALUES (?, 'Test', now(), now() + interval '1 day', '{}'::jsonb, 'pk', ?)""",
            election, sha("pk"));
        db.update("INSERT INTO districts (id, name, kind) VALUES (?, ?, 'MUNICIPALITY')", district, district);
        db.update("""
            INSERT INTO contests (id, election_id, district_id, name, kind, genesis_hash)
            VALUES (?, ?, ?, 'Mayor', 'MAYOR', ?)""", contest, election, district, sha("genesis"));
        db.update("INSERT INTO candidates (contest_id, code, label) VALUES (?, 1, 'Alice'), (?, 2, 'Bob')",
            contest, contest);
    }

    // ---------------------------------------------------------------- helpers

    static String sha(String s) {
        try {
            return HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) { throw new IllegalStateException(e); }
    }

    void boardEntry(long seq) {
        String receipt = sha("ct" + seq + contest);
        db.update("""
            INSERT INTO bulletin_board (contest_id, seq, ciphertext, receipt_hash, prev_hash, entry_hash)
            VALUES (?, ?, ?, ?, ?, ?)""",
            contest, seq, ("ct" + seq).getBytes(), receipt, sha("prev" + seq), sha("entry" + seq));
    }

    void signedBallot(String voterKey, long seq) {
        db.update("""
            INSERT INTO signed_ballots (contest_id, voter_key, board_seq, signature, signer_cert_hash)
            VALUES (?, ?, ?, ?, ?)""", contest, voterKey, seq, new byte[]{1}, sha("cert"));
    }

    // ------------------------------------------------------------------ tests

    @Test
    void sameVoterCannotVoteTwiceInOneContest() {
        boardEntry(1);
        boardEntry(2);
        signedBallot(sha("voter-1"), 1);

        assertThatThrownBy(() -> signedBallot(sha("voter-1"), 2))
            .isInstanceOf(DuplicateKeyException.class)
            .hasMessageContaining("one_vote_per_voter");
    }

    @Test
    void sameVoterMayVoteOnceInEachContest() {
        UUID council = UUID.randomUUID();
        db.update("""
            INSERT INTO contests (id, election_id, district_id, name, kind, genesis_hash)
            VALUES (?, ?, ?, 'Council', 'COUNCIL', ?)""", council, election, district, sha("g2"));
        db.update("""
            INSERT INTO bulletin_board (contest_id, seq, ciphertext, receipt_hash, prev_hash, entry_hash)
            VALUES (?, 1, ?, ?, ?, ?)""", council, "x".getBytes(), sha("x"), sha("p"), sha("e"));
        boardEntry(1);

        signedBallot(sha("voter-1"), 1);
        db.update("""
            INSERT INTO signed_ballots (contest_id, voter_key, board_seq, signature, signer_cert_hash)
            VALUES (?, ?, 1, ?, ?)""", council, sha("voter-1"), new byte[]{1}, sha("cert"));

        assertThat(db.queryForObject(
            "SELECT count(*) FROM signed_ballots WHERE voter_key = ? AND contest_id IN (?, ?)",
            Long.class, sha("voter-1"), contest, council))
            .isEqualTo(2);
    }

    @Test
    void twoVotersCannotShareOneBoardEntry() {
        boardEntry(1);
        signedBallot(sha("voter-1"), 1);
        assertThatThrownBy(() -> signedBallot(sha("voter-2"), 1))
            .hasMessageContaining("one_signature_per_entry");
    }

    @Test
    void signedBallotMustPointAtAnExistingBoardEntry() {
        assertThatThrownBy(() -> signedBallot(sha("voter-1"), 99))
            .isInstanceOf(DataAccessException.class)
            .hasMessageContaining("foreign key");
    }

    @Test
    void boardIsAppendOnly() {
        boardEntry(1);
        assertThatThrownBy(() -> db.update(
                "UPDATE bulletin_board SET ciphertext = 'evil' WHERE contest_id = ?", contest))
            .hasMessageContaining("append-only");
        assertThatThrownBy(() -> db.update("DELETE FROM bulletin_board WHERE contest_id = ?", contest))
            .hasMessageContaining("append-only");
        assertThatThrownBy(() -> db.update("TRUNCATE bulletin_board CASCADE"))
            .hasMessageContaining("append-only");
    }

    @Test
    void malformedHashIsRejected() {
        assertThatThrownBy(() -> db.update("""
                INSERT INTO bulletin_board (contest_id, seq, ciphertext, receipt_hash, prev_hash, entry_hash)
                VALUES (?, 1, 'x', 'NOT-A-HASH', ?, ?)""", contest, sha("p"), sha("e")))
            .hasMessageContaining("sha256_hex");
    }

    @Test
    void nonceShapeIsEnforcedAndNonceIsSingleUse() {
        String nonce = "A".repeat(43);
        // A LOGIN nonce must not carry a ciphertext hash.
        assertThatThrownBy(() -> db.update("""
                INSERT INTO nonces (nonce, purpose, ciphertext_hash, expires_at)
                VALUES (?, 'LOGIN', ?, now() + interval '5 min')""", nonce, sha("c")))
            .hasMessageContaining("purpose_shape");

        db.update("INSERT INTO nonces (nonce, purpose, expires_at) VALUES (?, 'LOGIN', now() + interval '5 min')",
            nonce);
        String consume = "UPDATE nonces SET used_at = now() WHERE nonce = ? AND used_at IS NULL AND expires_at > now()";
        assertThat(db.update(consume, nonce)).isEqualTo(1);   // first use works
        assertThat(db.update(consume, nonce)).isEqualTo(0);   // replay updates nothing
    }

    @Test
    void freezeMustSetBothColumnsTogether() {
        assertThatThrownBy(() -> db.update("UPDATE contests SET frozen_at = now() WHERE id = ?", contest))
            .hasMessageContaining("freeze_is_atomic");
    }

    @Test
    void tallyCountsOnlyValidLinesAndShowsZeroes() {
        db.update("""
            INSERT INTO register (contest_id, pos, tracker, candidate_code, status) VALUES
              (?, 0, 't1', 1, 'VALID'),
              (?, 1, 't2', 1, 'VALID'),
              (?, 2, 't3', 1, 'DUPLICATE_TRACKER'),
              (?, 3, 't4', 7, 'INVALID_CANDIDATE')""", contest, contest, contest, contest);

        var rows = db.queryForList(
            "SELECT label, votes FROM tally WHERE contest_id = ? ORDER BY candidate_code", contest);
        assertThat(rows).extracting(r -> r.get("label") + "=" + r.get("votes"))
            .containsExactly("Alice=2", "Bob=0");
    }

    @Test
    void excludedBallotsDropOutOfTheMixInput() {
        boardEntry(1);
        boardEntry(2);
        signedBallot(sha("voter-1"), 1);
        signedBallot(sha("voter-2"), 2);
        db.update("UPDATE signed_ballots SET status = 'EXCLUDED_IN_PERSON' WHERE contest_id = ? AND voter_key = ?",
            contest, sha("voter-2"));

        var mixInput = db.queryForList("""
            SELECT b.seq FROM bulletin_board b
            JOIN signed_ballots s ON s.contest_id = b.contest_id AND s.board_seq = b.seq
            WHERE b.contest_id = ? AND s.status = 'ACCEPTED' ORDER BY b.seq""", Long.class, contest);
        assertThat(mixInput).containsExactly(1L);
    }
}
