
package be.pxl.healthcareapi.room.domein;

import be.pxl.healthcareapi.scenario.domein.Scenario;
import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Entity
@Table(name = "rooms")
public class Room {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 6)
    private String code;

    @Column(nullable = false)
    private String name;

    @Column(length = 1000)
    private String description;

    @Column(length = 1000)
    private String preHistory;

    @Column(nullable = false)
    private LocalDateTime createdAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RoomStatus status;

    @Column(nullable = false)
    private UUID ownerId;

    @JsonIgnore
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "scenario_id")
    @OnDelete(action = OnDeleteAction.SET_NULL)
    private Scenario scenario;

    protected Room() {
        // Vereist door JPA
    }

    public Room(String code, String name, UUID ownerId) {
        this(code, name, null, ownerId);
    }

    public Room(String code, String name, String description, UUID ownerId) {
        this.code = code;
        this.name = name;
        this.description = description;
        this.ownerId = ownerId;
        this.createdAt = LocalDateTime.now();
        this.status = RoomStatus.OPEN;
    }

    public void close() {
        this.status = RoomStatus.CLOSED;
    }

    public void start() {
        this.status = RoomStatus.STARTED;
    }

    public void assignScenario(Scenario scenario) {
        this.scenario = scenario;
    }

    public void updatePatientInformation(String description, String preHistory) {
        this.description = description;
        this.preHistory = preHistory;
    }
}
