package be.pxl.healthcareapi.monitorLayout.services;

import be.pxl.healthcareapi.exception.NotFoundException;
import be.pxl.healthcareapi.monitorLayout.domein.MonitorLayout;
import be.pxl.healthcareapi.monitorLayout.domein.RoomMonitorSettings;
import be.pxl.healthcareapi.room.domein.Room;
import be.pxl.healthcareapi.room.domein.RoomStatus;
import be.pxl.healthcareapi.room.repository.RoomRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class MonitorLayoutService {
    private final RoomRepository roomRepository;

    public MonitorLayoutService(RoomRepository roomRepository) {
        this.roomRepository = roomRepository;
    }

    @Transactional(readOnly = true)
    public MonitorLayout getMonitorLayout(String code) {
        return getRoomByCode(code).getMonitorLayout();
    }

    @Transactional
    public MonitorLayout updateMonitorLayout(String code, UUID userId, MonitorLayout layout) {
        Room room = findRoomForUpdate(code);
        requireRoomOwner(room, userId);
        requireRoomNotClosed(room);
        room.updateMonitorLayout(layout);
        roomRepository.save(room);
        return room.getMonitorLayout();
    }

    @Transactional(readOnly = true)
    public RoomMonitorSettings getMonitorSettings(String code) {
        Room room = getRoomByCode(code);
        RoomMonitorSettings settings = room.getMonitorSettings();
        return settings == null
                ? RoomMonitorSettings.forLayout(room.getMonitorLayout())
                : settings.withLayoutDefaults(room.getMonitorLayout());
    }

    @Transactional
    public RoomMonitorSettings updateMonitorSettings(
            String code,
            UUID userId,
            RoomMonitorSettings settings
    ) {
        Room room = findRoomForUpdate(code);
        requireRoomOwner(room, userId);
        requireRoomNotClosed(room);
        room.updateMonitorSettings(settings);
        roomRepository.save(room);
        return room.getMonitorSettings();
    }

    private Room getRoomByCode(String code) {
        return roomRepository.findByCode(code.toUpperCase())
                .orElseThrow(() -> new NotFoundException("Room niet gevonden: " + code));
    }

    private Room findRoomForUpdate(String code) {
        return roomRepository.findForUpdate(code.toUpperCase())
                .orElseThrow(() -> new NotFoundException("Room niet gevonden: " + code));
    }

    private static void requireRoomOwner(Room room, UUID userId) {
        if (!room.getOwnerId().equals(userId)) {
            throw new AccessDeniedException(
                    "Alleen de host kan de monitorlayout wijzigen."
            );
        }
    }

    private static void requireRoomNotClosed(Room room) {
        if (room.getStatus() == RoomStatus.CLOSED) {
            throw new IllegalStateException(
                    "De monitorlayout van een gesloten room kan niet worden gewijzigd."
            );
        }
    }
}
