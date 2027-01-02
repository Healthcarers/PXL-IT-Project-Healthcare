package be.pxl.healthcareapi.room.controller;

import be.pxl.healthcareapi.authentication.config.SecurityConfig;
import be.pxl.healthcareapi.room.services.RoomSimulationOperations;
import be.pxl.healthcareapi.room.services.RoomSimulationService;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.domein.waveforms.TwelveLeadEcgGenerator;
import be.pxl.healthcareapi.vitals.dto.RhythmInfo;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.services.TwelveLeadRecorder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(RoomSimulationController.class)
@Import({SecurityConfig.class, TwelveLeadEcgGenerator.class})
class RoomSimulationControllerTest {

    private final UUID userId = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RoomSimulationOperations simulations;

    @MockitoBean
    private TwelveLeadRecorder twelveLeadRecorder;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private JwtRequestPostProcessor lectorJwt() {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_LECTOR"));
    }

    private JwtRequestPostProcessor cursistJwt() {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CURSIST"));
    }

    @Test
    void getRhythmRequiresMemberRoleAndHandlesReadyVsActive() throws Exception {
        mockMvc.perform(get("/api/rooms/ABC123/rhythm"))
                .andExpect(status().isUnauthorized());

        when(simulations.getRhythm("ABC123", userId)).thenReturn(null);
        mockMvc.perform(get("/api/rooms/ABC123/rhythm").with(cursistJwt()))
                .andExpect(status().isNoContent());

        when(simulations.getRhythm("ABC123", userId)).thenReturn(RhythmInfo.from(RhythmType.SINUS));
        mockMvc.perform(get("/api/rooms/ABC123/rhythm").with(cursistJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("SINUS"))
                .andExpect(jsonPath("$.min").value(0.0))
                .andExpect(jsonPath("$.defaultBpm").value(75.0))
                .andExpect(jsonPath("$.max").value(220.0));
    }

    @Test
    void updateRhythmRequiresLectorRole() throws Exception {
        mockMvc.perform(put("/api/rooms/ABC123/simulation/rhythm")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"SINUS\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/rooms/ABC123/simulation/rhythm")
                        .with(cursistJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"SINUS\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(simulations);
    }

    @Test
    void updateRhythmRejectsMissingNullOrUnknownType() throws Exception {
        for (String payload : new String[]{"{}", "{\"type\":null}", "{\"type\":\"UNKNOWN\"}"}) {
            mockMvc.perform(put("/api/rooms/ABC123/simulation/rhythm")
                            .with(lectorJwt())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(payload))
                    .andExpect(status().isBadRequest());
        }

        verifyNoInteractions(simulations);
    }

    @Test
    void updateRhythmDelegatesToServiceAndReturnsSimulationState() throws Exception {
        var state = new RoomSimulationService.State(
                null,
                RoomSimulationService.Status.RUNNING,
                1500L,
                VitalsResponse.from(VitalsSnapshot.defaults()),
                RhythmInfo.from(RhythmType.SINUS)
        );
        when(simulations.updateRhythm("ABC123", userId, RhythmType.SINUS)).thenReturn(state);

        mockMvc.perform(put("/api/rooms/ABC123/simulation/rhythm")
                        .with(lectorJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"SINUS\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rhythm.type").value("SINUS"))
                .andExpect(jsonPath("$.rhythm.defaultBpm").value(75.0));

        verify(simulations).updateRhythm("ABC123", userId, RhythmType.SINUS);
    }

    @Test
    void captureTwelveLeadEcgRequiresAuthAndHandlesReadyVsActive() throws Exception {
        mockMvc.perform(get("/api/rooms/ABC123/ecg/12-lead"))
                .andExpect(status().isUnauthorized());

        when(simulations.getActiveStreamState("ABC123", userId)).thenReturn(null);
        mockMvc.perform(get("/api/rooms/ABC123/ecg/12-lead").with(cursistJwt()))
                .andExpect(status().isNoContent());

        when(simulations.getActiveStreamState("ABC123", userId))
                .thenReturn(new RoomSimulationService.StreamState(VitalsSnapshot.defaults(), RhythmType.SINUS));
        when(twelveLeadRecorder.snapshot("ABC123")).thenReturn(Optional.empty());
        mockMvc.perform(get("/api/rooms/ABC123/ecg/12-lead").with(cursistJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sampleRate").value(250))
                .andExpect(jsonPath("$.durationSeconds").value(10.0))
                .andExpect(jsonPath("$.heartRate").value(75.0))
                .andExpect(jsonPath("$.leads.I.length()").value(2500))
                .andExpect(jsonPath("$.leads.II.length()").value(2500))
                .andExpect(jsonPath("$.leads.aVR.length()").value(2500))
                .andExpect(jsonPath("$.leads.V6.length()").value(2500));

        var recorded = new TwelveLeadEcgGenerator()
                .generate(VitalsSnapshot.defaults().withHeartRate(112.0), RhythmType.SINUS, 7L, Instant.EPOCH);
        when(twelveLeadRecorder.snapshot("ABC123")).thenReturn(Optional.of(recorded));
        mockMvc.perform(get("/api/rooms/ABC123/ecg/12-lead").with(cursistJwt()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.heartRate").value(112.0));
    }
}
