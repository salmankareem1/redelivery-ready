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

/**
 * One LLP line on a status sheet, exactly as stated. Values may be wrong or missing:
 * that is for the rules engine to flag, not for this class to reject.
 * Life limits for the line are in {@link LlpLimit}.
 */
@Entity
@Table(name = "llp_record")
public class LlpRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "status_sheet_id", nullable = false)
    private LlpStatusSheet statusSheet;

    private String partNumber;
    private String serialNumber;
    private String description;

    /** Engine module (e.g. FAN/LPC, HPC, HPT, LPT); empty for landing gear and APU parts. */
    private String module;

    private String remarks;

    /** Where the line was read from, for evidence. Empty for hand-entered or seed data. */
    private Integer sourcePage;
    private Integer sourceLine;

    /** AI's own confidence (0 to 1) in what it read. Empty when not AI-read. */
    @Column(precision = 3, scale = 2)
    private BigDecimal aiConfidence;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ValidationStatus validationStatus = ValidationStatus.PENDING;

    private String validationNote;

    protected LlpRecord() {
        // for JPA
    }

    public LlpRecord(LlpStatusSheet statusSheet, String partNumber, String serialNumber,
                     String description, String module) {
        this.statusSheet = statusSheet;
        this.partNumber = partNumber;
        this.serialNumber = serialNumber;
        this.description = description;
        this.module = module;
    }

    /** Records where on the source document this line was read, and how sure the AI was. */
    public void setSource(Integer sourcePage, Integer sourceLine, BigDecimal aiConfidence) {
        this.sourcePage = sourcePage;
        this.sourceLine = sourceLine;
        this.aiConfidence = aiConfidence;
    }

    public void setRemarks(String remarks) { this.remarks = remarks; }

    /** Java validation found nothing wrong with this line. */
    public void markValid() {
        this.validationStatus = ValidationStatus.VALID;
        this.validationNote = null;
    }

    /** Java validation found something a human must look at. */
    public void markNeedsReview(String note) {
        this.validationStatus = ValidationStatus.NEEDS_REVIEW;
        this.validationNote = note;
    }

    public Long getId() { return id; }
    public LlpStatusSheet getStatusSheet() { return statusSheet; }
    public String getPartNumber() { return partNumber; }
    public String getSerialNumber() { return serialNumber; }
    public String getDescription() { return description; }
    public String getModule() { return module; }
    public String getRemarks() { return remarks; }
    public Integer getSourcePage() { return sourcePage; }
    public Integer getSourceLine() { return sourceLine; }
    public BigDecimal getAiConfidence() { return aiConfidence; }
    public ValidationStatus getValidationStatus() { return validationStatus; }
    public String getValidationNote() { return validationNote; }
}
