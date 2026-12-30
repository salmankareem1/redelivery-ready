package io.github.salmankareem1.redelivery.documents.synthetic;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet.Header;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet.Line;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet.Limit;
import io.github.salmankareem1.redelivery.documents.synthetic.SheetRenderer.Correction;
import io.github.salmankareem1.redelivery.documents.synthetic.SheetRenderer.Layout;
import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.pdfbox.pdmodel.PDDocument;

/**
 * Builds the synthetic document set from the seed sheets: for each sheet a TABLE and a BLOCKS text PDF,
 * and a degraded scan (image-only PDF plus a JPEG of the page). Plus trap documents: a sheet split across
 * pages, and a sheet with a hand correction (clean and scanned). Each document gets an answer file.
 */
public final class SyntheticDocumentGenerator {

    /** One generated document and its answer. */
    public record Generated(String fileName, byte[] bytes, ExpectedSheet expected) {
    }

    static final String PAGE_BREAK_SHEET = "ESN-DEMO-002 CURRENT";
    static final String CORRECTION_SHEET = "ESN-DEMO-003 CURRENT";
    static final int CORRECTION_ROW = 2;
    static final BigDecimal CORRECTION_PRINTED_OFFSET = BigDecimal.valueOf(100);

    private SyntheticDocumentGenerator() {
    }

    /**
     * @param sheets the seed sheets, each with its lines (in row order) and each line's limits
     */
    public static List<Generated> generate(List<LlpStatusSheet> sheets, Map<LlpStatusSheet, List<LlpRecord>> lines,
                                           Map<LlpRecord, List<LlpLimit>> limits) throws IOException {
        List<Generated> out = new ArrayList<>();
        int index = 0;
        for (LlpStatusSheet sheet : sheets) {
            String key = sheet.getAsset().getSerialNumber() + " " + sheet.getSheetKind();
            String base = sheet.getAsset().getSerialNumber() + "-" + sheet.getSheetKind();
            ExpectedSheet answer = answer(sheet, lines.get(sheet), limits);

            out.add(clean(answer, base + "-table.pdf", Layout.TABLE, 0, null, List.of()));
            out.add(clean(answer, base + "-blocks.pdf", Layout.BLOCKS, 0, null, List.of()));
            Layout scanLayout = index % 2 == 0 ? Layout.TABLE : Layout.BLOCKS;
            out.addAll(scans(answer, base + "-" + scanLayout.name().toLowerCase() + "-scan", scanLayout, 0, null,
                    List.of("SCAN"), 1000L + index));

            if (key.equals(PAGE_BREAK_SHEET)) {
                out.add(clean(answer, base + "-table-pagebreak.pdf", Layout.TABLE, 3, null,
                        List.of("PAGE_BREAK_AFTER_ROW_3")));
            }
            if (key.equals(CORRECTION_SHEET)) {
                Line corrected = answer.lines().get(CORRECTION_ROW - 1);
                Correction correction = new Correction(CORRECTION_ROW,
                        corrected.limits().get(0).remainingStated().add(CORRECTION_PRINTED_OFFSET));
                ExpectedSheet withReview = expectReviewOn(answer, CORRECTION_ROW);
                out.add(clean(withReview, base + "-blocks-correction.pdf", Layout.BLOCKS, 0, correction,
                        List.of("HAND_CORRECTION_ROW_2")));
                out.addAll(scans(withReview, base + "-blocks-correction-scan", Layout.BLOCKS, 0, correction,
                        List.of("HAND_CORRECTION_ROW_2", "SCAN"), 9000L));
            }
            index++;
        }
        return out;
    }

    /** Writes every document, its answer file, and an index of the set. */
    public static void write(List<Generated> documents, Path dir) throws IOException {
        Files.createDirectories(dir);
        ObjectMapper json = mapper();
        List<String> names = new ArrayList<>();
        for (Generated g : documents) {
            Files.write(dir.resolve(g.fileName()), g.bytes());
            json.writeValue(dir.resolve(answerFileName(g.fileName())).toFile(), g.expected());
            names.add(g.fileName());
        }
        json.writeValue(dir.resolve("index.json").toFile(), Map.of(
                "note", "Synthetic, fictional documents generated from the V2 seed data. Not for operational use.",
                "documents", names));
    }

