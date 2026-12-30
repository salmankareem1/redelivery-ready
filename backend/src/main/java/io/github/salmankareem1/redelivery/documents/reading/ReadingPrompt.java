package io.github.salmankareem1.redelivery.documents.reading;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;

/** The system prompt for reading status sheets, versioned by file name so every extraction records which one it used. */
public final class ReadingPrompt {

    public static final String VERSION = "llp-status-sheet-v1";

    private ReadingPrompt() {
    }

    public static String text() {
        String path = "/prompts/" + VERSION + ".md";
        try (InputStream in = ReadingPrompt.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("Prompt not found: " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
