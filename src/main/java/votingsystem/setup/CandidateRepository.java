package votingsystem.setup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CandidateRepository extends JpaRepository<Candidate, Candidate.Key> {

    /** Spring derives the query from the name: WHERE contest_id = ? ORDER BY code. */
    List<Candidate> findByIdContestIdOrderByIdCode(UUID contestId);
}
