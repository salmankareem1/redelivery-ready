package io.github.salmankareem1.redelivery.analytics;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** The portfolio and the work waiting on it, most urgent first. */
@RestController
public class RiskController {

    private final RiskService service;
    private final ReviewQueueService reviews;

    public RiskController(RiskService service, ReviewQueueService reviews) {
        this.service = service;
        this.reviews = reviews;
    }

    @GetMapping("/api/portfolio/risk")
    public List<AircraftRisk> portfolio() {
        return service.portfolio();
    }

    @GetMapping("/api/portfolio/reviews")
    public List<ReviewItem> reviews() {
        return reviews.queue();
    }
}
