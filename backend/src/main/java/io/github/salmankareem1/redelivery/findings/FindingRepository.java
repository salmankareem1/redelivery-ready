package io.github.salmankareem1.redelivery.findings;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface FindingRepository extends JpaRepository<Finding, Long> {

    /** Used before saving a new finding, so re-running the rules doesn't duplicate it. */
    boolean existsByFingerprint(String fingerprint);

    List<Finding> findByAircraftIdAndStatusOrderByCreatedAtAsc(Long aircraftId, FindingStatus status);

    List<Finding> findByAircraftIdOrderByCreatedAtAsc(Long aircraftId);

    /**
     * Loads a finding and locks its row until the transaction ends (SELECT ... FOR UPDATE), so two
     * reviewers deciding at the same moment can't both see it OPEN; the second one gets a conflict.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select f from Finding f where f.id = :id")
    Optional<Finding> findByIdForUpdate(@Param("id") Long id);
}
