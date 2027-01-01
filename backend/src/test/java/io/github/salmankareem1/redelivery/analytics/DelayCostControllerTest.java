package io.github.salmankareem1.redelivery.analytics;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(DelayCostController.class)
class DelayCostControllerTest {

    @Autowired private MockMvc mockMvc;

    private ResultActions calculate(String body) throws Exception {
        return mockMvc.perform(post("/api/delay-cost").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    @Test
    void returnsTheThreeCases() throws Exception {
        calculate("""
                {"dailyRent": 1000.5, "otherDailyCosts": 0, "lowDays": 2, "expectedDays": 4, "highDays": 6}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.costPerDay").value(1000.5))
                .andExpect(jsonPath("$.low.days").value(2))
                .andExpect(jsonPath("$.low.cost").value(2001.0))
                .andExpect(jsonPath("$.expected.cost").value(4002.0))
                .andExpect(jsonPath("$.high.cost").value(6003.0));
    }

    @Test
    void halfDaysAreRefusedNotCutOff() throws Exception {
        calculate("""
                {"dailyRent": 1000, "otherDailyCosts": 0, "lowDays": 1.5, "expectedDays": 4, "highDays": 6}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Days must be whole numbers between 0 and 3650"));
    }
}
