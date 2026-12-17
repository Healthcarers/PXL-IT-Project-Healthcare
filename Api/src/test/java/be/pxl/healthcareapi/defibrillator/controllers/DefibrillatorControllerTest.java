package be.pxl.healthcareapi.defibrillator.controllers;

import be.pxl.healthcareapi.authentication.config.SecurityConfig;
import be.pxl.healthcareapi.defibrillator.controllers.DefibrillatorController;
import be.pxl.healthcareapi.defibrillator.dto.PacingStatusResponse;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.exception.NotFoundException;
import be.pxl.healthcareapi.defibrillator.services.DefibrillatorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DefibrillatorController.class)
@Import(SecurityConfig.class)
class DefibrillatorControllerTest {

    private final UUID userId = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private DefibrillatorService defibrillatorService;

    @MockitoBean
    private JwtDecoder jwtDecoder;

    private org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor cursistJwt() {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CURSIST"));
    }

    @Test
    void shockRequiresAuthenticationAndCursistRole() throws Exception {
        var lectorJwt = jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_LECTOR"));

        mockMvc.perform(post("/api/defibrillator/shock")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energyJoules\":150,\"roomCode\":\"ABC123\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/defibrillator/shock")
                        .with(lectorJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energyJoules\":150,\"roomCode\":\"ABC123\"}"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(defibrillatorService);
    }

    @Test
    void shockReturnsFlatlineVitalsForValidCursistRequest() throws Exception {
        when(defibrillatorService.deliverShock(
                argThat(req -> req != null
                        && Integer.valueOf(150).equals(req.energyJoules())
                        && "ABC123".equals(req.roomCode())),
                eq(userId)
        )).thenReturn(new VitalsSnapshot(0, 98, 15, 38, 1.0, 120, 80, 36.5));

        mockMvc.perform(post("/api/defibrillator/shock")
                        .with(cursistJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energyJoules\":150,\"roomCode\":\"ABC123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.heartRate").value(0.0));

        verify(defibrillatorService).deliverShock(
                argThat(req -> Integer.valueOf(150).equals(req.energyJoules()) && "ABC123".equals(req.roomCode())),
                eq(userId)
        );
    }

    @Test
    void shockReturnsForbiddenWhenCursistIsNotInRoom() throws Exception {
        when(defibrillatorService.deliverShock(
                argThat(req -> "ABC123".equals(req.roomCode())),
                eq(userId)
        )).thenThrow(new AccessDeniedException("Je neemt niet deel aan deze room."));

        mockMvc.perform(post("/api/defibrillator/shock")
                        .with(cursistJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energyJoules\":150,\"roomCode\":\"ABC123\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void shockRejectsOutOfRangeEnergyAndInvalidUserId() throws Exception {
        mockMvc.perform(post("/api/defibrillator/shock")
                        .with(cursistJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energyJoules\":400}"))
                .andExpect(status().isBadRequest());

        var badSubject = jwt().jwt(token -> token.subject("geen-uuid"))
                .authorities(new SimpleGrantedAuthority("ROLE_CURSIST"));
        mockMvc.perform(post("/api/defibrillator/shock")
                        .with(badSubject)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energyJoules\":150}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(defibrillatorService);
    }

    @Test
    void shockReturnsNotFoundForUnknownRoom() throws Exception {
        when(defibrillatorService.deliverShock(
                argThat(req -> "MISS01".equals(req.roomCode())),
                eq(userId)
        )).thenThrow(new NotFoundException("Room niet gevonden: MISS01"));

        mockMvc.perform(post("/api/defibrillator/shock")
                        .with(cursistJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"energyJoules\":150,\"roomCode\":\"MISS01\"}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void pacingRequiresAuthenticationAndCursistRole() throws Exception {
        var lectorJwt = jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_LECTOR"));
        String body = "{\"active\":true,\"ratePpm\":70,\"currentMa\":60,\"roomCode\":\"ABC123\"}";

        mockMvc.perform(put("/api/defibrillator/pacing")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(put("/api/defibrillator/pacing")
                        .with(lectorJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        verifyNoInteractions(defibrillatorService);
    }

    @Test
    void pacingRejectsCurrentOutsideZeroToHundredAndInvalidRate() throws Exception {
        for (String invalid : new String[]{
                "{\"active\":true,\"ratePpm\":70,\"currentMa\":-1}",
                "{\"active\":true,\"ratePpm\":70,\"currentMa\":101}",
                "{\"active\":true,\"ratePpm\":25,\"currentMa\":50}",
                "{\"active\":true,\"ratePpm\":185,\"currentMa\":50}",
                "{\"active\":null,\"ratePpm\":70,\"currentMa\":50}"
        }) {
            mockMvc.perform(put("/api/defibrillator/pacing")
                            .with(cursistJwt())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(invalid))
                    .andExpect(status().isBadRequest());
        }

        verifyNoInteractions(defibrillatorService);
    }

    @Test
    void pacingDelegatesValidRequestAndReturnsStatus() throws Exception {
        when(defibrillatorService.updatePacing(
                argThat(req -> req != null
                        && Boolean.TRUE.equals(req.active())
                        && Integer.valueOf(70).equals(req.ratePpm())
                        && Integer.valueOf(60).equals(req.currentMa())
                        && "ABC123".equals(req.roomCode())),
                eq(userId)
        )).thenReturn(new PacingStatusResponse(true, 70, 60, true, 70.0));

        mockMvc.perform(put("/api/defibrillator/pacing")
                        .with(cursistJwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":true,\"ratePpm\":70,\"currentMa\":60,\"roomCode\":\"ABC123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.ratePpm").value(70))
                .andExpect(jsonPath("$.currentMa").value(60))
                .andExpect(jsonPath("$.capturing").value(true))
                .andExpect(jsonPath("$.effectiveHeartRate").value(70.0));
    }
}
