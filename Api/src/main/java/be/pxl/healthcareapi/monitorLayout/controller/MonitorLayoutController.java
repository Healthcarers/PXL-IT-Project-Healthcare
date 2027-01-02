package be.pxl.healthcareapi.monitorLayout.controller;

import be.pxl.healthcareapi.exception.BadRequestException;
import be.pxl.healthcareapi.monitorLayout.domein.MonitorLayout;
import be.pxl.healthcareapi.monitorLayout.dto.MonitorLayoutResponse;
import be.pxl.healthcareapi.monitorLayout.dto.MonitorSettingsRequest;
import be.pxl.healthcareapi.monitorLayout.dto.MonitorSettingsResponse;
import be.pxl.healthcareapi.monitorLayout.dto.UpdateMonitorLayoutRequest;
import be.pxl.healthcareapi.monitorLayout.services.MonitorLayoutService;
import be.pxl.healthcareapi.websocket.WebSocketConfig;
import jakarta.validation.Valid;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/rooms/{code}")
public class MonitorLayoutController {
    private static final Logger log = LoggerFactory.getLogger(MonitorLayoutController.class);

    private final MonitorLayoutService monitorLayoutService;
    private final SimpMessagingTemplate messaging;

    public MonitorLayoutController(
            MonitorLayoutService monitorLayoutService,
            SimpMessagingTemplate messaging
    ) {
        this.monitorLayoutService = monitorLayoutService;
        this.messaging = messaging;
    }

    @GetMapping("/layout")
    public MonitorLayoutResponse getMonitorLayout(@PathVariable String code) {
        return new MonitorLayoutResponse(monitorLayoutService.getMonitorLayout(code));
    }

    @PatchMapping("/layout")
    public MonitorLayoutResponse updateMonitorLayout(
            @PathVariable String code,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody UpdateMonitorLayoutRequest request
    ) {
        MonitorLayoutResponse response = new MonitorLayoutResponse(
                monitorLayoutService.updateMonitorLayout(
                        code,
                        getUserIdFromJwt(jwt),
                        request.layout()
                )
        );
        broadcast(code, "layout-changed", response);
        return response;
    }

    @GetMapping("/monitor-settings")
    public MonitorSettingsResponse getMonitorSettings(@PathVariable String code) {
        return MonitorSettingsResponse.from(monitorLayoutService.getMonitorSettings(code));
    }

    @PatchMapping("/monitor-settings")
    public MonitorSettingsResponse updateMonitorSettings(
            @PathVariable String code,
            @AuthenticationPrincipal Jwt jwt,
            @Valid @RequestBody MonitorSettingsRequest request
    ) {
        MonitorSettingsResponse response = MonitorSettingsResponse.from(
                monitorLayoutService.updateMonitorSettings(
                        code,
                        getUserIdFromJwt(jwt),
                        request.toDomain()
                )
        );
        broadcast(code, "monitor-settings-changed", response);
        return response;
    }

    private UUID getUserIdFromJwt(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Ongeldige gebruikers-ID");
        }
    }

    private void broadcast(String code, String event, Object payload) {
        try {
            messaging.convertAndSend(
                    WebSocketConfig.ROOM_EVENTS_PREFIX + code.toUpperCase() + "/" + event,
                    payload
            );
        } catch (MessagingException e) {
            log.warn("Kon de monitorlayout voor room {} niet versturen.", code, e);
        }
    }
}
