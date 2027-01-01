package io.github.salmankareem1.redelivery.documents;

import io.github.salmankareem1.redelivery.documents.DocumentStorage.FileKind;
import io.github.salmankareem1.redelivery.documents.DocumentStorage.StoredFile;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import java.util.List;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Accepts uploaded status sheets: checks the file, stores it, and records it as UPLOADED, ready to be read. */
@Service
public class DocumentService {

    static final int MAX_FILE_NAME = 255;

    private final DocumentRepository documents;
    private final AssetRepository assets;
    private final DocumentStorage storage;
    private final LlpStatusSheetRepository sheets;
    private final long maxBytes;

    public DocumentService(DocumentRepository documents, AssetRepository assets, DocumentStorage storage,
                           LlpStatusSheetRepository sheets,
                           @Value("${redelivery.documents.max-bytes}") long maxBytes) {
        this.documents = documents;
        this.assets = assets;
        this.storage = storage;
        this.sheets = sheets;
        this.maxBytes = maxBytes;
    }

    @Transactional
    public DocumentView uploadStatusSheet(Long assetId, SheetKind sheetKind, String originalFileName, byte[] bytes) {
        Objects.requireNonNull(sheetKind, "sheetKind");
        Asset asset = assets.findById(assetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No asset with id " + assetId));
        if (bytes == null || bytes.length == 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The file is empty");
        }
        if (bytes.length > maxBytes) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE,
                    "The file is larger than the " + maxBytes / (1024 * 1024) + " MB limit");
        }
        FileKind kind = DocumentStorage.detect(bytes).orElseThrow(() -> new ResponseStatusException(
                HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Only PDF, JPEG and PNG files can be read"));

        String sha = DocumentStorage.sha256(bytes);
        List<Document> earlier = documents.findBySha256(sha);
        if (!earlier.isEmpty()) {
            Document first = earlier.get(0);
            throw new ResponseStatusException(HttpStatus.CONFLICT, "This file was already uploaded as document "
                    + first.getId() + " for " + first.getAsset().getSerialNumber());
        }

        StoredFile stored = storage.store(bytes, kind);
        Document document = Document.llpStatusSheet(asset, sheetKind, cleanFileName(originalFileName),
                kind.contentType(), stored.sha256(), stored.storagePath(), stored.sizeBytes());
        return DocumentView.of(documents.save(document));
    }

    @Transactional(readOnly = true)
    public List<DocumentView> listForAsset(Long assetId) {
        if (!assets.existsById(assetId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No asset with id " + assetId);
        }
        return documents.findByAssetIdOrderByUploadedAtDesc(assetId).stream().map(this::view).toList();
    }

    private DocumentView view(Document d) {
        return DocumentView.of(d, sheets.findFirstByDocumentIdOrderByIdDesc(d.getId())
                .map(s -> s.getReviewStatus().name()).orElse(null));
    }

    /** The uploaded file itself, so a reviewer can compare the reading with it. */
    public record StoredDocument(byte[] bytes, String contentType, String fileName) {
    }

    @Transactional(readOnly = true)
    public StoredDocument file(Long id) {
        Document d = documents.findById(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "No document with id " + id));
        if (d.getStoragePath() == null || FileKind.ofContentType(d.getContentType()).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Document " + id + " has no stored file");
        }
        return new StoredDocument(storage.read(d.getStoragePath()), d.getContentType(), d.getFileName());
    }

    @Transactional(readOnly = true)
    public DocumentView get(Long id) {
        return documents.findById(id).map(this::view)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No document with id " + id));
    }

    /** Only the last part of the name (browsers may send a full path), without control characters, at most 255 long. */
    static String cleanFileName(String original) {
        if (original == null || original.isBlank()) {
            return "upload";
        }
        String name = original.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        name = name.replaceAll("\\p{Cntrl}", "").strip();
        if (name.isEmpty()) {
            return "upload";
        }
        return name.length() > MAX_FILE_NAME ? name.substring(0, MAX_FILE_NAME) : name;
    }
}
