package io.github.salmankareem1.redelivery.parts;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface LlpStatusSheetRepository extends JpaRepository<LlpStatusSheet, Long> {

    /** The latest sheet of a kind for an asset, e.g. the last accepted status to compare against. */
    Optional<LlpStatusSheet> findFirstByAssetIdAndSheetKindOrderByAsOfDateDesc(Long assetId, SheetKind sheetKind);

    /** The latest sheet of a kind in a review state, e.g. the latest ACCEPTED current sheet for the rules engine. */
    Optional<LlpStatusSheet> findFirstByAssetIdAndSheetKindAndReviewStatusOrderByAsOfDateDescIdDesc(
            Long assetId, SheetKind sheetKind, SheetReviewStatus reviewStatus);

    /** Every sheet in a review state, e.g. all those waiting for a person. */
    List<LlpStatusSheet> findByReviewStatusOrderByIdAsc(SheetReviewStatus reviewStatus);

    List<LlpStatusSheet> findByAssetIdOrderByAsOfDateAsc(Long assetId);

    /** The latest sheet read from a document; there is more than one if an earlier reading was rejected. */
    Optional<LlpStatusSheet> findFirstByDocumentIdOrderByIdDesc(Long documentId);

    /** Locks the row until the transaction ends, so two reviewers can't both decide. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from LlpStatusSheet s where s.id = :id")
    Optional<LlpStatusSheet> findByIdForUpdate(@Param("id") Long id);
}
