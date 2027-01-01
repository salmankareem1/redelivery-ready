package io.github.salmankareem1.redelivery.analytics;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The portfolio, most urgent aircraft first. */
@RestController
public class RiskController {

    private final RiskService service;

    public RiskController(RiskService service) {
        this.service = service;
    }

    @GetMapping("/api/portfolio/risk")
    public List<AircraftRisk> portfolio() {
        return service.portfolio();
    }
}
