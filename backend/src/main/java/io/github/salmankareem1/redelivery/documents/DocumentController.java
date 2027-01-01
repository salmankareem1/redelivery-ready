package io.github.salmankareem1.redelivery.documents;

import io.github.salmankareem1.redelivery.documents.reading.DocumentReadingService;
import io.github.salmankareem1.redelivery.documents.reading.ExtractionView;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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
 * that is never left to the AI. Reading a document is a separate, explicit request.
 */
@RestController
public class DocumentController {

    private final DocumentService service;
    private final DocumentReadingService reading;

    public DocumentController(DocumentService service, DocumentReadingService reading) {
        this.service = service;
        this.reading = reading;
    }

    /** Starts reading the document with AI in the background (202). Poll the document for READ or FAILED. */
    @PostMapping("/api/documents/{id}/read")
    public ResponseEntity<DocumentView> read(@PathVariable Long id) {
        return ResponseEntity.accepted().body(reading.start(id));
    }

    @GetMapping("/api/documents/{id}/extractions")
    public List<ExtractionView> extractions(@PathVariable Long id) {
        return reading.extractionsOf(id);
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

    /**
     * The original file, shown inline. The content type was decided from the file's own bytes at upload (PDF, JPEG
     * or PNG only), and the browser is told not to guess another one.
     */
    @GetMapping("/api/documents/{id}/file")
    public ResponseEntity<byte[]> file(@PathVariable Long id) {
        DocumentService.StoredDocument f = service.file(id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .header("X-Content-Type-Options", "nosniff")
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(f.fileName(), StandardCharsets.UTF_8).build().toString())
                .body(f.bytes());
    }

    @GetMapping("/api/documents/{id}")
    public DocumentView get(@PathVariable Long id) {
        return service.get(id);
    }
}
