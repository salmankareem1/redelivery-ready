package io.github.salmankareem1.redelivery.findings;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

/** Unit test of the list order, no database. */
class FindingServiceTest {

    @Test
    void mostSevereFirstThenOldestFirst() {
        Finding info = finding("info", Severity.INFO, "2026-12-01T00:00:00Z");
        Finding newWarning = finding("new-warning", Severity.WARNING, "2026-12-03T00:00:00Z");
        Finding critical = finding("critical", Severity.CRITICAL, "2026-12-04T00:00:00Z");
        Finding oldWarning = finding("old-warning", Severity.WARNING, "2026-12-02T00:00:00Z");

        List<Finding> sorted = List.of(info, newWarning, critical, oldWarning).stream()
                .sorted(FindingService.SEVERITY_THEN_AGE).toList();

        assertThat(sorted).containsExactly(critical, oldWarning, newWarning, info);
    }

    @Test
    void doesNotReorderWhenAlreadySorted() {
        Finding critical = finding("critical", Severity.CRITICAL, "2026-12-01T00:00:00Z");
        Finding warning = finding("warning", Severity.WARNING, "2026-12-01T00:00:00Z");

        assertThat(List.of(critical, warning).stream().sorted(FindingService.SEVERITY_THEN_AGE).toList())
                .containsExactly(critical, warning);
    }

    @Test
    void dismissWithoutANoteIsRejectedBeforeLoadingTheFinding() {
        FindingRepository findings = mock(FindingRepository.class);
        FindingService service = new FindingService(findings, mock(AircraftRepository.class));

        for (String note : new String[] {null, "", "   "}) {
            assertThatThrownBy(() -> service.dismiss(7L, new ReviewRequest("test.reviewer", null, note)))
                    .isInstanceOf(ResponseStatusException.class)
                    .hasMessageContaining("A note is required to dismiss");
        }
        verifyNoInteractions(findings);
    }

    private static Finding finding(String fingerprint, Severity severity, String createdAt) {
        Finding f = new Finding(null, null, null, null, "TEST_RULE", severity, "test", Map.of(), fingerprint);
        ReflectionTestUtils.setField(f, "createdAt", Instant.parse(createdAt));
        return f;
    }
}
