package io.github.salmankareem1.redelivery.rules;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.salmankareem1.redelivery.aircraft.Aircraft;
import io.github.salmankareem1.redelivery.aircraft.AircraftRepository;
import io.github.salmankareem1.redelivery.parts.Asset;
import io.github.salmankareem1.redelivery.parts.AssetPosition;
import io.github.salmankareem1.redelivery.parts.AssetRepository;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(RulesController.class)
class RulesControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockitoBean private AircraftRepository aircraftRepository;
    @MockitoBean private AssetRepository assetRepository;
    @MockitoBean private RulesEngine engine;

    @Test
    void runsEveryFittedAssetAndAddsUpTheResults() throws Exception {
        Aircraft aircraft = mock(Aircraft.class);
        when(aircraft.getId()).thenReturn(1L);
        Asset eng1 = asset(10L, "ESN-DEMO-001", AssetPosition.ENG1);
        Asset eng2 = asset(11L, "ESN-DEMO-002", AssetPosition.ENG2);
        when(aircraftRepository.findByMsn("DEMO-9001")).thenReturn(Optional.of(aircraft));
        when(assetRepository.findByAircraftIdOrderByPositionAsc(1L)).thenReturn(List.of(eng1, eng2));
        when(engine.run(10L)).thenReturn(new RunSummary(10L, 1, 2, null));
        when(engine.run(11L)).thenReturn(new RunSummary(11L, 0, 0, "No accepted CURRENT status sheet to check"));

        mockMvc.perform(post("/api/aircraft/DEMO-9001/rules/run"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.msn").value("DEMO-9001"))
                .andExpect(jsonPath("$.created").value(1))
                .andExpect(jsonPath("$.alreadyKnown").value(2))
                .andExpect(jsonPath("$.assets[0].assetSerialNumber").value("ESN-DEMO-001"))
                .andExpect(jsonPath("$.assets[0].position").value("ENG1"))
                .andExpect(jsonPath("$.assets[1].note").value("No accepted CURRENT status sheet to check"));
    }

    @Test
    void unknownAircraftIsNotFoundAndNothingRuns() throws Exception {
        when(aircraftRepository.findByMsn("0000")).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/aircraft/0000/rules/run"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("No aircraft with MSN 0000"));
        verifyNoInteractions(engine);
    }

    private static Asset asset(Long id, String serial, AssetPosition position) {
        Asset asset = mock(Asset.class);
        when(asset.getId()).thenReturn(id);
        when(asset.getSerialNumber()).thenReturn(serial);
        when(asset.getPosition()).thenReturn(position);
        return asset;
    }
}
