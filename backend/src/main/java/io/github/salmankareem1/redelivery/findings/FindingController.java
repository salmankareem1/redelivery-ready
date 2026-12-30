package io.github.salmankareem1.redelivery.findings;

import jakarta.validation.Valid;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Read findings and record a human decision on them. There is no endpoint to edit or delete a finding. */
@RestController
public class FindingController {

    private final FindingService service;

    public FindingController(FindingService service) {
        this.service = service;
    }

    /** An aircraft's findings, most severe first. Optional filter: ?status=OPEN|CONFIRMED|DISMISSED */
    @GetMapping("/api/aircraft/{msn}/findings")
    public List<FindingView> list(@PathVariable String msn, @RequestParam(required = false) FindingStatus status) {
        return service.listForAircraft(msn, status);
    }

    @PostMapping("/api/findings/{id}/confirm")
    public FindingView confirm(@PathVariable Long id, @Valid @RequestBody ReviewRequest review) {
        return service.confirm(id, review);
    }

    @PostMapping("/api/findings/{id}/dismiss")
    public FindingView dismiss(@PathVariable Long id, @Valid @RequestBody ReviewRequest review) {
        return service.dismiss(id, review);
    }
}
