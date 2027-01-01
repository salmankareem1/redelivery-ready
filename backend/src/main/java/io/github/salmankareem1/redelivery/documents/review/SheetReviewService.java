package io.github.salmankareem1.redelivery.documents.review;

import io.github.salmankareem1.redelivery.documents.DocumentRepository;
import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpLimitRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import io.github.salmankareem1.redelivery.parts.SheetReviewStatus;
import io.github.salmankareem1.redelivery.parts.ValidationStatus;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * The person's gate between AI reading and the rules engine: shows what was read and records whether it is
 * accepted or rejected. Values can't be edited here; a wrong reading is rejected and the document read again.
 */
@Service
public class SheetReviewService {

    private final LlpStatusSheetRepository sheets;
    private final LlpRecordRepository records;
    private final LlpLimitRepository limits;
    private final DocumentRepository documents;

    public SheetReviewService(LlpStatusSheetRepository sheets, LlpRecordRepository records,
                              LlpLimitRepository limits, DocumentRepository documents) {
        this.sheets = sheets;
        this.records = records;
        this.limits = limits;
        this.documents = documents;
    }

    /** The latest sheet read from a document. */
    @Transactional(readOnly = true)
    public SheetView forDocument(Long documentId) {
        if (!documents.existsById(documentId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No document with id " + documentId);
        }
        return view(sheets.findFirstByDocumentIdOrderByIdDesc(documentId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "No sheet has been read from document " + documentId + " yet")));
    }

    /**
     * Accepting lets the rules engine use the sheet, so every flagged line must have been checked against the
     * document first. Enforced here, not only on the page.
     */
    @Transactional
    public SheetView accept(Long id, SheetReviewRequest review) {
        LlpStatusSheet sheet = awaitingReview(id);
        Set<Long> checked = review.checkedLineIds() == null ? Set.of() : new HashSet<>(review.checkedLineIds());
        List<Integer> unchecked = records.findByStatusSheetIdOrderByIdAsc(id).stream()
                .filter(l -> l.getValidationStatus() != ValidationStatus.VALID && !checked.contains(l.getId()))
                .map(LlpRecord::getSourceLine).toList();
        if (!unchecked.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, unchecked.size() + " flagged line(s) have not "
                    + "been checked against the document: row " + unchecked.stream()
                    .map(r -> r == null ? "unknown" : r.toString()).collect(Collectors.joining(", ")));
        }
        sheet.accept(review.reviewedBy(), blankToNull(review.note()));
        return view(sheet);
    }

    @Transactional
    public SheetView reject(Long id, SheetReviewRequest review) {
        if (blankToNull(review.note()) == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A note is required to reject a sheet");
        }
        LlpStatusSheet sheet = awaitingReview(id);
        sheet.reject(review.reviewedBy(), review.note().strip());
        return view(sheet);
    }

    /** Locks the sheet, so two people deciding at once can't overwrite each other. A decision is final. */
    private LlpStatusSheet awaitingReview(Long id) {
        LlpStatusSheet sheet = sheets.findByIdForUpdate(id).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "No sheet with id " + id));
        if (sheet.getReviewStatus() != SheetReviewStatus.AWAITING_REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Sheet " + id + " was already reviewed: " + sheet.getReviewStatus());
        }
        return sheet;
    }

    private SheetView view(LlpStatusSheet sheet) {
        List<LlpRecord> lines = records.findByStatusSheetIdOrderByIdAsc(sheet.getId());
        Map<Long, List<LlpLimit>> byLine = limits.findByLlpRecordIdIn(lines.stream().map(LlpRecord::getId).toList())
                .stream().collect(Collectors.groupingBy(l -> l.getLlpRecord().getId()));
        return SheetView.of(sheet, lines, byLine);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.strip();
    }
}
