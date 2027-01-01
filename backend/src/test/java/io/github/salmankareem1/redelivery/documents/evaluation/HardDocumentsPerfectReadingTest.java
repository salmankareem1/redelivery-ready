package io.github.salmankareem1.redelivery.documents.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.salmankareem1.redelivery.documents.reading.ExtractionValidator;
import io.github.salmankareem1.redelivery.documents.reading.ValidatedSheet;
import io.github.salmankareem1.redelivery.documents.synthetic.HardDocuments;
import io.github.salmankareem1.redelivery.documents.synthetic.SyntheticDocumentGenerator.Generated;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/**
 * The harder documents contain no errors of their own, so a reading with every value right must not be flagged.
 * The evaluation report can't show such flags: it only counts a false alarm where a perfect reading isn't flagged.
 */
class HardDocumentsPerfectReadingTest {

    @Test
    void aPerfectReadingIsNotFlagged() throws Exception {
        ExtractionValidator validator = new ExtractionValidator(new BigDecimal("0.90"));
        HardDocuments.HardSet hard = HardDocuments.generate();

        for (Generated g : hard.documents()) {
            String perfect = new ObjectMapper().writeValueAsString(MisreadInjection.perfectReading(g.expected()));
            ValidatedSheet v = validator.validate(perfect, g.expected().header().engineSerialNumber(),
                    AcceptedSheets.forDocument(g.expected(), hard.history()));

            assertThat(v.usable()).as(g.fileName()).isTrue();
            assertThat(v.lines()).allSatisfy(l -> assertThat(l.problems()).as(g.fileName() + " row " + l.row()).isEmpty());
        }
    }
}
