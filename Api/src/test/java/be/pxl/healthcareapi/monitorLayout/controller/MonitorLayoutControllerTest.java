package be.pxl.healthcareapi.monitorLayout.controller;

import be.pxl.healthcareapi.monitorLayout.domein.MonitorLayout;
import be.pxl.healthcareapi.monitorLayout.domein.RoomMonitorSettings;
import be.pxl.healthcareapi.monitorLayout.dto.MonitorLayoutResponse;
import be.pxl.healthcareapi.monitorLayout.dto.MonitorSettingsResponse;
import be.pxl.healthcareapi.monitorLayout.services.MonitorLayoutService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(MonitorLayoutController.class)
class MonitorLayoutControllerTest {
    private final UUID ownerId = UUID.randomUUID();

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private MonitorLayoutService monitorLayoutService;

    @MockitoBean
    private SimpMessagingTemplate messaging;

    @Test
    void getMonitorLayoutReturnsRoomLayout() throws Exception {
        when(monitorLayoutService.getMonitorLayout("ABC123"))
                .thenReturn(MonitorLayout.THREE_GRAPHS);

        mockMvc.perform(get("/api/rooms/ABC123/layout").with(user("testuser")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.layout").value("THREE_GRAPHS"));
    }

    @Test
    void updateMonitorLayoutReturnsUpdatedLayoutAndBroadcastsIt() throws Exception {
        when(monitorLayoutService.updateMonitorLayout(
                "ABC123",
                ownerId,
                MonitorLayout.MONITOR_WITH_CONTROLS
        )).thenReturn(MonitorLayout.MONITOR_WITH_CONTROLS);

        mockMvc.perform(patch("/api/rooms/ABC123/layout")
                        .with(jwt().jwt(jwt -> jwt.subject(ownerId.toString())))
                        .with(csrf())
                        .contentType("application/json")
                        .content("""
                                {"layout":"MONITOR_WITH_CONTROLS"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.layout").value("MONITOR_WITH_CONTROLS"));

        verify(messaging).convertAndSend(
                "/topic/rooms/ABC123/layout-changed",
                new MonitorLayoutResponse(MonitorLayout.MONITOR_WITH_CONTROLS)
        );
    }

    @Test
    void getMonitorSettingsReturnsRoomSettings() throws Exception {
        when(monitorLayoutService.getMonitorSettings("ABC123")).thenReturn(
                new RoomMonitorSettings(true, false, true, false, true, false, true, false, true)
        );

        mockMvc.perform(get("/api/rooms/ABC123/monitor-settings").with(user("testuser")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.graphs.ecg").value(true))
                .andExpect(jsonPath("$.graphs.spo2").value(false))
                .andExpect(jsonPath("$.numericValues.ecg").value(true))
                .andExpect(jsonPath("$.numericValues.spo2").value(false))
                .andExpect(jsonPath("$.showControlsPanel").value(true));
    }

    @Test
    void updateMonitorSettingsPersistsAndBroadcastsSettings() throws Exception {
        RoomMonitorSettings settings = new RoomMonitorSettings(
                true, false, true, false,
                false, true, true, false,
                true
        );
        when(monitorLayoutService.updateMonitorSettings(
                eq("ABC123"),
                eq(ownerId),
                any(RoomMonitorSettings.class)
        )).thenReturn(settings);

        mockMvc.perform(patch("/api/rooms/ABC123/monitor-settings")
                        .with(jwt().jwt(jwt -> jwt.subject(ownerId.toString())))
                        .with(csrf())
                        .contentType("application/json")
                        .content("""
                                {
                                  "graphs": {"ecg": true, "spo2": false, "etco2": true, "ibp": false},
                                  "numericValues": {"ecg": false, "spo2": true, "etco2": true, "ibp": false},
                                  "showControlsPanel": true
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.graphs.spo2").value(false))
                .andExpect(jsonPath("$.numericValues.ecg").value(false))
                .andExpect(jsonPath("$.showControlsPanel").value(true));

        verify(messaging).convertAndSend(
                "/topic/rooms/ABC123/monitor-settings-changed",
                MonitorSettingsResponse.from(settings)
        );
    }

    @Test
    void updateMonitorSettingsRequiresAtLeastOneGraph() throws Exception {
        mockMvc.perform(patch("/api/rooms/ABC123/monitor-settings")
                        .with(jwt().jwt(jwt -> jwt.subject(ownerId.toString())))
                        .with(csrf())
                        .contentType("application/json")
                        .content("""
                                {
                                  "graphs": {"ecg": false, "spo2": false, "etco2": false, "ibp": false},
                                  "numericValues": {"ecg": true, "spo2": true, "etco2": true, "ibp": true},
                                  "showControlsPanel": false
                                }
                                """))
                .andExpect(status().isBadRequest());
    }
}
