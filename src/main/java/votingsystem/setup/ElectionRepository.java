package votingsystem.setup;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Spring Data generates the implementation (save, findById, findAll, delete, ...) at startup. */
public interface ElectionRepository extends JpaRepository<Election, UUID> { }
