package io.github.salmankareem1.redelivery.findings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.salmankareem1.redelivery.RepositoryTest;
import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import io.github.salmankareem1.redelivery.parts.AssetType;
import io.github.salmankareem1.redelivery.parts.LlpRecord;
import io.github.salmankareem1.redelivery.parts.LlpRecordRepository;
import io.github.salmankareem1.redelivery.parts.LlpStatusSheetRepository;
import io.github.salmankareem1.redelivery.parts.SheetKind;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

@RepositoryTest
class FindingRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private AircraftRepository aircraftRepository;
    @Autowired private AssetRepository assetRepository;
    @Autowired private LlpStatusSheetRepository sheetRepository;
    @Autowired private LlpRecordRepository recordRepository;
    @Autowired private FindingRepository findingRepository;

    private Aircraft aircraft;
    private Asset engine;
    private LlpRecord currentLine;
    private LlpRecord acceptedLine;

    @BeforeEach
    void setUp() {
        aircraft = aircraftRepository.findByMsn("DEMO-9001").orElseThrow();
        engine = assetRepository.findByAssetTypeAndSerialNumber(AssetType.ENGINE, "ESN-DEMO-001").orElseThrow();
        currentLine = hptDisk(SheetKind.CURRENT);
        acceptedLine = hptDisk(SheetKind.LAST_ACCEPTED);
    }

    @Test
    void savesAFindingWithBothSidesAndJsonEvidence() {
        Finding saved = findingRepository.saveAndFlush(swappedPartFinding("fp-1"));
        em.clear();

        Finding reloaded = findingRepository.findById(saved.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(FindingStatus.OPEN);
        assertThat(reloaded.getCreatedAt()).isNotNull();
        assertThat(reloaded.getCurrentLlpRecord().getSerialNumber()).isEqualTo("SN-DEMO-777-3");
        assertThat(reloaded.getAcceptedLlpRecord().getSerialNumber()).isEqualTo("SN-DEMO-001-3");
        assertThat(reloaded.getEvidence())
                .containsEntry("acceptedSerial", "SN-DEMO-001-3")
                .containsEntry("currentSerial", "SN-DEMO-777-3")
                .containsEntry("page", 2);
    }

    @Test
    void findingCanHaveOnlyOneSide() {
        // e.g. a part on the accepted sheet that is missing from the current one
        Finding missing = new Finding(aircraft, engine, null, acceptedLine, "LLP_MISSING", Severity.CRITICAL,
                "Part missing from current sheet", null, "fp-missing");

        Finding saved = findingRepository.saveAndFlush(missing);

        assertThat(saved.getCurrentLlpRecord()).isNull();
        assertThat(saved.getEvidence()).isEmpty();
    }

    @Test
    void knowsWhetherAFingerprintAlreadyExists() {
        findingRepository.saveAndFlush(swappedPartFinding("fp-1"));

        assertThat(findingRepository.existsByFingerprint("fp-1")).isTrue();
        assertThat(findingRepository.existsByFingerprint("fp-2")).isFalse();
    }

    @Test
    void rejectsTheSameFingerprintTwiceEvenAfterReview() {
        Finding first = findingRepository.saveAndFlush(swappedPartFinding("fp-1"));
        first.dismiss("records.reviewer", "Records specialist", "Serial re-marked, paperwork on file");
        findingRepository.saveAndFlush(first);

        assertThatThrownBy(() -> findingRepository.saveAndFlush(swappedPartFinding("fp-1")))
                .hasMessageContaining("uq_finding_fingerprint");
    }

    @Test
    void confirmingRecordsWhoReviewedItAndWhen() {
        Finding finding = findingRepository.saveAndFlush(swappedPartFinding("fp-1"));

        finding.confirm("records.reviewer", "Records specialist", "No shop visit explains the new serial");
        findingRepository.saveAndFlush(finding);
        em.clear();

        Finding reloaded = findingRepository.findById(finding.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(FindingStatus.CONFIRMED);
        assertThat(reloaded.getReviewedBy()).isEqualTo("records.reviewer");
        assertThat(reloaded.getReviewerRole()).isEqualTo("Records specialist");
        assertThat(reloaded.getReviewedAt()).isNotNull();
    }

    @Test
    void aFindingCannotBeReviewedTwice() {
        Finding finding = swappedPartFinding("fp-1");
        finding.confirm("records.reviewer", "Records specialist", null);

        assertThatThrownBy(() -> finding.dismiss("someone.else", "Manager", null))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aReviewNeedsAReviewer() {
        Finding finding = swappedPartFinding("fp-1");

        assertThatThrownBy(() -> finding.confirm(null, "Records specialist", null))
                .isInstanceOf(NullPointerException.class);
        assertThat(finding.getStatus()).isEqualTo(FindingStatus.OPEN);
    }

    @Test
    void listsOnlyOpenFindingsForAnAircraft() {
        Finding open = findingRepository.save(swappedPartFinding("fp-open"));
        Finding reviewed = findingRepository.save(swappedPartFinding("fp-reviewed"));
        reviewed.confirm("records.reviewer", "Records specialist", null);
        findingRepository.flush();

        List<Finding> openFindings = findingRepository
                .findByAircraftIdAndStatusOrderByCreatedAtAsc(aircraft.getId(), FindingStatus.OPEN);

        assertThat(openFindings).extracting(Finding::getId).containsExactly(open.getId());
    }

    @Test
    void listsNoOpenFindingsForAnAircraftWithoutAny() {
        findingRepository.saveAndFlush(swappedPartFinding("fp-1"));   // on DEMO-9001
        Aircraft other = aircraftRepository.findByMsn("DEMO-9003").orElseThrow();

        assertThat(findingRepository.findByAircraftIdAndStatusOrderByCreatedAtAsc(other.getId(), FindingStatus.OPEN))
                .isEmpty();
    }

    private Finding swappedPartFinding(String fingerprint) {
        return new Finding(aircraft, engine, currentLine, acceptedLine, "LLP_SERIAL_CHANGED", Severity.WARNING,
                "HPT stage 1 disk serial number changed without a shop visit",
                Map.of("acceptedSerial", "SN-DEMO-001-3", "currentSerial", "SN-DEMO-777-3", "page", 2),
                fingerprint);
    }

    private LlpRecord hptDisk(SheetKind kind) {
        Long sheetId = sheetRepository.findFirstByAssetIdAndSheetKindOrderByAsOfDateDesc(engine.getId(), kind)
                .orElseThrow().getId();
        return recordRepository.findByStatusSheetIdOrderByIdAsc(sheetId).stream()
                .filter(r -> "DEMO-HPT-D1".equals(r.getPartNumber()))
                .findFirst().orElseThrow();
    }
}
