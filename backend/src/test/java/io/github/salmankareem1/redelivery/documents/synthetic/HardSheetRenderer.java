package io.github.salmankareem1.redelivery.documents.synthetic;

import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet.Line;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet.Limit;
import java.awt.Color;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.util.Matrix;

/** Draws the harder fictional sheets: any column set, several date and number formats, handwriting and marks. */
final class HardSheetRenderer {

    /** What a column shows. CSO and PART_TSN are decoys: printed, but not part of the answer. */
    enum Col {
        NUM("Item"), MODULE("Module"), DESC("Description"), PN("Part No."), SN("Serial No."),
        PART_TSN("TSN"), CSO("CSO"), CSN("CSN"), LIMIT("Life limit"), REM("Remaining"),
        DAY_LIMIT("Limit days"), START("Start date"), DAYS("Days used"), DAY_REM("Days left");

        final String heading;

        Col(String heading) {
            this.heading = heading;
        }
    }

    enum Numbers { PLAIN, COMMA, SPACE }

    /**
     * @param rowsPerPage    parts per page
     * @param sections       print each module once, as a heading above its parts
     * @param aircraftDecoy  print the aircraft's own hours and cycles above the engine's
     * @param handwritten    serial numbers and figures are filled in by hand
     * @param footnote       extra printed text at the foot of the page, or null
     */
    record Style(String title, List<Col> columns, float fontSize, float rowHeight, int rowsPerPage, boolean sections,
                 Numbers numbers, String datePattern, boolean aircraftDecoy, boolean handwritten, String footnote) {

        String number(BigDecimal value) {
            if (value == null) {
                return "-";
            }
            String s = SheetRenderer.num(value);
            if (numbers == Numbers.PLAIN) {
                return s;
            }
            int dot = s.indexOf('.');
            String whole = dot < 0 ? s : s.substring(0, dot);
            String grouped = whole.replaceAll("(?<=\\d)(?=(\\d{3})+$)", numbers == Numbers.COMMA ? "," : " ");
            return grouped + (dot < 0 ? "" : s.substring(dot));
        }

        String date(String iso) {
            return LocalDate.parse(iso).format(DateTimeFormatter.ofPattern(datePattern, Locale.ENGLISH))
                    .toUpperCase(Locale.ENGLISH);
        }
    }

    /** Marks made on the paper. Rows are 0 when there is no such mark. {@code printedSerial} is the struck-out one. */
    record Marks(int correctedSerialRow, String printedSerial, int blottedSerialRow, int stampRow) {
        static final Marks NONE = new Marks(0, null, 0, 0);
    }

    private static final PDType1Font REGULAR = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private static final PDType1Font BOLD = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
    private static final float MARGIN = 36;
    private static final PDRectangle SIZE =
            new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
    private static final Color INK = new Color(25, 35, 120);

    private HardSheetRenderer() {
    }

