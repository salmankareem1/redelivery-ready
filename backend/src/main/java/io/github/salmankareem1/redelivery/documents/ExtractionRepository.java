package io.github.salmankareem1.redelivery.documents;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExtractionRepository extends JpaRepository<Extraction, Long> {

    List<Extraction> findByDocumentIdOrderByStartedAtDesc(Long documentId);

    List<Extraction> findByStatus(ExtractionStatus status);
}
