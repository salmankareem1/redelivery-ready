package io.github.salmankareem1.redelivery.findings;

import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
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
import java.util.Map;
import java.util.Objects;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A discrepancy raised by a rule, and its human review.
 * A finding compares a CURRENT line with a LAST_ACCEPTED line; either can be missing
 * (e.g. a part that disappeared, or a new part with no accepted history).
 */
@Entity
@Table(name = "finding")
public class Finding {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "aircraft_id", nullable = false)
    private Aircraft aircraft;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "asset_id")
    private Asset asset;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "current_llp_record_id")
    private LlpRecord currentLlpRecord;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "accepted_llp_record_id")
    private LlpRecord acceptedLlpRecord;

    @Column(nullable = false)
    private String ruleCode;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Severity severity;

    @Column(nullable = false)
    private String message;

    /** Where the evidence is: document, page, line, values compared. Stored as JSON. */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private Map<String, Object> evidence = Map.of();

    /** Hash of rule code + record ids. Unique, so re-running the rules never duplicates a finding. */
    @Column(nullable = false, unique = true, length = 64)
    private String fingerprint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private FindingStatus status = FindingStatus.OPEN;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    private String reviewedBy;
    private String reviewerRole;
    private Instant reviewedAt;
    private String reviewNote;

    protected Finding() {
        // for JPA
    }

    public Finding(Aircraft aircraft, Asset asset, LlpRecord currentLlpRecord, LlpRecord acceptedLlpRecord,
                   String ruleCode, Severity severity, String message, Map<String, Object> evidence,
                   String fingerprint) {
        this.aircraft = aircraft;
        this.asset = asset;
        this.currentLlpRecord = currentLlpRecord;
        this.acceptedLlpRecord = acceptedLlpRecord;
        this.ruleCode = ruleCode;
        this.severity = severity;
        this.message = message;
        this.evidence = evidence == null ? Map.of() : evidence;
        this.fingerprint = fingerprint;
    }

    /** A reviewer agrees the discrepancy is real. */
    public void confirm(String reviewedBy, String reviewerRole, String note) {
        review(FindingStatus.CONFIRMED, reviewedBy, reviewerRole, note);
    }

    /** A reviewer decides it is not a real discrepancy. */
    public void dismiss(String reviewedBy, String reviewerRole, String note) {
        review(FindingStatus.DISMISSED, reviewedBy, reviewerRole, note);
    }

    private void review(FindingStatus newStatus, String reviewedBy, String reviewerRole, String note) {
        // Check everything before changing anything, so a rejected review leaves the finding untouched.
        if (status != FindingStatus.OPEN) {
            throw new IllegalStateException("Finding " + id + " was already reviewed: " + status);
        }
        Objects.requireNonNull(reviewedBy, "reviewedBy");
        this.status = newStatus;
        this.reviewedBy = reviewedBy;
        this.reviewerRole = reviewerRole;
        this.reviewNote = note;
        this.reviewedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Aircraft getAircraft() { return aircraft; }
    public Asset getAsset() { return asset; }
    public LlpRecord getCurrentLlpRecord() { return currentLlpRecord; }
    public LlpRecord getAcceptedLlpRecord() { return acceptedLlpRecord; }
    public String getRuleCode() { return ruleCode; }
    public Severity getSeverity() { return severity; }
    public String getMessage() { return message; }
    public Map<String, Object> getEvidence() { return evidence; }
    public String getFingerprint() { return fingerprint; }
    public FindingStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public String getReviewedBy() { return reviewedBy; }
    public String getReviewerRole() { return reviewerRole; }
    public Instant getReviewedAt() { return reviewedAt; }
    public String getReviewNote() { return reviewNote; }
}
