package io.github.salmankareem1.redelivery.documents.evaluation;

import io.github.salmankareem1.redelivery.documents.reading.PriorSheet;
import io.github.salmankareem1.redelivery.documents.synthetic.ExpectedSheet;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The accepted sheets the app would compare a reading with. In the seed data every sheet is accepted, so for one
 * document these are the engine's other sheets; the validator itself picks the latest one dated before it.
 * Built from the answer files, which hold exactly what is in the seed data.
 */
final class AcceptedSheets {

    private AcceptedSheets() {
    }

    static List<PriorSheet> forDocument(ExpectedSheet document, List<ExpectedSheet> all) {
        String engine = document.header().engineSerialNumber();
        Map<String, PriorSheet> distinct = new LinkedHashMap<>();
        for (ExpectedSheet e : all) {
            if (e.header().engineSerialNumber().equals(engine)) {
                distinct.putIfAbsent(e.sheetKind() + e.header().asOfDate(), of(e));
            }
        }
        return new ArrayList<>(distinct.values());
    }

    static PriorSheet of(ExpectedSheet e) {
        List<PriorSheet.Part> parts = new ArrayList<>();
        for (ExpectedSheet.Line l : e.lines()) {
            BigDecimal cycles = l.limits().stream().filter(x -> x.unit().equals("CYCLES"))
                    .map(ExpectedSheet.Limit::used).findFirst().orElse(null);
            parts.add(new PriorSheet.Part(l.partNumber(), l.serialNumber(), cycles));
        }
        return new PriorSheet(LocalDate.parse(e.header().asOfDate()), e.header().engineCsn(), parts);
    }
}
