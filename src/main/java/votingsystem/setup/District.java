package votingsystem.setup;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A municipality or region with its own races. Maps the {@code districts} table. */
@Entity
@Table(name = "districts")
public class District {

    @Id
    private String id;                            // short code, e.g. "SOF"

    @Column(nullable = false, unique = true)
    private String name;

    @Column(nullable = false)
    private String kind;                          // MUNICIPALITY, REGION, ...

    @Column(name = "parent_id")
    private String parentId;                      // the region a municipality belongs to

    protected District() { }

    public District(String id, String name, String kind) {
        this.id = id;
        this.name = name;
        this.kind = kind;
    }

    public String getId() { return id; }
    public String getName() { return name; }
    public String getKind() { return kind; }
    public String getParentId() { return parentId; }

    public void moveUnder(String parentId) { this.parentId = parentId; }

    public void rename(String name) { this.name = name; }
}
