package votingsystem.setup;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * One race in one district. Maps the {@code contests} table.
 *
 * <p>{@code frozenAt} and {@code mixInputHash} are written only by the freeze
 * step (plain SQL, {@code ElectionLifecycleService}), so JPA can read them but never insert or
 * update them. {@code genesisHash} is the start of this contest's hash chain
 * and can't change after creation.
 */
@Entity
@Table(name = "contests")
public class Contest {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "election_id", nullable = false, updatable = false)
    private Election election;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "district_id", nullable = false, updatable = false)
    private District district;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String kind;                          // MAYOR, COUNCIL, ...

    @Column(name = "genesis_hash", nullable = false, updatable = false, columnDefinition = "sha256_hex")
    private String genesisHash;

    @Column(name = "frozen_at", insertable = false, updatable = false)
    private Instant frozenAt;

    @Column(name = "mix_input_hash", insertable = false, updatable = false, columnDefinition = "sha256_hex")
    private String mixInputHash;

    protected Contest() { }

    public Contest(UUID id, Election election, District district, String name, String kind, String genesisHash) {
        this.id = id;
        this.election = election;
        this.district = district;
        this.name = name;
        this.kind = kind;
        this.genesisHash = genesisHash;
    }

    public UUID getId() { return id; }
    public Election getElection() { return election; }
    public District getDistrict() { return district; }
    public String getName() { return name; }
    public String getKind() { return kind; }
    public String getGenesisHash() { return genesisHash; }
    public Instant getFrozenAt() { return frozenAt; }
    public String getMixInputHash() { return mixInputHash; }

    public void rename(String name) { this.name = name; }
}
