package io.github.salmankareem1.redelivery.documents.reading;

import io.github.salmankareem1.redelivery.documents.Extraction;
import java.time.Instant;

/** One reading attempt as the API shows it. The raw output is included so a reviewer can see what the AI proposed. */
public record ExtractionView(Long id, Long documentId, String status, String model, String effort,
                             String promptVersion, Integer inputTokens, Integer outputTokens, String stopReason,
                             String errorMessage, Instant startedAt, Instant finishedAt, String rawOutput) {

    public static ExtractionView of(Extraction e) {
        return new ExtractionView(e.getId(), e.getDocument().getId(), e.getStatus().name(), e.getModel(),
                e.getEffort(), e.getPromptVersion(), e.getInputTokens(), e.getOutputTokens(), e.getStopReason(),
                e.getErrorMessage(), e.getStartedAt(), e.getFinishedAt(), e.getRawOutput());
    }
}
