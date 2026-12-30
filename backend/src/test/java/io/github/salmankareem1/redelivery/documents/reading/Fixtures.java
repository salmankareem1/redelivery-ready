package io.github.salmankareem1.redelivery.documents.reading;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet.Header;
import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet.Limit;
import io.github.salmankareem1.redelivery.documents.reading.ExtractedSheet.Line;
import java.util.ArrayList;
import java.util.List;
import java.util.function.UnaryOperator;

/**
 * Hand-made AI answers for tests (not recordings of real calls). The clean answer is what a perfect reader would
 * return for the synthetic ESN-DEMO-001 CURRENT sheet, including the planted D1 serial SN-DEMO-777-3.
 */
final class Fixtures {

    private Fixtures() {
    }

    static ExtractedSheet esn001Current() {
        return new ExtractedSheet(
                new Header("ESN-DEMO-001", "DEMO-ENG-A", "2026-11-30", "29,890.25", "15,650", "DEMO-27K"),
                List.of(
                        line(1, "DEMO-FAN-D1", "SN-DEMO-001-1", "Fan disk", "FAN/LPC", "30000", "15,650", "14,350"),
                        line(2, "DEMO-HPC-S12", "SN-DEMO-001-2", "HPC stage 1-2 spool", "HPC", "20000", "7650", "12350"),
                        line(3, "DEMO-HPT-D1", "SN-DEMO-777-3", "HPT stage 1 disk", "HPT", "20000", "7650", "12350"),
                        line(4, "DEMO-LPT-D1", "SN-DEMO-001-4", "LPT stage 1 disk", "LPT", "25000", "15650", "9350"),
                        line(5, "DEMO-LPT-SH", "SN-DEMO-001-5", "LPT shaft", "LPT", "25000", "15650", "9350")),
                List.of());
    }

    static Line line(int row, String pn, String sn, String description, String module, String limit, String used,
                     String remaining) {
        return new Line(1, row, pn, sn, description, module,
                List.of(new Limit("CYCLES", limit, used, remaining, "")), 0.98, "");
    }

    static ExtractedSheet withHeader(ExtractedSheet s, Header header) {
        return new ExtractedSheet(header, s.lines(), s.readingNotes());
    }

    static ExtractedSheet withLine(ExtractedSheet s, int row, UnaryOperator<Line> change) {
        List<Line> lines = new ArrayList<>(s.lines());
        lines.set(row - 1, change.apply(lines.get(row - 1)));
        return new ExtractedSheet(s.header(), lines, s.readingNotes());
    }

    static ExtractedSheet withLines(ExtractedSheet s, List<Line> lines) {
        return new ExtractedSheet(s.header(), lines, s.readingNotes());
    }

    static ExtractedSheet withNotes(ExtractedSheet s, List<String> notes) {
        return new ExtractedSheet(s.header(), s.lines(), notes);
    }

    static Line confidence(Line l, double c) {
        return new Line(l.page(), l.row(), l.partNumber(), l.serialNumber(), l.description(), l.module(), l.limits(), c, l.note());
    }

    static Line note(Line l, String note) {
        return new Line(l.page(), l.row(), l.partNumber(), l.serialNumber(), l.description(), l.module(), l.limits(), l.confidence(), note);
    }

    static Line limits(Line l, List<Limit> limits) {
        return new Line(l.page(), l.row(), l.partNumber(), l.serialNumber(), l.description(), l.module(), limits, l.confidence(), l.note());
    }

    static Line partNumber(Line l, String pn) {
        return new Line(l.page(), l.row(), pn, l.serialNumber(), l.description(), l.module(), l.limits(), l.confidence(), l.note());
    }

    static String json(ExtractedSheet s) {
        try {
            return new ObjectMapper().writeValueAsString(s);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
