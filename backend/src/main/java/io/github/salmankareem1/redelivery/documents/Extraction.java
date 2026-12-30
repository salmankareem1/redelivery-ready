package io.github.salmankareem1.redelivery.documents;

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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * One attempt to read a document with AI: which model and settings, what it cost in tokens, and exactly what
 * the AI proposed ({@code rawOutput}, unchanged). This is the audit record; what was accepted lives in the
 * status sheet and its lines.
 */
@Entity
@Table(name = "extraction")
public class Extraction {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "document_id", nullable = false)
    private Document document;

    @Column(nullable = false)
    private String model;

    private String effort;

    @Column(nullable = false)
    private String promptVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ExtractionStatus status = ExtractionStatus.RUNNING;

    /** The AI's structured output as returned, never edited. */
    @JdbcTypeCode(SqlTypes.JSON)
    private String rawOutput;

    private String stopReason;
    private Integer inputTokens;
    private Integer outputTokens;
    private String errorMessage;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant startedAt;

    private Instant finishedAt;

    protected Extraction() {
        // for JPA
    }

    public Extraction(Document document, String model, String effort, String promptVersion) {
        this.document = Objects.requireNonNull(document, "document");
        this.model = Objects.requireNonNull(model, "model");
        this.effort = effort;
        this.promptVersion = Objects.requireNonNull(promptVersion, "promptVersion");
    }

    public void succeeded(String rawOutput, String stopReason, Integer inputTokens, Integer outputTokens) {
        finish(ExtractionStatus.SUCCEEDED);
        this.rawOutput = Objects.requireNonNull(rawOutput, "rawOutput");
        this.stopReason = stopReason;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
    }

    /** rawOutput may be null (no response) or the response that could not be used, kept for the record. */
    public void failed(String errorMessage, String rawOutput, String stopReason, Integer inputTokens,
                       Integer outputTokens) {
        finish(ExtractionStatus.FAILED);
        this.errorMessage = Objects.requireNonNull(errorMessage, "errorMessage");
        this.rawOutput = rawOutput;
        this.stopReason = stopReason;
        this.inputTokens = inputTokens;
        this.outputTokens = outputTokens;
    }

    private void finish(ExtractionStatus outcome) {
        if (status != ExtractionStatus.RUNNING) {
            throw new IllegalStateException("Extraction " + id + " already finished: " + status);
        }
        this.status = outcome;
        this.finishedAt = Instant.now();
    }

    public Long getId() { return id; }
    public Document getDocument() { return document; }
    public String getModel() { return model; }
    public String getEffort() { return effort; }
    public String getPromptVersion() { return promptVersion; }
    public ExtractionStatus getStatus() { return status; }
    public String getRawOutput() { return rawOutput; }
    public String getStopReason() { return stopReason; }
    public Integer getInputTokens() { return inputTokens; }
    public Integer getOutputTokens() { return outputTokens; }
    public String getErrorMessage() { return errorMessage; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getFinishedAt() { return finishedAt; }
}
