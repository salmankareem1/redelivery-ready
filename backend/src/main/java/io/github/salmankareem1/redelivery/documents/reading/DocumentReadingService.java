package io.github.salmankareem1.redelivery.documents.reading;

import io.github.salmankareem1.redelivery.documents.Document;
import io.github.salmankareem1.redelivery.documents.DocumentRepository;
import io.github.salmankareem1.redelivery.documents.DocumentStorage;
import io.github.salmankareem1.redelivery.documents.DocumentStorage.FileKind;
import io.github.salmankareem1.redelivery.documents.DocumentType;
import io.github.salmankareem1.redelivery.documents.DocumentView;
import io.github.salmankareem1.redelivery.documents.Extraction;
import io.github.salmankareem1.redelivery.documents.ExtractionRepository;
import io.github.salmankareem1.redelivery.documents.ExtractionStatus;
import io.github.salmankareem1.redelivery.documents.ReadingStatus;
import io.github.salmankareem1.redelivery.parts.LimitUnit;
import io.github.salmankareem1.redelivery.parts.LlpLimit;
import io.github.salmankareem1.redelivery.parts.LlpLimitRepository;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheet;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import io.github.salmankareem1.redelivery.parts.SheetReviewStatus;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

/**
 * Reads an uploaded status sheet: AI proposes ({@link SheetReader}), code decides ({@link ExtractionValidator}).
 * The result is a new sheet AWAITING_REVIEW, never an edit to an existing one, and the rules engine ignores it until
 * a person accepts it. No database transaction is held open during the AI call.
 */
@Service
public class DocumentReadingService {

    private static final Logger log = LoggerFactory.getLogger(DocumentReadingService.class);

    static final String TURNED_OFF = "Document reading is turned off. To turn it on, set REDELIVERY_AI_ENABLED=true "
            + "and sign in with `ant auth login` (or set ANTHROPIC_API_KEY). Upload synthetic documents only: "
            + "files are sent to Anthropic's API.";

    private final DocumentRepository documents;
    private final ExtractionRepository extractions;
    private final LlpStatusSheetRepository sheets;
    private final LlpRecordRepository records;
    private final LlpLimitRepository limits;
    private final DocumentStorage storage;
    private final SheetReader reader;
    private final ExtractionValidator validator;
    private final ReadingExecutor executor;
    private final TransactionTemplate tx;
    private final boolean enabled;

    public DocumentReadingService(DocumentRepository documents, ExtractionRepository extractions,
                                  LlpStatusSheetRepository sheets, LlpRecordRepository records,
                                  LlpLimitRepository limits, DocumentStorage storage, SheetReader reader,
                                  ExtractionValidator validator, ReadingExecutor executor, TransactionTemplate tx,
                                  @Value("${redelivery.reading.enabled}") boolean enabled) {
        this.documents = documents;
        this.extractions = extractions;
        this.sheets = sheets;
        this.records = records;
        this.limits = limits;
        this.storage = storage;
        this.reader = reader;
        this.validator = validator;
        this.executor = executor;
        this.tx = tx;
        this.enabled = enabled;
    }

    private record Started(DocumentView document, Long extractionId) {
    }

