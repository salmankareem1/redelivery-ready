package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/** Runs the rules on every asset fitted to an aircraft. Safe to repeat: known findings are not saved again. */
@RestController
public class RulesController {

    private final AircraftRepository aircraft;
    private final AssetRepository assets;
    private final RulesEngine engine;

    public RulesController(AircraftRepository aircraft, AssetRepository assets, RulesEngine engine) {
        this.aircraft = aircraft;
        this.assets = assets;
        this.engine = engine;
    }

    /** What one run did, per asset. */
    public record AssetRun(String assetSerialNumber, String position, int created, int alreadyKnown, String note) {
    }

    public record RulesRunResponse(String msn, int created, int alreadyKnown, List<AssetRun> assets) {
    }

    @PostMapping("/api/aircraft/{msn}/rules/run")
    public RulesRunResponse run(@PathVariable String msn) {
        Aircraft a = aircraft.findByMsn(msn)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No aircraft with MSN " + msn));
        List<AssetRun> runs = assets.findByAircraftIdOrderByPositionAsc(a.getId()).stream()
                .map(this::run)
                .toList();
        return new RulesRunResponse(msn,
                runs.stream().mapToInt(AssetRun::created).sum(),
                runs.stream().mapToInt(AssetRun::alreadyKnown).sum(),
                runs);
    }

    private AssetRun run(Asset asset) {
        RunSummary s = engine.run(asset.getId());
        return new AssetRun(asset.getSerialNumber(), asset.getPosition() == null ? null : asset.getPosition().name(),
                s.created(), s.alreadyKnown(), s.note());
    }
}
