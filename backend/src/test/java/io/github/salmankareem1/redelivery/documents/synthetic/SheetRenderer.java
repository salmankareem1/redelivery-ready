package io.github.salmankareem1.redelivery.documents.synthetic;

import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet.Line;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet.Limit;
import java.awt.Color;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

/**
 * Draws a fictional LLP status sheet as a text PDF in one of our own two layouts. The layouts are designed
 * from this project's data model, not copied from any IATA, manufacturer, lessor or operator template.
 * Every page is marked as a synthetic test document.
 */
final class SheetRenderer {

    enum Layout { TABLE, BLOCKS }

    /** A hand-written correction to draw: the printed value is struck through and the corrected one written beside it. */
    record Correction(int row, BigDecimal printedRemaining) {
    }

    private static final PDType1Font REGULAR = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private static final PDType1Font HAND = new PDType1Font(Standard14Fonts.FontName.TIMES_BOLD_ITALIC);
    private static final float MARGIN = 40;
    private static final String BANNER = "SYNTHETIC TEST DOCUMENT - FICTIONAL DATA - NOT FOR OPERATIONAL USE";

    private SheetRenderer() {
    }

    /**
     * @param breakAfterRow start a new page after this row (0 = no forced break)
     * @param correction    a hand correction to draw, or null
     * @return the page each line ended up on, in line order
     */
    static List<Integer> render(PDDocument doc, ExpectedSheet sheet, Layout layout, int breakAfterRow,
                                Correction correction) throws IOException {
        return layout == Layout.TABLE
                ? renderTable(doc, sheet, breakAfterRow, correction)
                : renderBlocks(doc, sheet, breakAfterRow, correction);
    }

    // ---- TABLE layout: landscape grid, one row per part ----

    private static final String[] TABLE_HEADINGS =
            {"#", "Module", "Description", "Part number", "Serial number", "Limit (cyc)", "CSN", "Remaining"};
    private static final float[] TABLE_COLUMNS = {0, 22, 92, 232, 342, 462, 542, 612};

    private static List<Integer> renderTable(PDDocument doc, ExpectedSheet sheet, int breakAfterRow,
                                             Correction correction) throws IOException {
        PDRectangle size = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
        List<Integer> pages = new ArrayList<>();
        int pageNo = 1;
        PDPage page = new PDPage(size);
        doc.addPage(page);
        PDPageContentStream cs = new PDPageContentStream(doc, page);
        float y = drawTableHeader(cs, sheet, size, pageNo);

        for (Line line : sheet.lines()) {
            if (breakAfterRow > 0 && line.row() == breakAfterRow + 1) {
                text(cs, REGULAR, 8, MARGIN, 40, "Continued on next page");
                cs.close();
                pageNo++;
                page = new PDPage(size);
                doc.addPage(page);
                cs = new PDPageContentStream(doc, page);
                y = drawTableHeader(cs, sheet, size, pageNo);
            }
            Limit limit = cycles(line);
            String[] cells = {String.valueOf(line.row()), line.module(), line.description(), line.partNumber(),
                    line.serialNumber(), num(limit.limit()), num(limit.used()), printedRemaining(line, limit, correction)};
            for (int i = 0; i < cells.length; i++) {
                text(cs, REGULAR, 9, MARGIN + TABLE_COLUMNS[i], y, cells[i]);
            }
            if (correction != null && correction.row() == line.row()) {
                drawCorrection(cs, MARGIN + TABLE_COLUMNS[7], y, num(correction.printedRemaining()),
                        num(limit.remainingStated()));
            }
            line(cs, MARGIN, y - 5, size.getWidth() - MARGIN);
            pages.add(pageNo);
            y -= 22;
        }
        text(cs, REGULAR, 8, MARGIN, 60, "All cycle figures are engine flight cycles. CSN = cycles since new.");
        text(cs, REGULAR, 8, MARGIN, 48, "Prepared by: Demo Records Office (fictional)    Checked: ____________");
        cs.close();
        return pages;
    }

    private static float drawTableHeader(PDPageContentStream cs, ExpectedSheet sheet, PDRectangle size, int pageNo)
            throws IOException {
        float top = size.getHeight() - MARGIN;
        text(cs, BOLD, 8, MARGIN, top, BANNER);
        text(cs, BOLD, 15, MARGIN, top - 26, "ENGINE LLP STATUS");
        text(cs, REGULAR, 9, size.getWidth() - MARGIN - 50, top - 26, "Page " + pageNo);
        var h = sheet.header();
        text(cs, REGULAR, 10, MARGIN, top - 46, "Engine model: " + h.engineModel() + "     Engine S/N: "
                + h.engineSerialNumber() + "     Thrust rating: " + h.thrustRating());
        text(cs, REGULAR, 10, MARGIN, top - 62, "Status as of: " + h.asOfDate() + "     Engine TSN: "
                + num(h.engineTsn()) + " hrs     Engine CSN: " + h.engineCsn());
        float y = top - 92;
        for (int i = 0; i < TABLE_HEADINGS.length; i++) {
            text(cs, BOLD, 9, MARGIN + TABLE_COLUMNS[i], y, TABLE_HEADINGS[i]);
        }
        line(cs, MARGIN, y - 5, size.getWidth() - MARGIN);
        return y - 22;
    }

