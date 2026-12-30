package io.github.salmankareem1.redelivery.findings;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

@WebMvcTest(FindingController.class)
class FindingControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private FindingService service;

    private static FindingView view(FindingStatus status, String reviewedBy) {
        return new FindingView(7L, "LLP_SERIAL_CHANGED", Severity.WARNING, status, "Serial changed",
                "DEMO-9001", "ESN-DEMO-001", "ENG1",
                new FindingView.LineView(11L, "DEMO-HPT-D1", "SN-DEMO-777-3", "HPT", LocalDate.of(2026, 11, 30)),
                new FindingView.LineView(3L, "DEMO-HPT-D1", "SN-DEMO-001-3", "HPT", LocalDate.of(2025, 6, 30)),
                Map.of("currentSerialNumber", "SN-DEMO-777-3"), Instant.parse("2026-12-30T10:00:00Z"),
                reviewedBy, reviewedBy == null ? null : "Records specialist", null, null);
    }

    private static final String REVIEW = """
            {"reviewedBy": "test.reviewer", "reviewerRole": "Records specialist", "note": "Checked"}""";

    @Test
    void listsAnAircraftsFindings() throws Exception {
        when(service.listForAircraft("DEMO-9001", null)).thenReturn(List.of(view(FindingStatus.OPEN, null)));

        mockMvc.perform(get("/api/aircraft/DEMO-9001/findings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].ruleCode").value("LLP_SERIAL_CHANGED"))
                .andExpect(jsonPath("$[0].severity").value("WARNING"))
                .andExpect(jsonPath("$[0].current.serialNumber").value("SN-DEMO-777-3"))
                .andExpect(jsonPath("$[0].accepted.serialNumber").value("SN-DEMO-001-3"))
                .andExpect(jsonPath("$[0].current.sheetDate").value("2026-11-30"))
                .andExpect(jsonPath("$[0].evidence.currentSerialNumber").value("SN-DEMO-777-3"));
    }

    @Test
    void passesTheStatusFilterThrough() throws Exception {
        when(service.listForAircraft("DEMO-9001", FindingStatus.OPEN)).thenReturn(List.of());

        mockMvc.perform(get("/api/aircraft/DEMO-9001/findings").param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());
    }

    @Test
    void rejectsAnUnknownStatus() throws Exception {
        mockMvc.perform(get("/api/aircraft/DEMO-9001/findings").param("status", "CLOSED"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void unknownAircraftIsNotFound() throws Exception {
        when(service.listForAircraft("0000", null))
                .thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND, "No aircraft with MSN 0000"));

        mockMvc.perform(get("/api/aircraft/0000/findings"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No aircraft with MSN 0000"));
    }

    @Test
    void confirmsAFinding() throws Exception {
        when(service.confirm(eq(7L), any())).thenReturn(view(FindingStatus.CONFIRMED, "test.reviewer"));

        mockMvc.perform(post("/api/findings/7/confirm").contentType(MediaType.APPLICATION_JSON).content(REVIEW))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.reviewedBy").value("test.reviewer"));
    }

    @Test
    void dismissesAFinding() throws Exception {
        when(service.dismiss(eq(7L), any())).thenReturn(view(FindingStatus.DISMISSED, "test.reviewer"));

        mockMvc.perform(post("/api/findings/7/dismiss").contentType(MediaType.APPLICATION_JSON).content(REVIEW))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISMISSED"));
    }

    @Test
    void aReviewWithoutAReviewerIsRejectedBeforeReachingTheService() throws Exception {
        mockMvc.perform(post("/api/findings/7/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewedBy\": \"  \", \"note\": \"Looks fine\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/findings/7/dismiss").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"note\": \"Looks fine\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(service);
    }

    @Test
    void reviewingTwiceIsAConflict() throws Exception {
        when(service.dismiss(eq(7L), any()))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "Finding 7 was already reviewed: CONFIRMED"));

        mockMvc.perform(post("/api/findings/7/dismiss").contentType(MediaType.APPLICATION_JSON).content(REVIEW))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Finding 7 was already reviewed: CONFIRMED"));
    }

    @Test
    void thereIsNoWayToEditOrDeleteAFinding() throws Exception {
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete("/api/findings/7"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                        .isIn(404, 405));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/findings/7")
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(result -> org.assertj.core.api.Assertions.assertThat(result.getResponse().getStatus())
                        .isIn(404, 405));
        verifyNoInteractions(service);
    }
}
