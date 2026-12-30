package io.github.salmankareem1.redelivery.rules;

import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/** Builds the JSON evidence stored on a finding: what was compared and where it came from. */
final class Evidence {

    private final Map<String, Object> values = new LinkedHashMap<>();

    static Evidence create() {
        return new Evidence();
    }

    /** Adds a value; null values are left out. Dates are stored as ISO text, numbers as plain numbers. */
    Evidence put(String key, Object value) {
        if (value instanceof LocalDate date) {
            values.put(key, date.toString());
        } else if (value instanceof BigDecimal number) {
            BigDecimal n = number.stripTrailingZeros();   // 12020.00 -> 12020, 0.50 -> 0.5
            values.put(key, n.scale() <= 0 ? n.toBigIntegerExact() : n);
        } else if (value instanceof Enum<?> e) {
            values.put(key, e.name());
        } else if (value != null) {
            values.put(key, value);
        }
        return this;
    }

    /** Part number, serial, module and source location of a line, with keys prefixed (e.g. "current"). */
    Evidence line(String prefix, LlpRecord line) {
        if (line == null) {
            return this;
        }
        LlpStatusSheet sheet = line.getStatusSheet();
        return put(prefix + "SheetDate", sheet == null ? null : sheet.getAsOfDate())
                .put(prefix + "DocumentId", sheet == null ? null : sheet.getDocumentId())
                .put(prefix + "PartNumber", line.getPartNumber())
                .put(prefix + "SerialNumber", line.getSerialNumber())
                .put(prefix + "Module", line.getModule())
                .put(prefix + "SourcePage", line.getSourcePage())
                .put(prefix + "SourceLine", line.getSourceLine());
    }

    /** A number for a message: 12020.00 -> "12020", 1234.50 -> "1234.5". */
    static String num(BigDecimal value) {
        return value == null ? "?" : value.stripTrailingZeros().toPlainString();
    }

    Map<String, Object> toMap() {
        return values;
    }
}
