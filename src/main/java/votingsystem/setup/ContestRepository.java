package votingsystem.setup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ContestRepository extends JpaRepository<Contest, UUID> {

    /** The contests a voter from this district may vote in (their "ballot style"). */
    List<Contest> findByElectionIdAndDistrictIdOrderByName(UUID electionId, String districtId);

    List<Contest> findByElectionIdOrderByName(UUID electionId);
}
