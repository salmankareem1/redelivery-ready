package io.github.salmankareem1.redelivery.documents.review;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Review a sheet read by AI. There is no endpoint to edit its values. */
@RestController
public class SheetReviewController {

    private final SheetReviewService service;

    public SheetReviewController(SheetReviewService service) {
        this.service = service;
    }

    @GetMapping("/api/documents/{id}/sheet")
    public SheetView sheet(@PathVariable Long id) {
        return service.forDocument(id);
    }

    @PostMapping("/api/sheets/{id}/accept")
    public SheetView accept(@PathVariable Long id, @Valid @RequestBody SheetReviewRequest review) {
        return service.accept(id, review);
    }

    @PostMapping("/api/sheets/{id}/reject")
    public SheetView reject(@PathVariable Long id, @Valid @RequestBody SheetReviewRequest review) {
        return service.reject(id, review);
    }
}
