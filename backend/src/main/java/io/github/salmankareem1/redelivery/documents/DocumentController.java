package io.github.salmankareem1.redelivery.documents;

import io.github.salmankareem1.redelivery.parts.SheetKind;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * Upload and list status-sheet documents. The uploader states whether a sheet is CURRENT or LAST_ACCEPTED;
 * that is never left to the AI. Uploaded files are only stored here: reading them is a separate step.
 */
@RestController
public class DocumentController {

    private final DocumentService service;

    public DocumentController(DocumentService service) {
        this.service = service;
    }

    @PostMapping(path = "/api/assets/{assetId}/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<DocumentView> upload(@PathVariable Long assetId, @RequestParam SheetKind sheetKind,
                                               @RequestPart("file") MultipartFile file) throws IOException {
        DocumentView created = service.uploadStatusSheet(assetId, sheetKind, file.getOriginalFilename(),
                file.getBytes());
        return ResponseEntity.created(URI.create("/api/documents/" + created.id())).body(created);
    }

    @GetMapping("/api/assets/{assetId}/documents")
    public List<DocumentView> list(@PathVariable Long assetId) {
        return service.listForAsset(assetId);
    }

    @GetMapping("/api/documents/{id}")
    public DocumentView get(@PathVariable Long id) {
        return service.get(id);
    }
}
