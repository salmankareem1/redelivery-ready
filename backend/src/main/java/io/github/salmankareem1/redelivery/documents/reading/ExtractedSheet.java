package io.github.salmankareem1.redelivery.documents.reading;

import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;

/**
 * What the AI is asked to return for one LLP status sheet: a transcription, not an interpretation.
 * Values are text exactly as printed; Java parses and checks them ({@link ExtractionValidator}).
 * An empty string means "not printed on the sheet".
 */
public record ExtractedSheet(
        Header header,
        @JsonPropertyDescription("Every LLP line on the sheet, in the order printed, across all pages.")
        List<Line> lines,
        @JsonPropertyDescription("Anything about the whole document a reviewer should know (unreadable areas, "
                + "missing pages, values that do not fit the layout). Empty list if nothing.")
        List<String> readingNotes) {

    public record Header(
            @JsonPropertyDescription("Engine (or other asset) serial number exactly as printed.")
            String engineSerialNumber,
            @JsonPropertyDescription("Engine model exactly as printed, or empty.")
            String engineModel,
            @JsonPropertyDescription("The date the status applies to, as YYYY-MM-DD. Empty if not printed.")
            String asOfDate,
            @JsonPropertyDescription("Engine total time since new in hours, as printed (digits as shown), or empty.")
            String engineTsn,
            @JsonPropertyDescription("Engine total cycles since new, as printed, or empty.")
            String engineCsn,
            @JsonPropertyDescription("Thrust rating as printed, or empty.")
            String thrustRating) {
    }

    public record Line(
            @JsonPropertyDescription("1-based page the line is printed on.")
            Integer page,
            @JsonPropertyDescription("1-based position of the line in the sheet's list of parts, counted across pages.")
            Integer row,
            String partNumber,
            String serialNumber,
            String description,
            String module,
            @JsonPropertyDescription("One entry per life limit shown for this part.")
            List<Limit> limits,
            @JsonPropertyDescription("How sure you are that every value on this line is transcribed exactly, "
                    + "from 0.0 to 1.0.")
            Double confidence,
            @JsonPropertyDescription("Empty if the line is clean. Otherwise say what a reviewer must check: "
                    + "a hand correction, a struck-through value, a smudged or ambiguous character.")
            String note) {
    }

    public record Limit(
            @JsonPropertyDescription("CYCLES, HOURS, LANDINGS or CALENDAR_DAYS: the unit the limit is counted in.")
            String unit,
            @JsonPropertyDescription("The life limit, as printed.")
            String limit,
            @JsonPropertyDescription("The amount used (e.g. cycles since new), as printed, or empty.")
            String used,
            @JsonPropertyDescription("The remaining life as printed, or empty. Never calculate it yourself.")
            String remaining,
            @JsonPropertyDescription("CALENDAR_DAYS limits only: start date as YYYY-MM-DD, otherwise empty.")
            String startDate) {
    }
}
