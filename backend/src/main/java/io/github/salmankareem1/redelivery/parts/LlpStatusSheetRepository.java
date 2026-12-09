package io.github.salmankareem1.redelivery.parts;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LlpStatusSheetRepository extends JpaRepository<LlpStatusSheet, Long> {

    /** The latest sheet of a kind for an asset, e.g. the last accepted status to compare against. */
    Optional<LlpStatusSheet> findFirstByAssetIdAndSheetKindOrderByAsOfDateDesc(Long assetId, SheetKind sheetKind);

    List<LlpStatusSheet> findByAssetIdOrderByAsOfDateAsc(Long assetId);
}
