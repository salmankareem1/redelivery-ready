package io.github.salmankareem1.redelivery.documents.synthetic;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.RepositoryTest;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet.Line;
import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocumentGenerator.Generated;
import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpLimitRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Generates the synthetic document set from the seed data and checks that every answer file matches what
 * is actually printed in its document. Also writes the set to {@code target/synthetic-documents} (or to the
 * folder in the {@code synthetic.out} system property) so it can be looked at and uploaded.
 */
@RepositoryTest
class SyntheticDocumentsTest {

    @Autowired private LlpStatusSheetRepository sheetRepository;
    @Autowired private LlpRecordRepository recordRepository;
    @Autowired private LlpLimitRepository limitRepository;

    private List<Generated> documents;

    @BeforeEach
    void generate() throws IOException {
        List<LlpStatusSheet> sheets = sheetRepository.findAll().stream()
                .sorted(Comparator.comparing((LlpStatusSheet s) -> s.getAsset().getSerialNumber())
                        .thenComparing(s -> s.getSheetKind().name()))
                .toList();
        Map<LlpStatusSheet, List<LlpRecord>> lines = new LinkedHashMap<>();
        Map<LlpRecord, List<LlpLimit>> limits = new IdentityHashMap<>();
        for (LlpStatusSheet sheet : sheets) {
            List<LlpRecord> records = recordRepository.findByStatusSheetIdOrderByIdAsc(sheet.getId());
            lines.put(sheet, records);
            for (LlpRecord r : records) {
                limits.put(r, limitRepository.findByLlpRecordId(r.getId()));
            }
        }
        documents = SyntheticDocumentGenerator.generate(sheets, lines, limits);
    }

    @Test
    void writesTheSetWithAnAnswerFilePerDocument() throws IOException {
        Path out = Path.of(System.getProperty("synthetic.out", "target/synthetic-documents"));
        SyntheticDocumentGenerator.write(documents, out);

        // 12 sheets x (2 clean + scan PDF + scan JPEG) + page-break PDF + correction PDF, scan PDF and scan JPEG
        assertThat(documents).hasSize(12 * 4 + 4);
        for (Generated g : documents) {
            Path answer = out.resolve(SyntheticDocumentGenerator.answerFileName(g.fileName()));
            assertThat(answer).exists();
            ExpectedSheet read = SyntheticDocumentGenerator.mapper().readValue(answer.toFile(), ExpectedSheet.class);
            assertThat(read).isEqualTo(g.expected());
        }
        assertThat(documents).extracting(Generated::fileName).doesNotHaveDuplicates();
    }

