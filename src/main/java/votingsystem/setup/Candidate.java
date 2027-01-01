package votingsystem.setup;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.io.Serializable;
import java.util.UUID;

/**
 * A choice in a contest. Maps the {@code candidates} table, whose primary key
 * is the pair (contest_id, code). {@code code} is the number that is encrypted
 * in the ballot, so it can't be changed once set; only the label can.
 */
@Entity
@Table(name = "candidates")
public class Candidate {

    /** The composite primary key (contest_id, code). */
    @Embeddable
    public record Key(
        @Column(name = "contest_id") UUID contestId,
        @Column(name = "code") short code) implements Serializable { }

    @EmbeddedId
    private Key id;

    @Column(nullable = false)
    private String label;

    protected Candidate() { }

    public Candidate(UUID contestId, short code, String label) {
        if (code <= 0) throw new IllegalArgumentException("candidate code must be positive");
        this.id = new Key(contestId, code);
        this.label = label;
    }

    public Key getId() { return id; }
    public UUID getContestId() { return id.contestId(); }
    public short getCode() { return id.code(); }
    public String getLabel() { return label; }

    public void relabel(String label) { this.label = label; }
}
