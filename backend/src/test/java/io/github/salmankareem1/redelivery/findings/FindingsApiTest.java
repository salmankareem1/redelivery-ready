package io.github.salmankareem1.redelivery.findings;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.salmankareem1.redelivery.TestcontainersConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The whole path through the real application and database: run the rules on aircraft DEMO-9001 over HTTP,
 * get the planted D1 finding back, review it. Commits for real (no rollback), so findings are deleted after.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class FindingsApiTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private FindingRepository findingRepository;

    @AfterEach
    void deleteFindings() {
        findingRepository.deleteAll();
    }

    @Test
    void runTheRulesThenReviewTheFinding() throws Exception {
        mockMvc.perform(post("/api/aircraft/DEMO-9001/rules/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.assets.length()").value(2));

        String body = mockMvc.perform(get("/api/aircraft/DEMO-9001/findings").param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].ruleCode").value("LLP_SERIAL_CHANGED"))
                .andExpect(jsonPath("$[0].severity").value("CRITICAL"))
                .andExpect(jsonPath("$[0].assetSerialNumber").value("ESN-DEMO-001"))
                .andExpect(jsonPath("$[0].current.serialNumber").value("SN-DEMO-777-3"))
                .andExpect(jsonPath("$[0].accepted.serialNumber").value("SN-DEMO-001-3"))
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$[0].id");

        String review = """
                {"reviewedBy": "test.reviewer", "reviewerRole": "Records specialist", "note": "Replacement not documented"}""";
        mockMvc.perform(post("/api/findings/{id}/confirm", id).contentType(MediaType.APPLICATION_JSON).content(review))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.reviewedAt").isNotEmpty());

        // A decision is final.
        mockMvc.perform(post("/api/findings/{id}/dismiss", id).contentType(MediaType.APPLICATION_JSON).content(review))
                .andExpect(status().isConflict());

        // Running again doesn't re-raise it, and it's no longer open.
        mockMvc.perform(post("/api/aircraft/DEMO-9001/rules/run"))
                .andExpect(jsonPath("$.created").value(0))
                .andExpect(jsonPath("$.alreadyKnown").value(1));
        mockMvc.perform(get("/api/aircraft/DEMO-9001/findings").param("status", "OPEN"))
                .andExpect(jsonPath("$").isEmpty());
        mockMvc.perform(get("/api/aircraft/DEMO-9001/findings"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("CONFIRMED"));
    }

    @Test
    void eachAircraftGetsOnlyItsOwnFindings() throws Exception {
        // Seed data: D1 on DEMO-9001, D2 on DEMO-9002, D3 on DEMO-9003. (Sort order is tested in FindingServiceTest.)
        for (String msn : new String[] {"DEMO-9001", "DEMO-9002", "DEMO-9003"}) {
            mockMvc.perform(post("/api/aircraft/{msn}/rules/run", msn)).andExpect(status().isOk());
        }
        mockMvc.perform(get("/api/aircraft/DEMO-9002/findings"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].ruleCode").value("LLP_REMAINING_MISMATCH"))
                .andExpect(jsonPath("$[0].severity").value("CRITICAL"))
                .andExpect(jsonPath("$[0].evidence.direction").value("OVERSTATED"));
        mockMvc.perform(get("/api/aircraft/DEMO-9003/findings"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].ruleCode").value("LLP_CYCLES_GAIN_MISMATCH"));
    }

    @Test
    void dismissingNeedsANoteButConfirmingDoesNot() throws Exception {
        mockMvc.perform(post("/api/aircraft/DEMO-9002/rules/run")).andExpect(status().isOk());
        String body = mockMvc.perform(get("/api/aircraft/DEMO-9002/findings"))
                .andReturn().getResponse().getContentAsString();
        int id = JsonPath.read(body, "$[0].id");

        mockMvc.perform(post("/api/findings/{id}/dismiss", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewedBy\": \"test.reviewer\", \"note\": \"   \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("A note is required to dismiss a finding"));
        mockMvc.perform(get("/api/aircraft/DEMO-9002/findings").param("status", "OPEN"))
                .andExpect(jsonPath("$.length()").value(1));   // still open: nothing changed

        mockMvc.perform(post("/api/findings/{id}/confirm", id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewedBy\": \"test.reviewer\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void unknownFindingIsNotFound() throws Exception {
        mockMvc.perform(post("/api/findings/999999/confirm").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reviewedBy\": \"test.reviewer\"}"))
                .andExpect(status().isNotFound());
    }
}