    @Test
    void everyValueInACleanAnswerIsPrintedOnTheStatedPage() throws IOException {
        for (Generated g : cleanPdfs()) {
            try (PDDocument pdf = Loader.loadPDF(g.bytes())) {
                ExpectedSheet e = g.expected();
                for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                    String text = pageText(pdf, page);
                    assertThat(text).as(g.fileName() + " page " + page)
                            .contains("SYNTHETIC TEST DOCUMENT")
                            .contains(e.header().engineSerialNumber())
                            .contains(e.header().asOfDate());
                }
                String first = pageText(pdf, 1);
                assertThat(first).as(g.fileName())
                        .contains(e.header().engineModel(), e.header().thrustRating(),
                                SheetRenderer.num(e.header().engineTsn()), String.valueOf(e.header().engineCsn()));
                for (Line line : e.lines()) {
                    var limit = line.limits().get(0);
                    assertThat(pageText(pdf, line.page())).as(g.fileName() + " row " + line.row())
                            .contains(line.partNumber(), line.serialNumber(), line.description(), line.module(),
                                    SheetRenderer.num(limit.limit()), SheetRenderer.num(limit.used()),
                                    SheetRenderer.num(limit.remainingStated()));
                }
            }
        }
    }

    @Test
    void answersKeepThePlantedErrorsExactlyAsStated() {
        // D2: the sheet overstates remaining life; the answer must record the wrong figure, not a corrected one
        Line d2 = answerOf("ESN-DEMO-004-CURRENT-table.pdf").lines().stream()
                .filter(l -> l.partNumber().equals("DEMO-LPT-D1")).findFirst().orElseThrow();
        assertThat(d2.limits().get(0).remainingStated()).isEqualByComparingTo("12020");
        assertThat(d2.limits().get(0).limit().subtract(d2.limits().get(0).used())).isEqualByComparingTo("11020");

        // D1: the serial differs between the two sheets of engine 001
        String accepted = serialOf("ESN-DEMO-001-LAST_ACCEPTED-table.pdf", "DEMO-HPT-D1");
        String current = serialOf("ESN-DEMO-001-CURRENT-table.pdf", "DEMO-HPT-D1");
        assertThat(current).isNotEqualTo(accepted);
    }

    @Test
    void thePageBreakTrapSplitsTheTableAcrossTwoPages() throws IOException {
        Generated g = byName("ESN-DEMO-002-CURRENT-table-pagebreak.pdf");
        assertThat(g.expected().traps()).containsExactly("PAGE_BREAK_AFTER_ROW_3");
        assertThat(g.expected().lines()).extracting(Line::page).containsExactly(1, 1, 1, 2, 2);
        try (PDDocument pdf = Loader.loadPDF(g.bytes())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
            assertThat(pageText(pdf, 1)).contains("Continued on next page");
        }
    }

    @Test
    void theCorrectionTrapPrintsBothValuesAndExpectsReviewOnlyOnThatRow() throws IOException {
        Generated g = byName("ESN-DEMO-003-CURRENT-blocks-correction.pdf");
        Line corrected = g.expected().lines().get(SyntheticDocumentGenerator.CORRECTION_ROW - 1);
        BigDecimal answer = corrected.limits().get(0).remainingStated();
        BigDecimal printed = answer.add(SyntheticDocumentGenerator.CORRECTION_PRINTED_OFFSET);
        try (PDDocument pdf = Loader.loadPDF(g.bytes())) {
            assertThat(pageText(pdf, corrected.page()))
                    .contains(SheetRenderer.num(printed), SheetRenderer.num(answer), "corr. DRO");
        }
        assertThat(g.expected().lines()).filteredOn(Line::expectReview)
                .extracting(Line::row).containsExactly(SyntheticDocumentGenerator.CORRECTION_ROW);
        // Every other document expects no review
        assertThat(documents).filteredOn(d -> !d.expected().traps().contains("HAND_CORRECTION_ROW_2"))
                .allSatisfy(d -> assertThat(d.expected().lines()).noneMatch(Line::expectReview));
    }

    @Test
    void scansHaveNoTextLayerAndKeepThePageCount() throws IOException {
        Map<String, Generated> clean = cleanPdfs().stream()
                .collect(Collectors.toMap(Generated::fileName, g -> g));
        List<Generated> scans = documents.stream().filter(d -> d.expected().format().equals("SCAN_PDF")).toList();
        assertThat(scans).hasSize(13);
        for (Generated scan : scans) {
            try (PDDocument pdf = Loader.loadPDF(scan.bytes())) {
                assertThat(new PDFTextStripper().getText(pdf).strip()).as(scan.fileName()).isEmpty();
                int lastPage = scan.expected().lines().stream().mapToInt(Line::page).max().orElseThrow();
                assertThat(pdf.getNumberOfPages()).as(scan.fileName()).isEqualTo(lastPage);
            }
            assertThat(scan.expected().traps()).contains("SCAN");
        }
        assertThat(documents).filteredOn(d -> d.expected().format().equals("SCAN_JPEG"))
                .allSatisfy(d -> assertThat(d.bytes()).startsWith((byte) 0xFF, (byte) 0xD8));
        assertThat(clean).isNotEmpty();
    }

    @Test
    void scansAreTheSameEveryRunSoAccuracyRunsCompare() throws IOException {
        generate();
        List<byte[]> first = documents.stream().filter(d -> d.expected().format().equals("SCAN_JPEG"))
                .map(Generated::bytes).toList();
        generate();
        List<byte[]> second = documents.stream().filter(d -> d.expected().format().equals("SCAN_JPEG"))
                .map(Generated::bytes).toList();
        assertThat(second).hasSameSizeAs(first);
        for (int i = 0; i < first.size(); i++) {
            assertThat(second.get(i)).isEqualTo(first.get(i));
        }
    }

    // ---- helpers ----

    private List<Generated> cleanPdfs() {
        return documents.stream().filter(d -> d.expected().format().equals("CLEAN_PDF")).toList();
    }

    private Generated byName(String name) {
        return documents.stream().filter(d -> d.fileName().equals(name)).findFirst().orElseThrow();
    }

    private ExpectedSheet answerOf(String name) {
        return byName(name).expected();
    }

    private String serialOf(String document, String partNumber) {
        return answerOf(document).lines().stream().filter(l -> l.partNumber().equals(partNumber))
                .findFirst().orElseThrow().serialNumber();
    }

    private static String pageText(PDDocument pdf, int page) throws IOException {
        PDFTextStripper stripper = new PDFTextStripper();
        stripper.setStartPage(page);
        stripper.setEndPage(page);
        return stripper.getText(pdf);
    }
}
