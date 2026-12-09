package io.github.salmankareem1.redelivery.documents;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentRepository extends JpaRepository<Document, Long> {

    List<Document> findByAssetIdOrderByUploadedAtDesc(Long assetId);

    /** Earlier uploads of the same file content (duplicate detection). */
    List<Document> findBySha256(String sha256);

    List<Document> findByReadingStatus(ReadingStatus readingStatus);
}
