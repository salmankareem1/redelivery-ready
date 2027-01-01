package io.github.salmankareem1.redelivery.demo;

import io.github.salmankareem1.redelivery.documents.DocumentStorage;
import io.github.salmankareem1.redelivery.documents.DocumentStorage.FileKind;
import io.github.salmankareem1.redelivery.documents.reading.SheetReader;
import io.github.salmankareem1.redelivery.documents.reading.SheetReadingException;
import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocumentGenerator.Generated;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Returns the saved reading of a synthetic document instead of calling the API. One document gets a deliberate
 * misread the first time it is read, so the demo shows what the checks and the reviewer are for.
 */
class ReplaySheetReader implements SheetReader {

    static final String RUN = "proxy-2026-12-30";
    static final String MISREAD_DOCUMENT = "ESN-DEMO-001-CURRENT-table-scan.pdf";

    private final Map<String, String> fileNameBySha = new ConcurrentHashMap<>();
    private boolean misreadShown;

    void know(Generated document) {
        fileNameBySha.put(DocumentStorage.sha256(document.bytes()), document.fileName());
    }

    @Override
    public String model() {
        return "demo-replay";
    }

    @Override
    public String effort() {
        return "none";
    }

    @Override
    public synchronized Result read(byte[] file, FileKind kind) throws SheetReadingException {
        String name = fileNameBySha.get(DocumentStorage.sha256(file));
        if (name == null) {
            throw new SheetReadingException("The demo can only read the synthetic documents it wrote to "
                    + DemoReading.DOCUMENTS);
        }
        String answer = savedAnswer(name);
        if (name.equals(MISREAD_DOCUMENT) && !misreadShown) {
            misreadShown = true;
            answer = answer.replace("SN-DEMO-001-1\"", "SN-DEMO-0O1-1\"");   // the letter O for the digit 0
        }
        return new Result(answer, "end_turn", 0, 0);
    }

    static String savedAnswer(String documentName) {
        String path = "/recorded/" + RUN + "/" + documentName + ".answer.json";
        try (InputStream in = ReplaySheetReader.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("No saved reading " + path);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
