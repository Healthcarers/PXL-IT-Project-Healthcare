package be.pxl.healthcareapi.room.dto;

import be.pxl.healthcareapi.room.domein.RoomStatus;

import java.time.LocalDateTime;
import java.util.UUID;

public record RoomResponse(
        UUID id,
        String code,
        String name,
        String description,
        String preHistory,
        LocalDateTime createdAt,
        RoomStatus status,
        UUID ownerId,
        long participantCount
) {
}
