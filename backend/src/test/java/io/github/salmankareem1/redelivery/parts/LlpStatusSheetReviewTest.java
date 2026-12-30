package io.github.salmankareem1.redelivery.parts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class LlpStatusSheetReviewTest {

    private static LlpStatusSheet extracted() {
        return LlpStatusSheet.fromExtraction(null, 1L, 2L, LocalDate.of(2026, 11, 30), SheetKind.CURRENT,
                null, 15650, "DEMO-27K");
    }

    @Test
    void aSheetReadByAiWaitsForReview() {
        LlpStatusSheet sheet = extracted();

        assertThat(sheet.getReviewStatus()).isEqualTo(SheetReviewStatus.AWAITING_REVIEW);
        assertThat(sheet.getExtractionId()).isEqualTo(2L);
        assertThat(sheet.getDocumentId()).isEqualTo(1L);
    }

    @Test
    void aSheetEnteredByHandCountsAsAcceptedAndCannotBeReviewed() {
        LlpStatusSheet sheet = new LlpStatusSheet(null, null, LocalDate.of(2026, 11, 30), SheetKind.CURRENT,
                null, null, null);

        assertThat(sheet.getReviewStatus()).isEqualTo(SheetReviewStatus.ACCEPTED);
        assertThatThrownBy(() -> sheet.accept("test.reviewer", null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void acceptingRecordsWhoAndWhen() {
        LlpStatusSheet sheet = extracted();

        sheet.accept("  test.reviewer ", null);

        assertThat(sheet.getReviewStatus()).isEqualTo(SheetReviewStatus.ACCEPTED);
        assertThat(sheet.getReviewedBy()).isEqualTo("test.reviewer");
        assertThat(sheet.getReviewedAt()).isNotNull();
    }

    @Test
    void aReviewIsFinal() {
        LlpStatusSheet sheet = extracted();
        sheet.reject("test.reviewer", "Row 3 misread");

        assertThatThrownBy(() -> sheet.accept("test.reviewer", null)).isInstanceOf(IllegalStateException.class);
        assertThat(sheet.getReviewStatus()).isEqualTo(SheetReviewStatus.REJECTED);
    }

    @Test
    void rejectingNeedsANoteAndEveryReviewNeedsAReviewer() {
        LlpStatusSheet sheet = extracted();

        assertThatThrownBy(() -> sheet.reject("test.reviewer", " ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> sheet.accept(" ", null)).isInstanceOf(IllegalArgumentException.class);
        assertThat(sheet.getReviewStatus()).isEqualTo(SheetReviewStatus.AWAITING_REVIEW);
        assertThat(sheet.getReviewedBy()).isNull();
    }
}
