package io.github.salmankareem1.redelivery.documents;

import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;

/** An uploaded record file for an asset, and how far reading it has got. */
@Entity
@Table(name = "document")
public class Document {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id", nullable = false)
    private Asset asset;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DocumentType documentType;

    @Column(nullable = false)
    private String fileName;

    private String contentType;

    /** SHA-256 of the file: spots duplicate uploads and proves the file hasn't changed. */
    @Column(nullable = false, length = 64)
    private String sha256;

    @Column(nullable = false)
    private String storagePath;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant uploadedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ReadingStatus readingStatus = ReadingStatus.UPLOADED;

    private String errorMessage;

    /** For LLP status sheets: CURRENT or LAST_ACCEPTED, as stated by the uploader. Never decided by the AI. */
    @Enumerated(EnumType.STRING)
    private SheetKind sheetKind;

    private Long sizeBytes;

    protected Document() {
        // for JPA
    }

    public Document(Asset asset, DocumentType documentType, String fileName, String contentType,
                    String sha256, String storagePath) {
        this.asset = asset;
        this.documentType = documentType;
        this.fileName = fileName;
        this.contentType = contentType;
        this.sha256 = sha256;
        this.storagePath = storagePath;
    }

    /** An uploaded LLP status sheet, with the kind the uploader stated and the file size. */
    public static Document llpStatusSheet(Asset asset, SheetKind sheetKind, String fileName, String contentType,
                                          String sha256, String storagePath, long sizeBytes) {
        Document d = new Document(asset, DocumentType.LLP_STATUS_SHEET, fileName, contentType, sha256, storagePath);
        d.sheetKind = Objects.requireNonNull(sheetKind, "sheetKind");
        d.sizeBytes = sizeBytes;
        return d;
    }

    public void markReading() {
        this.readingStatus = ReadingStatus.READING;
        this.errorMessage = null;
    }

    public void markRead() {
        this.readingStatus = ReadingStatus.READ;
        this.errorMessage = null;
    }

    public void markFailed(String errorMessage) {
        this.readingStatus = ReadingStatus.FAILED;
        this.errorMessage = errorMessage;
    }

    public Long getId() { return id; }
    public Asset getAsset() { return asset; }
    public DocumentType getDocumentType() { return documentType; }
    public String getFileName() { return fileName; }
    public String getContentType() { return contentType; }
    public String getSha256() { return sha256; }
    public String getStoragePath() { return storagePath; }
    public Instant getUploadedAt() { return uploadedAt; }
    public ReadingStatus getReadingStatus() { return readingStatus; }
    public String getErrorMessage() { return errorMessage; }
    public SheetKind getSheetKind() { return sheetKind; }
    public Long getSizeBytes() { return sizeBytes; }
}
