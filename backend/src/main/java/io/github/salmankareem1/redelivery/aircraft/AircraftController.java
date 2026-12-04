package io.github.salmankareem1.redelivery.aircraft;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/aircraft")
public class AircraftController {

    private final AircraftRepository repository;

    public AircraftController(AircraftRepository repository) {
        this.repository = repository;
    }

    /** Portfolio list, soonest redelivery first. */
    @GetMapping
    public List<Aircraft> list() {
        return repository.findAllByOrderByScheduledRedeliveryDateAsc();
    }
}