    /** Marks the document READING and starts reading it in the background. Errors here are immediate (404/409/503). */
    public DocumentView start(Long documentId) {
        if (!enabled) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, TURNED_OFF);
        }
        Started started = tx.execute(status -> {
            Document doc = documents.findByIdForUpdate(documentId).orElseThrow(() ->
                    new ResponseStatusException(HttpStatus.NOT_FOUND, "No document with id " + documentId));
            if (doc.getDocumentType() != DocumentType.LLP_STATUS_SHEET) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Only LLP status sheets can be read so far");
            }
            if (doc.getReadingStatus() == ReadingStatus.READING) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Document " + documentId + " is already being read");
            }
            // A rejected reading may be tried again; the rejected sheet stays on record. Anything else is final.
            SheetReviewStatus review = sheets.findFirstByDocumentIdOrderByIdDesc(documentId)
                    .map(LlpStatusSheet::getReviewStatus).orElse(null);
            if (doc.getReadingStatus() == ReadingStatus.READ && review != SheetReviewStatus.REJECTED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Document " + documentId
                        + " has already been read; its sheet is "
                        + (review == SheetReviewStatus.ACCEPTED ? "accepted" : "waiting for review"));
            }
            doc.markReading();
            Extraction extraction = extractions.save(
                    new Extraction(doc, reader.model(), reader.effort(), ReadingPrompt.VERSION));
            return new Started(DocumentView.of(doc), extraction.getId());
        });
        executor.submit(() -> finish(documentId, started.extractionId()));
        return started.document();
    }

    public List<ExtractionView> extractionsOf(Long documentId) {
        return tx.execute(status -> {
            if (!documents.existsById(documentId)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No document with id " + documentId);
            }
            return extractions.findByDocumentIdOrderByStartedAtDesc(documentId).stream()
                    .map(ExtractionView::of).toList();
        });
    }

    private record Input(byte[] bytes, FileKind kind, String assetSerial) {
    }

    /** The background part: call the reader, then validate and store. Any failure ends as FAILED, never stuck. */
    void finish(Long documentId, Long extractionId) {
        try {
            Input input = tx.execute(status -> {
                Document doc = documents.findById(documentId).orElseThrow();
                FileKind kind = FileKind.ofContentType(doc.getContentType()).orElseThrow(() ->
                        new IllegalStateException("Unsupported stored content type " + doc.getContentType()));
                return new Input(storage.read(doc.getStoragePath()), kind, doc.getAsset().getSerialNumber());
            });

            SheetReader.Result result;
            try {
                result = reader.read(input.bytes(), input.kind());
            } catch (SheetReadingException e) {
                SheetReader.Result p = e.partial();
                fail(documentId, extractionId, e.getMessage(), p);
                return;
            }

            tx.executeWithoutResult(status -> {
                Document doc = documents.findById(documentId).orElseThrow();
                Extraction extraction = extractions.findById(extractionId).orElseThrow();
                extraction.succeeded(result.rawOutput(), result.stopReason(), result.inputTokens(),
                        result.outputTokens());
                ValidatedSheet validated = validator.validate(result.rawOutput(), input.assetSerial(),
                        acceptedSheets(doc.getAsset().getId()));
                if (!validated.usable()) {
                    doc.markFailed(validated.documentProblem());
                    return;
                }
                store(doc, extraction, validated);
                doc.markRead();
            });
        } catch (RuntimeException e) {
            log.error("Reading document {} failed unexpectedly", documentId, e);
            fail(documentId, extractionId, "Reading failed unexpectedly (" + e.getClass().getSimpleName()
                    + "); see the server log", null);
        }
    }

    /** The engine's sheets a person has accepted, for the validator's cross-checks. */
    private List<PriorSheet> acceptedSheets(Long assetId) {
        List<PriorSheet> out = new ArrayList<>();
        for (LlpStatusSheet sheet : sheets.findByAssetIdOrderByAsOfDateAsc(assetId)) {
            if (sheet.getReviewStatus() != SheetReviewStatus.ACCEPTED) {
                continue;
            }
            List<LlpRecord> lines = records.findByStatusSheetIdOrderByIdAsc(sheet.getId());
            Map<Long, BigDecimal> cyclesUsed = new HashMap<>();
            if (!lines.isEmpty()) {
                for (LlpLimit limit : limits.findByLlpRecordIdIn(lines.stream().map(LlpRecord::getId).toList())) {
                    if (limit.getLimitUnit() == LimitUnit.CYCLES && limit.getUsedValue() != null) {
                        cyclesUsed.putIfAbsent(limit.getLlpRecord().getId(), limit.getUsedValue());
                    }
                }
            }
            out.add(new PriorSheet(sheet.getAsOfDate(), sheet.getAssetCsn(), lines.stream()
                    .filter(r -> r.getPartNumber() != null && r.getSerialNumber() != null)
                    .map(r -> new PriorSheet.Part(r.getPartNumber(), r.getSerialNumber(), cyclesUsed.get(r.getId())))
                    .toList()));
        }
        return out;
    }

    private void store(Document doc, Extraction extraction, ValidatedSheet v) {
        LlpStatusSheet sheet = sheets.save(LlpStatusSheet.fromExtraction(doc.getAsset(), doc.getId(),
                extraction.getId(), v.asOfDate(), doc.getSheetKind(), v.engineTsn(), v.engineCsn(), v.thrustRating()));
        for (ValidatedSheet.Line line : v.lines()) {
            LlpRecord record = new LlpRecord(sheet, line.partNumber(), line.serialNumber(), line.description(),
                    line.module());
            record.setSource(line.page(), line.row(), line.confidence());
            if (line.valid()) {
                record.markValid();
            } else {
                record.markNeedsReview(line.problemNote());
            }
            records.save(record);
            for (ValidatedSheet.Limit l : line.limits()) {
                limits.save(new LlpLimit(record, l.unit(), l.limit(), l.used(), l.remaining(), l.startDate()));
            }
        }
    }

    private void fail(Long documentId, Long extractionId, String message, SheetReader.Result partial) {
        tx.executeWithoutResult(status -> {
            extractions.findById(extractionId).ifPresent(e -> {
                if (e.getStatus() == ExtractionStatus.RUNNING) {
                    e.failed(message, partial == null ? null : partial.rawOutput(),
                            partial == null ? null : partial.stopReason(),
                            partial == null ? null : partial.inputTokens(),
                            partial == null ? null : partial.outputTokens());
                }
            });
            documents.findById(documentId).ifPresent(d -> d.markFailed(message));
        });
    }

    /** A restart during reading would leave documents stuck in READING: mark them FAILED so they can be retried. */
    @EventListener(ApplicationReadyEvent.class)
    public void failInterruptedReadings() {
        tx.executeWithoutResult(status -> {
            String message = "Reading was interrupted by a restart; start it again";
            extractions.findByStatus(ExtractionStatus.RUNNING)
                    .forEach(e -> e.failed(message, null, null, null, null));
            documents.findByReadingStatus(ReadingStatus.READING).forEach(d -> d.markFailed(message));
        });
    }
}
