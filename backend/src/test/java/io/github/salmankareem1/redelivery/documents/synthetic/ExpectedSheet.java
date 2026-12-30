package io.github.salmankareem1.redelivery.documents.synthetic;

import java.math.BigDecimal;
import java.util.List;

/**
 * The known answer for one synthetic document: exactly what a perfect reader would extract.
 * Written next to each document as {@code <document file name>.expected.json}. Fictional data only.
 *
 * @param document   file name of the document this answers
 * @param format     CLEAN_PDF, SCAN_PDF or SCAN_JPEG
 * @param layout     TABLE or BLOCKS
 * @param traps      reading hazards deliberately placed in this document (empty if none)
 * @param sheetKind  CURRENT or LAST_ACCEPTED: given by the uploader, never read from the document
 */
public record ExpectedSheet(
        String document,
        String format,
        String layout,
        List<String> traps,
        String sheetKind,
        Header header,
        List<Line> lines) {

    public record Header(String engineSerialNumber, String engineModel, String asOfDate,
                         BigDecimal engineTsn, Integer engineCsn, String thrustRating) {
    }

    /**
     * @param page         1-based page the line is printed on
     * @param row          1-based row of the line within the sheet's table, counted across pages
     * @param expectReview true when a careful reader should flag the line for a human (e.g. a hand correction)
     */
    public record Line(int page, int row, String partNumber, String serialNumber, String description,
                       String module, List<Limit> limits, boolean expectReview) {
    }

    public record Limit(String unit, BigDecimal limit, BigDecimal used, BigDecimal remainingStated,
                        String startDate) {
    }
}
