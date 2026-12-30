package io.github.salmankareem1.redelivery.documents.reading;

import io.github.salmankareem1.redelivery.documents.DocumentStorage.FileKind;

/**
 * Reads one status-sheet file with an AI model and returns its raw output. It does not parse or trust the output:
 * that is {@link ExtractionValidator}'s job.
 */
public interface SheetReader {

    /** The raw structured output (JSON text) and what the call cost. */
    record Result(String rawOutput, String stopReason, Integer inputTokens, Integer outputTokens) {
    }

    String model();

    String effort();

    Result read(byte[] file, FileKind kind) throws SheetReadingException;
}
