
package be.pxl.healthcareapi.room.repository;

import be.pxl.healthcareapi.room.domein.RoomParticipant;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface RoomParticipantRepository extends JpaRepository<RoomParticipant, UUID> {

    List<RoomParticipant> findByRoomId(UUID roomId);

    boolean existsByRoomIdAndUserId(UUID roomId, UUID userId);

    Optional<RoomParticipant> findByIdAndRoomId(UUID id, UUID roomId);

    long countByRoomId(UUID roomId);
}
