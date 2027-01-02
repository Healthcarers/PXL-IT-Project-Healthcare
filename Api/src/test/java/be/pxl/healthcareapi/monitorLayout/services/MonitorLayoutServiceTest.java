package be.pxl.healthcareapi.monitorLayout.services;

import be.pxl.healthcareapi.monitorLayout.domein.MonitorLayout;
import be.pxl.healthcareapi.monitorLayout.domein.RoomMonitorSettings;
import be.pxl.healthcareapi.room.domein.Room;
import be.pxl.healthcareapi.room.repository.RoomRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MonitorLayoutServiceTest {
    private final UUID ownerId = UUID.randomUUID();

    @Mock
    private RoomRepository roomRepository;

    @InjectMocks
    private MonitorLayoutService monitorLayoutService;

    @Test
    void updateMonitorLayoutSavesSelectedLayoutForRoomOwner() {
        Room room = new Room("ABC123", "Test room", ownerId);
        when(roomRepository.findForUpdate("ABC123")).thenReturn(Optional.of(room));
        when(roomRepository.save(room)).thenReturn(room);

        MonitorLayout result = monitorLayoutService.updateMonitorLayout(
                "ABC123",
                ownerId,
                MonitorLayout.MONITOR_WITH_CONTROLS
        );

        assertEquals(MonitorLayout.MONITOR_WITH_CONTROLS, result);
        assertTrue(room.getMonitorSettings().getShowControlsPanel());
        verify(roomRepository).save(room);
    }

    @Test
    void updateMonitorLayoutRejectsNonOwner() {
        Room room = new Room("ABC123", "Test room", ownerId);
        when(roomRepository.findForUpdate("ABC123")).thenReturn(Optional.of(room));

        assertThrows(
                org.springframework.security.access.AccessDeniedException.class,
                () -> monitorLayoutService.updateMonitorLayout(
                        "ABC123",
                        UUID.randomUUID(),
                        MonitorLayout.THREE_GRAPHS
                )
        );

        verify(roomRepository, never()).save(any(Room.class));
    }

    @Test
    void getMonitorSettingsMapsLegacyThreeGraphLayout() {
        Room room = new Room("ABC123", "Test room", ownerId);
        room.updateMonitorLayout(MonitorLayout.THREE_GRAPHS);
        ReflectionTestUtils.setField(room, "monitorSettings", null);
        when(roomRepository.findByCode("ABC123")).thenReturn(Optional.of(room));

        RoomMonitorSettings result = monitorLayoutService.getMonitorSettings("ABC123");

        assertTrue(result.getEcg());
        assertTrue(result.getSpo2());
        assertTrue(result.getEtco2());
        assertFalse(result.getIbp());
        assertTrue(result.getEcgNumericValues());
    }

    @Test
    void updateMonitorSettingsSavesSettingsForRoomOwner() {
        Room room = new Room("ABC123", "Test room", ownerId);
        RoomMonitorSettings settings = new RoomMonitorSettings(
                true, false, true, false,
                false, true, true, false,
                true
        );
        when(roomRepository.findForUpdate("ABC123")).thenReturn(Optional.of(room));
        when(roomRepository.save(room)).thenReturn(room);

        RoomMonitorSettings result = monitorLayoutService.updateMonitorSettings(
                "ABC123",
                ownerId,
                settings
        );

        assertEquals(settings, result);
        assertEquals(MonitorLayout.MONITOR_WITH_CONTROLS, room.getMonitorLayout());
        verify(roomRepository).save(room);
    }

    @Test
    void updateMonitorSettingsRejectsNonOwner() {
        Room room = new Room("ABC123", "Test room", ownerId);
        when(roomRepository.findForUpdate("ABC123")).thenReturn(Optional.of(room));

        assertThrows(
                org.springframework.security.access.AccessDeniedException.class,
                () -> monitorLayoutService.updateMonitorSettings(
                        "ABC123",
                        UUID.randomUUID(),
                        RoomMonitorSettings.defaults()
                )
        );

        verify(roomRepository, never()).save(any(Room.class));
    }

    @Test
    void updateMonitorSettingsRejectsClosedRoom() {
        Room room = new Room("ABC123", "Test room", ownerId);
        room.close();
        when(roomRepository.findForUpdate("ABC123")).thenReturn(Optional.of(room));

        assertThrows(
                IllegalStateException.class,
                () -> monitorLayoutService.updateMonitorSettings(
                        "ABC123",
                        ownerId,
                        RoomMonitorSettings.defaults()
                )
        );

        verify(roomRepository, never()).save(any(Room.class));
    }
}
