package be.pxl.healthcareapi.controllers;

import be.pxl.healthcareapi.domein.VitalsSnapshot;
import be.pxl.healthcareapi.exception.NotFoundException;
import be.pxl.healthcareapi.services.DefibrillatorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DefibrillatorController.class)
@AutoConfigureMockMvc(addFilters = false)
class DefibrillatorControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DefibrillatorService defibrillatorService;

    @Test
    void shockReturnsFlatlineVitalsForValidRequest() throws Exception {
        when(defibrillatorService.deliverShock(argThat(req ->
                req != null && Integer.valueOf(150).equals(req.energyJoules()) && "ABC123".equals(req.roomCode())
        ))).thenReturn(new VitalsSnapshot(0, 98, 15, 38, 1.0, 120, 80, 36.5));

        mockMvc.perform(post("/api/defibrillator/shock")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energyJoules\":150,\"roomCode\":\"ABC123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.heartRate").value(0.0));

        verify(defibrillatorService).deliverShock(argThat(req ->
                Integer.valueOf(150).equals(req.energyJoules()) && "ABC123".equals(req.roomCode())
        ));
    }

    @Test
    void shockRejectsOutOfRangeEnergy() throws Exception {
        mockMvc.perform(post("/api/defibrillator/shock")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energyJoules\":400}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(defibrillatorService);
    }

    @Test
    void shockReturnsNotFoundForUnknownRoom() throws Exception {
        when(defibrillatorService.deliverShock(argThat(req -> "MISS01".equals(req.roomCode()))))
                .thenThrow(new NotFoundException("Room niet gevonden: MISS01"));

        mockMvc.perform(post("/api/defibrillator/shock")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energyJoules\":150,\"roomCode\":\"MISS01\"}"))
                .andExpect(status().isNotFound());
    }
}
