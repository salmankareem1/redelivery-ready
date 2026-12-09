package io.github.salmankareem1.redelivery.parts;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssetRepository extends JpaRepository<Asset, Long> {

    /** Assets fitted to an aircraft, in position order (ENG1, ENG2, ...). */
    List<Asset> findByAircraftIdOrderByPositionAsc(Long aircraftId);

    Optional<Asset> findByAssetTypeAndSerialNumber(AssetType assetType, String serialNumber);
}
