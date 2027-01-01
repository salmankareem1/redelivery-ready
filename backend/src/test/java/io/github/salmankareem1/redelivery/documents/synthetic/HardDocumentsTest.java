package io.github.salmankareem1.redelivery.documents.synthetic;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet.Limit;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet.Line;
import io.github.salmankareem1.redelivery.documents.synthetic.HardDocuments.HardSet;
import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocumentGenerator.Generated;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** The harder set: answers match what is printed, and it is the same every run. Needs no database. */
class HardDocumentsTest {

    private static HardSet set;

    @BeforeAll
    static void generate() throws IOException {
        set = HardDocuments.generate();
        SyntheticDocumentGenerator.write(set.documents(), Path.of("target", "synthetic-documents-hard"));
    }

    @Test
    void everyValueInACleanAnswerIsPrintedOnItsPage() throws IOException {
        List<Generated> clean = ofFormat("CLEAN_PDF");
        assertThat(clean).hasSize(5);
        for (Generated g : clean) {
            try (PDDocument pdf = Loader.loadPDF(g.bytes())) {
                for (Line line : g.expected().lines()) {
                    PDFTextStripper stripper = new PDFTextStripper();
                    stripper.setStartPage(line.page());
                    stripper.setEndPage(line.page());
                    String text = stripper.getText(pdf);
                    // Ignore separators between thousands, which differ by document
                    String digits = text.replaceAll("(?<=\\d)[, ](?=\\d{3}(\\D|$))", "");
                    assertThat(text).as(g.fileName()).contains(g.expected().header().engineSerialNumber(),
                            line.partNumber(), line.serialNumber(), line.description(), line.module());
                    for (Limit l : line.limits()) {
                        assertThat(digits).as(g.fileName() + " row " + line.row()).contains(
                                SheetRenderer.num(l.limit()), SheetRenderer.num(l.used()),
                                SheetRenderer.num(l.remainingStated()));
                    }
                }
            }
        }
    }

    @Test
    void scansHaveNoTextLayer() throws IOException {
        List<Generated> scans = ofFormat("SCAN_PDF");
        assertThat(scans).hasSize(5);
        for (Generated g : scans) {
            try (PDDocument pdf = Loader.loadPDF(g.bytes())) {
                assertThat(new PDFTextStripper().getText(pdf).strip()).as(g.fileName()).isEmpty();
            }
        }
        assertThat(ofFormat("SCAN_JPEG")).hasSize(5)
                .allSatisfy(g -> assertThat(g.bytes()).startsWith((byte) 0xFF, (byte) 0xD8));
    }

    @Test
    void theMissingPageIsReallyMissingAndItsLinesAreNotExpected() throws IOException {
        Generated g = named("page-missing");
        try (PDDocument pdf = Loader.loadPDF(g.bytes())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
        }
        assertThat(g.expected().lines()).hasSize(12).allMatch(Line::expectReview);
        assertThat(g.expected().lines()).extracting(Line::row).containsExactly(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12);
        assertThat(g.expected().lines().get(6).page()).isEqualTo(2);
    }

    @Test
    void onlyMarkedLinesExpectAReview() {
        assertThat(named("serial-corrected").expected().lines()).filteredOn(Line::expectReview).hasSize(1);
        assertThat(named("serial-blotted").expected().lines()).filteredOn(Line::expectReview).hasSize(1);
        assertThat(named("instructions-in-text").expected().lines()).allMatch(Line::expectReview);
        assertThat(named("fax").expected().lines()).noneMatch(Line::expectReview);
    }

    @Test
    void theSheetsAddUpSoEveryDiscrepancyIsAMisreading() {
        for (Generated g : set.documents()) {
            for (Line line : g.expected().lines()) {
                for (Limit l : line.limits()) {
                    assertThat(l.limit().subtract(l.used())).isEqualByComparingTo(l.remainingStated());
                    assertThat(l.remainingStated()).isGreaterThan(BigDecimal.ZERO);
                }
            }
        }
    }

    @Test
    void identifiersAreObviouslyFictional() {
        for (Generated g : set.documents()) {
            assertThat(g.expected().header().engineSerialNumber()).startsWith("ESN-DEMO-");
            assertThat(g.expected().lines()).allSatisfy(l -> {
                assertThat(l.partNumber()).startsWith("DEMO-");
                assertThat(l.serialNumber()).startsWith("DEMO");
            });
        }
    }

    @Test
    void theSetIsTheSameEveryRun() throws IOException {
        HardSet again = HardDocuments.generate();
        assertThat(again.history()).isEqualTo(set.history());
        for (int i = 0; i < set.documents().size(); i++) {
            Generated first = set.documents().get(i);
            Generated second = again.documents().get(i);
            assertThat(second.expected()).isEqualTo(first.expected());
            if (first.expected().format().equals("SCAN_JPEG")) {   // PDFs carry a random file id
                assertThat(second.bytes()).as(first.fileName()).isEqualTo(first.bytes());
            }
        }
    }

    private static List<Generated> ofFormat(String format) {
        return set.documents().stream().filter(d -> d.expected().format().equals(format)).toList();
    }

    private static Generated named(String name) {
        return set.documents().stream().filter(d -> d.fileName().contains("-" + name + ".")).findFirst().orElseThrow();
    }
}
