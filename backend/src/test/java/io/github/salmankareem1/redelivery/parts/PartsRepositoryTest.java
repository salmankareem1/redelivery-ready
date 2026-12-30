package io.github.salmankareem1.redelivery.parts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.github.salmankareem1.redelivery.RepositoryTest;
import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

/**
 * Repository tests for assets, status sheets, LLP lines and limits, against the real schema and
 * the synthetic seed data from V2 (3 aircraft, 6 engines, 12 sheets, 60 lines, 60 limits).
 */
@RepositoryTest
class PartsRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private AircraftRepository aircraftRepository;
    @Autowired private AssetRepository assetRepository;
    @Autowired private LlpStatusSheetRepository sheetRepository;
    @Autowired private LlpRecordRepository recordRepository;
    @Autowired private LlpLimitRepository limitRepository;

    // ---------------------------------------------------------------- seed data

    @Test
    void seedDataHasExpectedCounts() {
        assertThat(aircraftRepository.count()).isEqualTo(3);
        assertThat(assetRepository.count()).isEqualTo(6);
        assertThat(sheetRepository.count()).isEqualTo(12);
        assertThat(recordRepository.count()).isEqualTo(60);
        assertThat(limitRepository.count()).isEqualTo(60);
    }

    @Test
    void seedAircraftSerialNumbersAreObviouslyFictional() {
        // Real Airbus MSNs are purely numeric; synthetic-data rule: never one that could be real (V5).
        assertThat(aircraftRepository.findAll()).extracting(Aircraft::getMsn)
                .containsExactlyInAnyOrder("DEMO-9001", "DEMO-9002", "DEMO-9003")
                .allSatisfy(msn -> assertThat(msn).doesNotContainPattern("^\\d+$"));
    }

    @Test
    void aircraftHasColumnsAddedByV2() {
        Aircraft aircraft = aircraftRepository.findByMsn("DEMO-9002").orElseThrow();

        assertThat(aircraft.getModel()).isEqualTo("A320-200");
        assertThat(aircraft.getYearOfManufacture()).isEqualTo(2014);
        assertThat(aircraft.getLeaseStartDate()).isEqualTo(LocalDate.of(2015, 10, 1));
    }

    // ---------------------------------------------------------------- AssetRepository

    @Test
    void findsAnAircraftsEnginesInPositionOrder() {
        Aircraft aircraft = aircraftRepository.findByMsn("DEMO-9001").orElseThrow();

        List<Asset> engines = assetRepository.findByAircraftIdOrderByPositionAsc(aircraft.getId());

        assertThat(engines).extracting(Asset::getPosition)
                .containsExactly(AssetPosition.ENG1, AssetPosition.ENG2);
        assertThat(engines).extracting(Asset::getSerialNumber)
                .containsExactly("ESN-DEMO-001", "ESN-DEMO-002");
    }

    @Test
    void findsAssetByTypeAndSerialNumber() {
        assertThat(assetRepository.findByAssetTypeAndSerialNumber(AssetType.ENGINE, "ESN-DEMO-004")).isPresent();
    }

    @Test
    void doesNotFindAssetWhenTypeDoesNotMatch() {
        assertThat(assetRepository.findByAssetTypeAndSerialNumber(AssetType.APU, "ESN-DEMO-004")).isEmpty();
    }

    @Test
    void offWingAssetHasNoAircraftAndNoPosition() {
        Asset spare = assetRepository.saveAndFlush(new Asset(null, AssetType.ENGINE, null,
                "Demo Engine Works", "DEMO-ENG-A", "DEMO-27K", "ESN-DEMO-SPARE", 2015));
        em.clear();

        Asset reloaded = assetRepository.findById(spare.getId()).orElseThrow();
        assertThat(reloaded.getAircraft()).isNull();
        assertThat(reloaded.getPosition()).isNull();
    }

    // ---------------------------------------------------------------- LlpStatusSheetRepository

    @Test
    void findsLastAcceptedAndCurrentSheetForAnEngine() {
        Asset engine = engine("ESN-DEMO-001");

        LlpStatusSheet accepted = sheetRepository
                .findFirstByAssetIdAndSheetKindOrderByAsOfDateDesc(engine.getId(), SheetKind.LAST_ACCEPTED).orElseThrow();
        LlpStatusSheet current = sheetRepository
                .findFirstByAssetIdAndSheetKindOrderByAsOfDateDesc(engine.getId(), SheetKind.CURRENT).orElseThrow();

        assertThat(accepted.getAsOfDate()).isEqualTo(LocalDate.of(2025, 6, 30));
        assertThat(accepted.getAssetCsn()).isEqualTo(14200);
        assertThat(current.getAsOfDate()).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(current.getAssetCsn()).isEqualTo(15650);
        assertThat(current.getAssetTsn()).isEqualByComparingTo("29890.25");
        assertThat(current.getDocumentId()).isNull();   // seed sheets have no source document
        assertThat(current.getCreatedAt()).isNotNull();
    }

    @Test
    void picksTheNewestSheetWhenAnAssetHasSeveralOfTheSameKind() {
        Asset engine = engine("ESN-DEMO-002");
        sheetRepository.saveAndFlush(new LlpStatusSheet(engine, null, LocalDate.of(2026, 3, 31),
                SheetKind.LAST_ACCEPTED, null, 14900, null));

        LlpStatusSheet latest = sheetRepository
                .findFirstByAssetIdAndSheetKindOrderByAsOfDateDesc(engine.getId(), SheetKind.LAST_ACCEPTED).orElseThrow();

        assertThat(latest.getAsOfDate()).isEqualTo(LocalDate.of(2026, 3, 31));
    }

    @Test
    void findsNoSheetForAnAssetThatHasNone() {
        Asset spare = assetRepository.saveAndFlush(new Asset(null, AssetType.ENGINE, null,
                "Demo Engine Works", "DEMO-ENG-A", null, "ESN-DEMO-NOSHEET", null));

        assertThat(sheetRepository.findFirstByAssetIdAndSheetKindOrderByAsOfDateDesc(
                spare.getId(), SheetKind.LAST_ACCEPTED)).isEmpty();
        assertThat(sheetRepository.findByAssetIdOrderByAsOfDateAsc(spare.getId())).isEmpty();
    }

    @Test
    void listsAnAssetsSheetsOldestFirst() {
        List<LlpStatusSheet> sheets = sheetRepository.findByAssetIdOrderByAsOfDateAsc(engine("ESN-DEMO-003").getId());

        assertThat(sheets).extracting(LlpStatusSheet::getSheetKind)
                .containsExactly(SheetKind.LAST_ACCEPTED, SheetKind.CURRENT);
    }

    // ---------------------------------------------------------------- LlpRecordRepository

    @Test
    void eachSeedSheetHasFiveValidLlpLines() {
        LlpStatusSheet sheet = sheet("ESN-DEMO-005", SheetKind.LAST_ACCEPTED);

        List<LlpRecord> lines = recordRepository.findByStatusSheetIdOrderByIdAsc(sheet.getId());

        assertThat(lines).hasSize(5);
        assertThat(lines).extracting(LlpRecord::getPartNumber).containsExactly(
                "DEMO-FAN-D1", "DEMO-HPC-S12", "DEMO-HPT-D1", "DEMO-LPT-D1", "DEMO-LPT-SH");
        assertThat(lines).allSatisfy(line ->
                assertThat(line.getValidationStatus()).isEqualTo(ValidationStatus.VALID));
    }

    @Test
    void plantedSwappedPartIsOnlyOnTheCurrentSheetOfEngine001() {
        assertThat(serialOf("ESN-DEMO-001", SheetKind.LAST_ACCEPTED, "DEMO-HPT-D1")).isEqualTo("SN-DEMO-001-3");
        assertThat(serialOf("ESN-DEMO-001", SheetKind.CURRENT, "DEMO-HPT-D1")).isEqualTo("SN-DEMO-777-3");
        // Not planted on another engine:
        assertThat(serialOf("ESN-DEMO-002", SheetKind.CURRENT, "DEMO-HPT-D1")).isEqualTo("SN-DEMO-002-3");
    }

    @Test
    void newLlpLineStartsPendingAndCanBeMarkedForReview() {
        LlpRecord line = new LlpRecord(sheet("ESN-DEMO-006", SheetKind.CURRENT),
                "DEMO-FAN-D1", "SN-DEMO-006-9", "Fan disk", "FAN/LPC");
        line.setSource(3, 14, new BigDecimal("0.62"));
        recordRepository.saveAndFlush(line);
        assertThat(line.getValidationStatus()).isEqualTo(ValidationStatus.PENDING);

        line.markNeedsReview("Serial number partly unreadable");
        recordRepository.saveAndFlush(line);
        em.clear();

        LlpRecord reloaded = recordRepository.findById(line.getId()).orElseThrow();
        assertThat(reloaded.getValidationStatus()).isEqualTo(ValidationStatus.NEEDS_REVIEW);
        assertThat(reloaded.getValidationNote()).isEqualTo("Serial number partly unreadable");
        assertThat(reloaded.getSourcePage()).isEqualTo(3);
        assertThat(reloaded.getAiConfidence()).isEqualByComparingTo("0.62");
        assertThat(recordRepository.findByValidationStatus(ValidationStatus.NEEDS_REVIEW))
                .extracting(LlpRecord::getId).containsExactly(line.getId());
    }

    // ---------------------------------------------------------------- LlpLimitRepository

    @Test
    void seedLimitsAreCyclesAndConsistentExceptThePlantedOne() {
        LlpRecord line = record("ESN-DEMO-003", SheetKind.CURRENT, "DEMO-LPT-D1");
        LlpLimit limit = limitRepository.findByLlpRecordId(line.getId()).get(0);

        assertThat(limit.getLimitUnit()).isEqualTo(LimitUnit.CYCLES);
        assertThat(limit.getLimitValue()).isEqualByComparingTo("25000");
        assertThat(limit.getUsedValue()).isEqualByComparingTo("13480");
        assertThat(limit.getRemainingStated()).isEqualByComparingTo("11520");   // 25000 - 13480
    }

    @Test
    void plantedWrongRemainingLifeIsOnEngine004() {
        LlpLimit limit = limitRepository.findByLlpRecordId(
                record("ESN-DEMO-004", SheetKind.CURRENT, "DEMO-LPT-D1").getId()).get(0);

        BigDecimal calculated = limit.getLimitValue().subtract(limit.getUsedValue());
        assertThat(limit.getRemainingStated()).isEqualByComparingTo(calculated.add(new BigDecimal("1000")));
    }

    @Test
    void anLlpLineCanHaveLimitsInSeveralUnits() {
        LlpRecord line = record("ESN-DEMO-001", SheetKind.CURRENT, "DEMO-FAN-D1");
        limitRepository.saveAndFlush(new LlpLimit(line, LimitUnit.CALENDAR_DAYS, new BigDecimal("10950"),
                null, null, LocalDate.of(2013, 5, 1)));

        List<LlpLimit> limits = limitRepository.findByLlpRecordIdIn(List.of(line.getId()));

        assertThat(limits).extracting(LlpLimit::getLimitUnit)
                .containsExactlyInAnyOrder(LimitUnit.CYCLES, LimitUnit.CALENDAR_DAYS);
    }

    @Test
    void findsLimitsForManyLinesInOneQuery() {
        List<Long> lineIds = recordRepository
                .findByStatusSheetIdOrderByIdAsc(sheet("ESN-DEMO-002", SheetKind.CURRENT).getId())
                .stream().map(LlpRecord::getId).toList();

        assertThat(limitRepository.findByLlpRecordIdIn(lineIds)).hasSize(5);
    }

    // ---------------------------------------------------------------- database rules

    @Test
    void rejectsTwoLimitsInTheSameUnitOnOneLine() {
        LlpRecord line = record("ESN-DEMO-001", SheetKind.CURRENT, "DEMO-FAN-D1");   // already has CYCLES

        assertThatThrownBy(() -> limitRepository.saveAndFlush(new LlpLimit(line, LimitUnit.CYCLES,
                new BigDecimal("1"), null, null, null)))
                .hasMessageContaining("uq_limit_unit");
    }

    @Test
    void rejectsAnEngineInALandingGearPosition() {
        Aircraft aircraft = aircraftRepository.findByMsn("DEMO-9003").orElseThrow();

        assertThatThrownBy(() -> assetRepository.saveAndFlush(new Asset(aircraft, AssetType.ENGINE,
                AssetPosition.NLG, "Demo Engine Works", "DEMO-ENG-A", null, "ESN-DEMO-WRONG", null)))
                .hasMessageContaining("ck_asset_position");
    }

    @Test
    void rejectsASecondAssetInAnOccupiedPosition() {
        Aircraft aircraft = aircraftRepository.findByMsn("DEMO-9001").orElseThrow();   // ENG1 is ESN-DEMO-001

        assertThatThrownBy(() -> assetRepository.saveAndFlush(new Asset(aircraft, AssetType.ENGINE,
                AssetPosition.ENG1, "Demo Engine Works", "DEMO-ENG-A", null, "ESN-DEMO-EXTRA", null)))
                .hasMessageContaining("uq_asset_position");
    }

    @Test
    void storesBadDocumentDataAsStatedInsteadOfRejectingIt() {
        LlpStatusSheet sheet = sheet("ESN-DEMO-006", SheetKind.CURRENT);
        // A line with no serial number, and a duplicate of an existing line on the same sheet.
        LlpRecord noSerial = recordRepository.save(new LlpRecord(sheet, "DEMO-LPT-SH", null, "LPT shaft", "LPT"));
        LlpRecord duplicate = recordRepository.save(new LlpRecord(sheet, "DEMO-FAN-D1", "SN-DEMO-006-1", "Fan disk", "FAN/LPC"));
        // Negative cycles used, and a stated remaining that doesn't add up.
        limitRepository.save(new LlpLimit(noSerial, LimitUnit.CYCLES, new BigDecimal("25000"),
                new BigDecimal("-5"), new BigDecimal("99999"), null));
        recordRepository.flush();
        limitRepository.flush();

        assertThat(recordRepository.findByStatusSheetIdOrderByIdAsc(sheet.getId()))
                .hasSize(7)
                .extracting(LlpRecord::getId).contains(noSerial.getId(), duplicate.getId());
    }

    // ---------------------------------------------------------------- helpers

    private Asset engine(String esn) {
        return assetRepository.findByAssetTypeAndSerialNumber(AssetType.ENGINE, esn).orElseThrow();
    }

    private LlpStatusSheet sheet(String esn, SheetKind kind) {
        return sheetRepository.findFirstByAssetIdAndSheetKindOrderByAsOfDateDesc(engine(esn).getId(), kind).orElseThrow();
    }

    private LlpRecord record(String esn, SheetKind kind, String partNumber) {
        return recordRepository.findByStatusSheetIdOrderByIdAsc(sheet(esn, kind).getId()).stream()
                .filter(r -> partNumber.equals(r.getPartNumber()))
                .findFirst().orElseThrow();
    }

    private String serialOf(String esn, SheetKind kind, String partNumber) {
        return record(esn, kind, partNumber).getSerialNumber();
    }
}
