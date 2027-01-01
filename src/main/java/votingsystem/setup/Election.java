package votingsystem.setup;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * One election day. Maps the {@code elections} table.
 *
 * <p>{@code status} is read-only for JPA ({@code updatable = false}): lifecycle
 * changes (open, close, freeze) are guarded SQL statements in the voting code,
 * so an accidental {@code setStatus} on a loaded entity can never reach the
 * database. The key fields are also fixed once written.
 */
@Entity
@Table(name = "elections")
public class Election {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private ElectionKind kind = ElectionKind.LOCAL;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)            // PostgreSQL enum type, not text
    @Column(nullable = false, updatable = false, columnDefinition = "election_status")
    private ElectionStatus status = ElectionStatus.SETUP;

    @Column(name = "opens_at", nullable = false)
    private Instant opensAt;

    @Column(name = "closes_at", nullable = false)
    private Instant closesAt;

    @JdbcTypeCode(SqlTypes.JSON)                  // JSONB column holding {p, q, g}
    @Column(name = "group_params", nullable = false, updatable = false)
    private String groupParams;

    @Column(name = "public_key", nullable = false, updatable = false)
    private String publicKey;

    @Column(name = "key_fingerprint", nullable = false, updatable = false, columnDefinition = "sha256_hex")
    private String keyFingerprint;

    @Column(name = "created_at", insertable = false, updatable = false)
    private Instant createdAt;                    // filled by the DB default

    protected Election() { }                      // for JPA

    public Election(String name, Instant opensAt, Instant closesAt,
                    String groupParams, String publicKey, String keyFingerprint) {
        this.id = UUID.randomUUID();
        this.name = name;
        this.opensAt = opensAt;
        this.closesAt = closesAt;
        this.groupParams = groupParams;
        this.publicKey = publicKey;
        this.keyFingerprint = keyFingerprint;
    }

    public UUID getId() { return id; }
    public ElectionKind getKind() { return kind; }

    /** Sets the type; only used right after construction, before saving. */
    Election withKind(ElectionKind kind) { this.kind = kind; return this; }
    public String getName() { return name; }
    public ElectionStatus getStatus() { return status; }
    public Instant getOpensAt() { return opensAt; }
    public Instant getClosesAt() { return closesAt; }
    public String getGroupParams() { return groupParams; }
    public String getPublicKey() { return publicKey; }
    public String getKeyFingerprint() { return keyFingerprint; }
    public Instant getCreatedAt() { return createdAt; }

    public void rename(String name) { this.name = name; }

    public void reschedule(Instant opensAt, Instant closesAt) {
        if (!closesAt.isAfter(opensAt)) throw new IllegalArgumentException("closes_at must be after opens_at");
        this.opensAt = opensAt;
        this.closesAt = closesAt;
    }
}
