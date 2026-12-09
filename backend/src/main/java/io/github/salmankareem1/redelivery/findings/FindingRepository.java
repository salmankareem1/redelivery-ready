package io.github.salmankareem1.redelivery.findings;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FindingRepository extends JpaRepository<Finding, Long> {

    /** Used before saving a new finding, so re-running the rules doesn't duplicate it. */
    boolean existsByFingerprint(String fingerprint);

    List<Finding> findByAircraftIdAndStatusOrderByCreatedAtAsc(Long aircraftId, FindingStatus status);
}
