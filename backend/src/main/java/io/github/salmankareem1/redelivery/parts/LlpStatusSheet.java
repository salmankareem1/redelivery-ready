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

    public Long getId() { return id; }
    public Asset getAsset() { return asset; }
    public Long getDocumentId() { return documentId; }
    public LocalDate getAsOfDate() { return asOfDate; }
    public SheetKind getSheetKind() { return sheetKind; }
    public BigDecimal getAssetTsn() { return assetTsn; }
    public Integer getAssetCsn() { return assetCsn; }
    public String getThrustRating() { return thrustRating; }
    public Instant getCreatedAt() { return createdAt; }
}
