package io.github.salmankareem1.redelivery.parts;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LlpLimitRepository extends JpaRepository<LlpLimit, Long> {

    List<LlpLimit> findByLlpRecordId(Long llpRecordId);

    /** Limits for many lines in one query (avoids one query per line). */
    List<LlpLimit> findByLlpRecordIdIn(Collection<Long> llpRecordIds);
}
