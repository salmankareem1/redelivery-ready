package io.github.salmankareem1.redelivery.documents.synthetic;

import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocumentGenerator.Generated;
import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpLimitRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import java.io.IOException;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Builds the synthetic document set (with answers) from the seed sheets in the database. */
public final class SyntheticDocuments {

    private SyntheticDocuments() {
    }

    public static List<Generated> fromSeed(LlpStatusSheetRepository sheetRepository,
                                          LlpRecordRepository recordRepository,
                                          LlpLimitRepository limitRepository) throws IOException {
        List<LlpStatusSheet> sheets = sheetRepository.findAll().stream()
                .filter(s -> s.getExtractionId() == null)   // seed sheets only, never ones read by AI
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
        return SyntheticDocumentGenerator.generate(sheets, lines, limits);
    }
}
