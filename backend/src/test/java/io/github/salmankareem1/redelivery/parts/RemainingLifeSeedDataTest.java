package io.github.salmankareem1.redelivery.parts;

import static org.assertj.core.api.Assertions.assertThat;

import io.github.salmankareem1.redelivery.RepositoryTest;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Runs the calculator over every LLP line in the V2 seed data, loaded from the database.
 * Exactly one line should have a stated remaining life that doesn't add up: the planted D2.
 */
@RepositoryTest
class RemainingLifeSeedDataTest {

    @Autowired private LlpStatusSheetRepository sheetRepository;
    @Autowired private LlpRecordRepository recordRepository;
    @Autowired private LlpLimitRepository limitRepository;

    private final RemainingLifeCalculator calculator = new RemainingLifeCalculator();

    @Test
    void onlyThePlantedLineHasAWrongStatedRemaining() {
        List<String> mismatches = new ArrayList<>();
        int lines = 0;

        for (LlpStatusSheet sheet : sheetRepository.findAll()) {
            for (LlpRecord line : recordRepository.findByStatusSheetIdOrderByIdAsc(sheet.getId())) {
                lines++;
                RemainingLife life = calculator.calculate(limitRepository.findByLlpRecordId(line.getId()), sheet.getAsOfDate());

                assertThat(life.complete()).as("all seed limits can be calculated").isTrue();
                assertThat(life.limiting()).map(LimitResult::state).contains(LimitState.OK);   // nothing expired
                life.limits().stream()
                        .filter(r -> Boolean.FALSE.equals(r.statedRemainingMatches()))
                        .forEach(r -> mismatches.add(sheet.getAsset().getSerialNumber() + " " + sheet.getSheetKind()
                                + " " + line.getPartNumber()));
            }
        }

        assertThat(lines).isEqualTo(60);
        assertThat(mismatches).containsExactly("ESN-DEMO-004 CURRENT DEMO-LPT-D1");
    }
}
