package votingsystem.board;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/**
 * The append-only, hash-chained bulletin board, one chain per contest.
 */
@Service
public class BoardService {

    private final JdbcTemplate jdbc;

    public BoardService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Entry(UUID contestId, long seq, String receiptHash, String prevHash, String entryHash) { }

    public static class DuplicateCiphertext extends RuntimeException {
        public DuplicateCiphertext() { super("This exact ciphertext is already on the board"); }
    }

    /**
     * Appends one ciphertext. Must run inside the caller's transaction
     * (MANDATORY), so the board entry and the signed ballot commit together
     * or not at all.
     *
     * <p>{@code SELECT ... FOR UPDATE} locks this contest's head row until the
     * transaction ends: parallel casts in the same contest queue up here, so
     * no two entries get the same seq or the same prev_hash. Other contests
     * have their own head row and aren't blocked.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Entry append(UUID contestId, byte[] ciphertext) {
        record Head(long seq, String hash) { }
        Head head = jdbc.queryForObject(
            "SELECT seq, hash FROM board_heads WHERE contest_id = ? FOR UPDATE",
            (rs, n) -> new Head(rs.getLong(1), rs.getString(2)), contestId);

        long seq = head.seq() + 1;
        String receipt = BoardHash.receipt(ciphertext);
        String entry = BoardHash.entry(head.hash(), seq, receipt);
        try {
            jdbc.update("""
                INSERT INTO bulletin_board (contest_id, seq, ciphertext, receipt_hash, prev_hash, entry_hash)
                VALUES (?, ?, ?, ?, ?, ?)""", contestId, seq, ciphertext, receipt, head.hash(), entry);
        } catch (DuplicateKeyException e) {
            throw new DuplicateCiphertext();
        }
        jdbc.update("UPDATE board_heads SET seq = ?, hash = ? WHERE contest_id = ?", seq, entry, contestId);
        return new Entry(contestId, seq, receipt, head.hash(), entry);
    }

    /** All entries of a contest in order, without paging. */
    public List<Entry> entries(UUID contestId) {
        return jdbc.query("""
            SELECT seq, receipt_hash, prev_hash, entry_hash FROM bulletin_board
            WHERE contest_id = ? ORDER BY seq""",
            (rs, n) -> new Entry(contestId, rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4)),
            contestId);
    }

    /**
     * Recomputes the whole chain from the contest's genesis hash, including
     * each receipt from the stored ciphertext. Returns the first broken seq,
     * or -1 if the chain is intact and matches the head.
     */
    public long firstBrokenSeq(UUID contestId) {
        String prev = jdbc.queryForObject("SELECT genesis_hash FROM contests WHERE id = ?", String.class, contestId);
        record Row(long seq, byte[] ct, String receipt, String prevHash, String entryHash) { }
        List<Row> rows = jdbc.query("""
            SELECT seq, ciphertext, receipt_hash, prev_hash, entry_hash FROM bulletin_board
            WHERE contest_id = ? ORDER BY seq""",
            (rs, n) -> new Row(rs.getLong(1), rs.getBytes(2), rs.getString(3), rs.getString(4), rs.getString(5)),
            contestId);
        long expectedSeq = 1;
        for (Row r : rows) {
            if (r.seq() != expectedSeq
                || !r.prevHash().equals(prev)
                || !r.receipt().equals(BoardHash.receipt(r.ct()))
                || !r.entryHash().equals(BoardHash.entry(prev, r.seq(), r.receipt()))) {
                return r.seq();
            }
            prev = r.entryHash();
            expectedSeq++;
        }
        String headHash = jdbc.queryForObject("SELECT hash FROM board_heads WHERE contest_id = ?", String.class, contestId);
        return prev.equals(headHash) ? -1 : expectedSeq;
    }
}