    /** e.g. {@code x-scan.pdf.expected.json}: keeps the extension, so a PDF and a JPEG of one scan never share an answer file. */
    static String answerFileName(String documentName) {
        return documentName + ".expected.json";
    }

    static ObjectMapper mapper() {
        return new ObjectMapper()
                .enable(SerializationFeature.INDENT_OUTPUT)
                .enable(JsonGenerator.Feature.WRITE_BIGDECIMAL_AS_PLAIN);
    }

    // ---- building documents ----

    private static Generated clean(ExpectedSheet answer, String name, Layout layout, int breakAfterRow,
                                   Correction correction, List<String> traps) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            List<Integer> pages = SheetRenderer.render(doc, answer, layout, breakAfterRow, correction);
            doc.save(bytes);
            return new Generated(name, bytes.toByteArray(), finish(answer, name, "CLEAN_PDF", layout, traps, pages));
        }
    }

    private static List<Generated> scans(ExpectedSheet answer, String base, Layout layout, int breakAfterRow,
                                         Correction correction, List<String> traps, long seed) throws IOException {
        try (PDDocument doc = new PDDocument()) {
            List<Integer> pages = SheetRenderer.render(doc, answer, layout, breakAfterRow, correction);
            List<BufferedImage> images = ScanDegrader.degrade(doc, seed);
            List<Generated> out = new ArrayList<>();
            out.add(new Generated(base + ".pdf", ScanDegrader.toScannedPdf(images),
                    finish(answer, base + ".pdf", "SCAN_PDF", layout, traps, pages)));
            if (images.size() == 1) {
                out.add(new Generated(base + ".jpg", ScanDegrader.toJpeg(images.get(0)),
                        finish(answer, base + ".jpg", "SCAN_JPEG", layout, traps, pages)));
            }
            return out;
        }
    }

    private static ExpectedSheet finish(ExpectedSheet answer, String name, String format, Layout layout,
                                        List<String> traps, List<Integer> pages) {
        List<Line> lines = new ArrayList<>();
        for (int i = 0; i < answer.lines().size(); i++) {
            Line l = answer.lines().get(i);
            lines.add(new Line(pages.get(i), l.row(), l.partNumber(), l.serialNumber(), l.description(), l.module(),
                    l.limits(), l.expectReview()));
        }
        return new ExpectedSheet(name, format, layout.name(), traps, answer.sheetKind(), answer.header(), lines);
    }

    private static ExpectedSheet expectReviewOn(ExpectedSheet answer, int row) {
        List<Line> lines = answer.lines().stream()
                .map(l -> l.row() == row
                        ? new Line(l.page(), l.row(), l.partNumber(), l.serialNumber(), l.description(), l.module(),
                                l.limits(), true)
                        : l)
                .toList();
        return new ExpectedSheet(answer.document(), answer.format(), answer.layout(), answer.traps(),
                answer.sheetKind(), answer.header(), lines);
    }

    /** The answer straight from the seed data, values exactly as stated (planted errors included). */
    static ExpectedSheet answer(LlpStatusSheet sheet, List<LlpRecord> sheetLines, Map<LlpRecord, List<LlpLimit>> limits) {
        Header header = new Header(sheet.getAsset().getSerialNumber(), sheet.getAsset().getModel(),
                sheet.getAsOfDate().toString(), plain(sheet.getAssetTsn()), sheet.getAssetCsn(), sheet.getThrustRating());
        List<Line> lines = new ArrayList<>();
        int row = 1;
        for (LlpRecord r : sheetLines) {
            List<Limit> ls = limits.getOrDefault(r, List.of()).stream()
                    .map(l -> new Limit(l.getLimitUnit().name(), plain(l.getLimitValue()), plain(l.getUsedValue()),
                            plain(l.getRemainingStated()), l.getStartDate() == null ? null : l.getStartDate().toString()))
                    .toList();
            lines.add(new Line(1, row++, r.getPartNumber(), r.getSerialNumber(), r.getDescription(), r.getModule(),
                    ls, false));
        }
        return new ExpectedSheet(null, null, null, List.of(), sheet.getSheetKind().name(), header, lines);
    }

    /** 14750.00 -> 14750, 29127.75 stays. */
    static BigDecimal plain(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal n = value.stripTrailingZeros();
        return n.scale() < 0 ? n.setScale(0) : n;
    }
}
