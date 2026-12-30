package io.github.salmankareem1.redelivery.parts;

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
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;

/**
 * One LLP status sheet for one asset, as of a date: either the lessee's CURRENT status
 * or the LAST_ACCEPTED status the lessor reviewed. Header values are stored as stated on the sheet.
 */
@Entity
@Table(name = "llp_status_sheet")
public class LlpStatusSheet {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asset_id", nullable = false)
    private Asset asset;

    /**
     * Source document, if any. Kept as a plain id (the database still enforces the foreign key)
     * so the parts and documents packages don't depend on each other in a cycle.
     */
    @Column(name = "document_id")
    private Long documentId;

    @Column(nullable = false)
    private LocalDate asOfDate;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SheetKind sheetKind;

    /** Asset's total time since new (hours) as stated on the sheet, if stated. */
    @Column(precision = 10, scale = 2)
    private BigDecimal assetTsn;

    /** Asset's total cycles since new as stated on the sheet, if stated. */
    private Integer assetCsn;

    /** Thrust rating as stated on the sheet at its as-of date, if stated. */
    private String thrustRating;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** The AI extraction that produced this sheet; null for sheets entered by hand. Plain id, like documentId. */
    @Column(name = "extraction_id")
    private Long extractionId;

    /** Only ACCEPTED sheets are used by the rules engine. Sheets entered by hand count as accepted. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SheetReviewStatus reviewStatus = SheetReviewStatus.ACCEPTED;

    private String reviewedBy;
    private Instant reviewedAt;
    private String reviewNote;

    protected LlpStatusSheet() {
        // for JPA
    }

    public LlpStatusSheet(Asset asset, Long documentId, LocalDate asOfDate, SheetKind sheetKind,
                          BigDecimal assetTsn, Integer assetCsn, String thrustRating) {
        this.asset = asset;
        this.documentId = documentId;
        this.asOfDate = asOfDate;
        this.sheetKind = sheetKind;
        this.assetTsn = assetTsn;
        this.assetCsn = assetCsn;
        this.thrustRating = thrustRating;
    }

    /**
     * A sheet read by AI from a document: it waits for a person before the rules use it.
     */
    public static LlpStatusSheet fromExtraction(Asset asset, Long documentId, Long extractionId, LocalDate asOfDate,
                                                SheetKind sheetKind, BigDecimal assetTsn, Integer assetCsn,
                                                String thrustRating) {
        LlpStatusSheet sheet = new LlpStatusSheet(asset, Objects.requireNonNull(documentId, "documentId"), asOfDate,
                sheetKind, assetTsn, assetCsn, thrustRating);
        sheet.extractionId = Objects.requireNonNull(extractionId, "extractionId");
        sheet.reviewStatus = SheetReviewStatus.AWAITING_REVIEW;
        return sheet;
    }

    /** A person accepts the sheet, so the rules engine may use it. Final: a reviewed sheet can't be reviewed again. */
    public void accept(String reviewer, String note) {
        review(SheetReviewStatus.ACCEPTED, reviewer, note);
    }

    /** A person rejects the sheet (e.g. the reading is wrong). It is kept for the record but never used. */
    public void reject(String reviewer, String note) {
        if (note == null || note.isBlank()) {
            throw new IllegalArgumentException("A note is required to reject a sheet");
        }
        review(SheetReviewStatus.REJECTED, reviewer, note);
    }

    private void review(SheetReviewStatus outcome, String reviewer, String note) {
        if (reviewer == null || reviewer.isBlank()) {
            throw new IllegalArgumentException("A reviewer is required");
        }
        if (reviewStatus != SheetReviewStatus.AWAITING_REVIEW) {
            throw new IllegalStateException("Sheet " + id + " is not awaiting review: " + reviewStatus);
        }
        this.reviewStatus = outcome;
        this.reviewedBy = reviewer.strip();
        this.reviewedAt = Instant.now();
        this.reviewNote = note;
    }

    public Long getId() { return id; }
    public Asset getAsset() { return asset; }
    public Long getDocumentId() { return documentId; }
    public LocalDate getAsOfDate() { return asOfDate; }
    public SheetKind getSheetKind() { return sheetKind; }
    public BigDecimal getAssetTsn() { return assetTsn; }
    public Integer getAssetCsn() { return assetCsn; }
    public String getThrustRating() { return thrustRating; }
    public Instant getCreatedAt() { return createdAt; }
    public Long getExtractionId() { return extractionId; }
    public SheetReviewStatus getReviewStatus() { return reviewStatus; }
    public String getReviewedBy() { return reviewedBy; }
    public Instant getReviewedAt() { return reviewedAt; }
    public String getReviewNote() { return reviewNote; }
}
