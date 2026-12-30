package io.github.salmankareem1.redelivery.aircraft;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AircraftController.class)
class AircraftControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private AircraftRepository repository;

    @Test
    void listsAircraftSoonestRedeliveryFirst() throws Exception {
        when(repository.findAllByOrderByScheduledRedeliveryDateAsc()).thenReturn(List.of(
                new Aircraft("DEMO-9001", "A320-200", "Airbus", 2013, "Atlantic Example Air",
                        LocalDate.of(2015, 7, 1), LocalDate.of(2027, 6, 30)),
                new Aircraft("DEMO-9002", "A320-200", "Airbus", 2014, "Northwind Demo Airways",
                        LocalDate.of(2015, 10, 1), LocalDate.of(2027, 9, 15))));

        mockMvc.perform(get("/api/aircraft"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].msn").value("DEMO-9001"))
                .andExpect(jsonPath("$[0].model").value("A320-200"))
                .andExpect(jsonPath("$[1].msn").value("DEMO-9002"));
    }
}