    // ---- BLOCKS layout: portrait, one labelled block per part ----

    private static List<Integer> renderBlocks(PDDocument doc, ExpectedSheet sheet, int breakAfterRow,
                                              Correction correction) throws IOException {
        PDRectangle size = PDRectangle.A4;
        List<Integer> pages = new ArrayList<>();
        int pageNo = 1;
        PDPage page = new PDPage(size);
        doc.addPage(page);
        PDPageContentStream cs = new PDPageContentStream(doc, page);
        float y = drawBlocksHeader(cs, sheet, size, pageNo);

        for (Line line : sheet.lines()) {
            boolean forced = breakAfterRow > 0 && line.row() == breakAfterRow + 1;
            if (forced || y < 150) {
                cs.close();
                pageNo++;
                page = new PDPage(size);
                doc.addPage(page);
                cs = new PDPageContentStream(doc, page);
                y = drawBlocksHeader(cs, sheet, size, pageNo);
            }
            Limit limit = cycles(line);
            text(cs, BOLD, 11, MARGIN, y, "Item " + line.row() + "  -  " + line.description() + " (" + line.module() + ")");
            text(cs, REGULAR, 10, MARGIN + 12, y - 16, "P/N: " + line.partNumber());
            text(cs, REGULAR, 10, MARGIN + 250, y - 16, "S/N: " + line.serialNumber());
            text(cs, REGULAR, 10, MARGIN + 12, y - 32, "Life limit: " + num(limit.limit()) + " cycles");
            text(cs, REGULAR, 10, MARGIN + 250, y - 32, "Cycles since new: " + num(limit.used()));
            text(cs, REGULAR, 10, MARGIN + 12, y - 48, "Cycles remaining: ");
            text(cs, REGULAR, 10, MARGIN + 105, y - 48, printedRemaining(line, limit, correction));
            if (correction != null && correction.row() == line.row()) {
                drawCorrection(cs, MARGIN + 105, y - 48, num(correction.printedRemaining()),
                        num(limit.remainingStated()));
            }
            line(cs, MARGIN, y - 60, size.getWidth() - MARGIN);
            pages.add(pageNo);
            y -= 82;
        }
        text(cs, REGULAR, 8, MARGIN, 48, "Prepared by: Demo Records Office (fictional)");
        cs.close();
        return pages;
    }

    private static float drawBlocksHeader(PDPageContentStream cs, ExpectedSheet sheet, PDRectangle size, int pageNo)
            throws IOException {
        float top = size.getHeight() - MARGIN;
        text(cs, BOLD, 7, MARGIN, top, BANNER);
        text(cs, BOLD, 14, MARGIN, top - 26, "Life-Limited Parts - Status Report");
        text(cs, REGULAR, 9, size.getWidth() - MARGIN - 50, top - 26, "Page " + pageNo);
        var h = sheet.header();
        text(cs, REGULAR, 10, MARGIN, top - 48, "ESN " + h.engineSerialNumber() + "  |  " + h.engineModel()
                + "  |  Rating " + h.thrustRating());
        text(cs, REGULAR, 10, MARGIN, top - 64, "Report date " + h.asOfDate() + "  |  TSN " + num(h.engineTsn())
                + "  |  CSN " + h.engineCsn());
        line(cs, MARGIN, top - 74, size.getWidth() - MARGIN);
        return top - 100;
    }

    // ---- drawing helpers ----

    /** Strikes through the printed value and writes the corrected value beside it in a hand-like style. */
    private static void drawCorrection(PDPageContentStream cs, float x, float y, String printed, String corrected)
            throws IOException {
        float width = REGULAR.getStringWidth(printed) / 1000 * 9;
        // Overprint the printed value so it reads as struck through
        cs.setStrokingColor(new Color(20, 40, 160));
        cs.setLineWidth(1.2f);
        cs.moveTo(x - 2, y + 3);
        cs.lineTo(x + width + 2, y + 3);
        cs.stroke();
        cs.setNonStrokingColor(new Color(20, 40, 160));
        text(cs, HAND, 11, x + width + 6, y + 1, corrected);
        text(cs, HAND, 7, x + width + 6, y - 7, "corr. DRO");
        cs.setNonStrokingColor(Color.BLACK);
        cs.setStrokingColor(Color.BLACK);
        cs.setLineWidth(1f);
    }

    /** What is printed in the remaining column: the original (later struck-through) value on a corrected line. */
    private static String printedRemaining(Line line, Limit limit, Correction correction) {
        return correction != null && correction.row() == line.row()
                ? num(correction.printedRemaining())
                : num(limit.remainingStated());
    }

    private static Limit cycles(Line line) {
        return line.limits().stream().filter(l -> l.unit().equals("CYCLES")).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Synthetic sheets show a CYCLES limit for every line"));
    }

    private static void text(PDPageContentStream cs, PDType1Font font, float size, float x, float y, String s)
            throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(s == null ? "" : s);
        cs.endText();
    }

    private static void line(PDPageContentStream cs, float x1, float y, float x2) throws IOException {
        cs.setLineWidth(0.4f);
        cs.moveTo(x1, y);
        cs.lineTo(x2, y);
        cs.stroke();
    }

    static String num(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }
}