    /** @return the page each line ended up on, in line order */
    static List<Integer> render(PDDocument doc, ExpectedSheet sheet, Style style, Marks marks, long seed)
            throws IOException {
        Random random = new Random(seed);
        List<Line> lines = sheet.lines();
        int pageCount = (lines.size() + style.rowsPerPage() - 1) / style.rowsPerPage();
        float[] x = columnPositions(lines, style);
        List<Integer> pages = new ArrayList<>();
        for (int p = 0; p < pageCount; p++) {
            PDPage page = new PDPage(SIZE);
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                float y = header(cs, sheet, style, x, p + 1, pageCount, random);
                String module = null;
                int from = p * style.rowsPerPage();
                for (Line line : lines.subList(from, Math.min(from + style.rowsPerPage(), lines.size()))) {
                    if (style.sections() && !line.module().equals(module)) {
                        module = line.module();
                        print(cs, BOLD, style.fontSize() + 1, MARGIN, y, module);
                        y -= style.rowHeight();
                    }
                    row(cs, line, style, marks, x, y, random);
                    pages.add(p + 1);
                    y -= style.rowHeight();
                }
                if (style.footnote() != null) {
                    print(cs, REGULAR, 8, MARGIN, 44, style.footnote());
                }
                print(cs, REGULAR, 7, MARGIN, 30, "Prepared by: Demo Records Office (fictional)");
            }
        }
        return pages;
    }

    private static float header(PDPageContentStream cs, ExpectedSheet sheet, Style style, float[] x, int page,
                                int pageCount, Random random) throws IOException {
        float top = SIZE.getHeight() - 30;
        print(cs, BOLD, 7, MARGIN, top, "SYNTHETIC TEST DOCUMENT - FICTIONAL DATA - NOT FOR OPERATIONAL USE");
        print(cs, BOLD, 13, MARGIN, top - 22, style.title());
        print(cs, REGULAR, 9, SIZE.getWidth() - MARGIN - 60, top - 22, "Page " + page + " of " + pageCount);
        var h = sheet.header();
        float y = top - 40;
        if (style.aircraftDecoy()) {
            print(cs, REGULAR, 9, MARGIN, y, "Aircraft MSN DEMO-9900     A/C TSN "
                    + style.number(h.engineTsn().add(new BigDecimal("4127.5"))) + "     A/C CSN "
                    + style.number(BigDecimal.valueOf(h.engineCsn() + 2319L)));
            y -= 14;
        }
        String[][] fields = {{"Engine", h.engineModel()}, {"ESN", h.engineSerialNumber()}, {"Rating", h.thrustRating()},
                {"Status at", style.date(h.asOfDate())}, {"Engine TSN", style.number(h.engineTsn())},
                {"Engine CSN", style.number(BigDecimal.valueOf(h.engineCsn()))}};
        float fx = MARGIN;
        for (String[] f : fields) {
            print(cs, REGULAR, 9, fx, y, f[0] + ":");
            fx += width(REGULAR, 9, f[0] + ": ");
            boolean byHand = style.handwritten() && !f[0].equals("Engine") && !f[0].equals("Rating");
            if (byHand) {
                hand(cs, f[1], fx, y, 11, random);
                fx += Handwriting.width(f[1], 11) + 12;
            } else {
                print(cs, BOLD, 9, fx, y, f[1]);
                fx += width(BOLD, 9, f[1]) + 18;
            }
        }
        y -= 26;
        for (int i = 0; i < style.columns().size(); i++) {
            print(cs, BOLD, style.fontSize(), x[i], y, style.columns().get(i).heading);
        }
        rule(cs, y - 4);
        return y - style.rowHeight();
    }

    private static void row(PDPageContentStream cs, Line line, Style style, Marks marks, float[] x, float y,
                            Random random) throws IOException {
        for (int i = 0; i < style.columns().size(); i++) {
            Col col = style.columns().get(i);
            String value = value(line, col, style);
            boolean corrected = col == Col.SN && marks.correctedSerialRow() == line.row();
            if (corrected) {
                float w = width(REGULAR, style.fontSize(), marks.printedSerial());
                print(cs, REGULAR, style.fontSize(), x[i], y, marks.printedSerial());
                cs.setStrokingColor(INK);
                cs.setLineWidth(1.1f);
                cs.moveTo(x[i] - 2, y + 2);
                cs.lineTo(x[i] + w + 2, y + 4);
                cs.stroke();
                hand(cs, value, x[i], y + style.fontSize() + 1, style.fontSize() + 1, random);
            } else if (style.handwritten() && byHand(col)) {
                hand(cs, value, x[i], y, style.fontSize() + 3, random);
            } else {
                print(cs, REGULAR, style.fontSize(), x[i], y, value);
            }
            if (col == Col.SN && marks.blottedSerialRow() == line.row()) {
                float before = width(REGULAR, style.fontSize(), value.substring(0, value.length() - 2));
                float w = width(REGULAR, style.fontSize(), value.substring(value.length() - 2, value.length() - 1));
                blot(cs, x[i] + before + w / 2, y + style.fontSize() * 0.35f, style.fontSize() * 0.62f);
            }
        }
        rule(cs, y - 4);
        if (marks.stampRow() == line.row()) {
            stamp(cs, x[style.columns().indexOf(Col.SN)] - 10, y - 14);
        }
    }

    private static boolean byHand(Col col) {
        return col == Col.SN || col == Col.CSN || col == Col.LIMIT || col == Col.REM;
    }

    static String value(Line line, Col col, Style style) {
        Limit cycles = limit(line, "CYCLES");
        Limit days = limit(line, "CALENDAR_DAYS");
        return switch (col) {
            case NUM -> String.valueOf(line.row());
            case MODULE -> line.module();
            case DESC -> line.description();
            case PN -> line.partNumber();
            case SN -> line.serialNumber();
            // Decoys: believable figures derived from the real ones, never equal to them
            case PART_TSN -> style.number(cycles.used().multiply(new BigDecimal("1.9")).setScale(0, java.math.RoundingMode.DOWN));
            case CSO -> style.number(cycles.used().subtract(BigDecimal.valueOf(1800L + line.row() * 37L)));
            case CSN -> style.number(cycles.used());
            case LIMIT -> style.number(cycles.limit());
            case REM -> style.number(cycles.remainingStated());
            case DAY_LIMIT -> days == null ? "-" : style.number(days.limit());
            case START -> days == null ? "-" : style.date(days.startDate());
            case DAYS -> days == null ? "-" : style.number(days.used());
            case DAY_REM -> days == null ? "-" : style.number(days.remainingStated());
        };
    }

    private static Limit limit(Line line, String unit) {
        return line.limits().stream().filter(l -> l.unit().equals(unit)).findFirst().orElse(null);
    }

    /** Columns as wide as their widest value, with the spare width shared between them. */
    private static float[] columnPositions(List<Line> lines, Style style) throws IOException {
        int n = style.columns().size();
        float[] widths = new float[n];
        float total = 0;
        for (int i = 0; i < n; i++) {
            Col col = style.columns().get(i);
            Set<String> values = new LinkedHashSet<>();
            lines.forEach(l -> values.add(value(l, col, style)));
            widths[i] = width(BOLD, style.fontSize(), col.heading);
            for (String v : values) {
                widths[i] = Math.max(widths[i], style.handwritten() && byHand(col)
                        ? Handwriting.width(v, style.fontSize() + 3) : width(REGULAR, style.fontSize(), v));
            }
            total += widths[i];
        }
        float gap = (SIZE.getWidth() - 2 * MARGIN - total) / (n - 1);
        if (gap < 4) {
            throw new IllegalStateException("Columns do not fit on the page");
        }
        float[] x = new float[n];
        float at = MARGIN;
        for (int i = 0; i < n; i++) {
            x[i] = at;
            at += widths[i] + Math.min(gap, 40);
        }
        return x;
    }

    private static void hand(PDPageContentStream cs, String s, float x, float y, float size, Random random)
            throws IOException {
        cs.setStrokingColor(INK);
        Handwriting.write(cs, s.replace(",", ""), x, y, size, random);
        cs.setStrokingColor(Color.BLACK);
    }

    private static void blot(PDPageContentStream cs, float cx, float cy, float r) throws IOException {
        float k = 0.55f * r;
        cs.setNonStrokingColor(new Color(20, 20, 30));
        cs.moveTo(cx - r, cy);
        cs.curveTo(cx - r, cy + k * 1.2f, cx - k, cy + r * 1.3f, cx, cy + r * 1.1f);
        cs.curveTo(cx + k, cy + r, cx + r * 0.9f, cy + k, cx + r * 0.9f, cy);
        cs.curveTo(cx + r, cy - k, cx + k, cy - r * 1.2f, cx, cy - r);
        cs.curveTo(cx - k, cy - r, cx - r, cy - k, cx - r, cy);
        cs.fill();
        cs.setNonStrokingColor(Color.BLACK);
    }

    private static void stamp(PDPageContentStream cs, float x, float y) throws IOException {
        cs.saveGraphicsState();
        cs.transform(Matrix.getRotateInstance(Math.toRadians(9), x, y));
        Color red = new Color(190, 40, 40);
        cs.setStrokingColor(red);
        cs.setNonStrokingColor(red);
        cs.setLineWidth(1.6f);
        cs.addRect(0, 0, 150, 34);
        cs.stroke();
        cs.beginText();
        cs.setFont(BOLD, 19);
        cs.newLineAtOffset(9, 11);
        cs.showText("DEMO COPY");
        cs.endText();
        cs.restoreGraphicsState();
    }

    private static void rule(PDPageContentStream cs, float y) throws IOException {
        cs.setLineWidth(0.3f);
        cs.moveTo(MARGIN, y);
        cs.lineTo(SIZE.getWidth() - MARGIN, y);
        cs.stroke();
    }

    private static void print(PDPageContentStream cs, PDType1Font font, float size, float x, float y, String s)
            throws IOException {
        cs.beginText();
        cs.setFont(font, size);
        cs.newLineAtOffset(x, y);
        cs.showText(s);
        cs.endText();
    }

    private static float width(PDType1Font font, float size, String s) throws IOException {
        return font.getStringWidth(s) / 1000 * size;
    }
}
