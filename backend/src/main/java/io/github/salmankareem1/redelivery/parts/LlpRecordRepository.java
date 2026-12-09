package io.github.salmankareem1.redelivery.parts;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LlpRecordRepository extends JpaRepository<LlpRecord, Long> {

    /** All LLP lines on one sheet, in the order they were stored. */
    List<LlpRecord> findByStatusSheetIdOrderByIdAsc(Long statusSheetId);

    List<LlpRecord> findByValidationStatus(ValidationStatus validationStatus);
}
