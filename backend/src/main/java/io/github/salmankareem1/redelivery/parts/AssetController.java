package io.github.salmankareem1.redelivery.parts;

import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** The assets (engines, APU, landing gear) fitted to an aircraft, so a document can be uploaded to the right one. */
@RestController
public class AssetController {

    public record AssetView(Long id, String assetType, String serialNumber, String model, String position) {
        static AssetView of(Asset a) {
            return new AssetView(a.getId(), a.getAssetType().name(), a.getSerialNumber(), a.getModel(),
                    a.getPosition() == null ? null : a.getPosition().name());
        }
    }

    private final AircraftRepository aircraft;
    private final AssetRepository assets;

    public AssetController(AircraftRepository aircraft, AssetRepository assets) {
        this.aircraft = aircraft;
        this.assets = assets;
    }

    @GetMapping("/api/aircraft/{msn}/assets")
    @Transactional(readOnly = true)
    public List<AssetView> list(@PathVariable String msn) {
        Long aircraftId = aircraft.findByMsn(msn)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No aircraft with MSN " + msn))
                .getId();
        return assets.findByAircraftIdOrderByPositionAsc(aircraftId).stream().map(AssetView::of).toList();
    }
}
