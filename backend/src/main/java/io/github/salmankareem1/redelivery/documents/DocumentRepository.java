package io.github.salmankareem1.redelivery.documents;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DocumentRepository extends JpaRepository<Document, Long> {

    List<Document> findByAssetIdOrderByUploadedAtDesc(Long assetId);

    /** Earlier uploads of the same file content (duplicate detection). */
    List<Document> findBySha256(String sha256);

    List<Document> findByReadingStatus(ReadingStatus readingStatus);

    /** Locks the row, so two requests can't start reading the same document at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Document d where d.id = :id")
    Optional<Document> findByIdForUpdate(@Param("id") Long id);
}
