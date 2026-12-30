package io.github.salmankareem1.redelivery.findings;

import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import java.util.Comparator;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Lists findings and records a reviewer's decision. Never creates, edits or deletes a finding's content. */
@Service
public class FindingService {

    /** Most severe first, then oldest first. */
    static final Comparator<Finding> SEVERITY_THEN_AGE = Comparator
            .comparing(Finding::getSeverity, Comparator.reverseOrder())
            .thenComparing(Finding::getCreatedAt, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Finding::getId, Comparator.nullsLast(Comparator.naturalOrder()));

    private final FindingRepository findings;
    private final AircraftRepository aircraft;

    public FindingService(FindingRepository findings, AircraftRepository aircraft) {
        this.findings = findings;
        this.aircraft = aircraft;
    }

    /** @param status only findings with this status, or all when null */
    @Transactional(readOnly = true)
    public List<FindingView> listForAircraft(String msn, FindingStatus status) {
        Aircraft a = aircraft.findByMsn(msn)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No aircraft with MSN " + msn));
        List<Finding> found = status == null
                ? findings.findByAircraftIdOrderByCreatedAtAsc(a.getId())
                : findings.findByAircraftIdAndStatusOrderByCreatedAtAsc(a.getId(), status);
        return found.stream().sorted(SEVERITY_THEN_AGE).map(FindingView::of).toList();
    }

    @Transactional
    public FindingView confirm(Long id, ReviewRequest review) {
        Finding f = get(id);
        guardOpen(f);
        f.confirm(review.reviewedBy().strip(), review.reviewerRole(), review.note());
        return FindingView.of(f);
    }

    /** Dismissing needs a reason: the next reviewer must be able to see why it was not a real discrepancy. */
    @Transactional
    public FindingView dismiss(Long id, ReviewRequest review) {
        if (review.note() == null || review.note().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A note is required to dismiss a finding");
        }
        Finding f = get(id);
        guardOpen(f);
        f.dismiss(review.reviewedBy().strip(), review.reviewerRole(), review.note());
        return FindingView.of(f);
    }

    /** Locked for the rest of the transaction; see {@link FindingRepository#findByIdForUpdate}. */
    private Finding get(Long id) {
        return findings.findByIdForUpdate(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No finding with id " + id));
    }

    /** A decision is final: changing it would need a new, deliberate workflow, not an overwrite. */
    private static void guardOpen(Finding f) {
        if (f.getStatus() != FindingStatus.OPEN) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Finding " + f.getId() + " was already reviewed: " + f.getStatus());
        }
    }
}
