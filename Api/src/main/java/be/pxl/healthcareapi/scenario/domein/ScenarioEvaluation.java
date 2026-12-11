package be.pxl.healthcareapi.scenario.domein;

import be.pxl.healthcareapi.room.domein.RoomParticipant;
import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "scenario_evaluations")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ScenarioEvaluation {
    @Id
    @GeneratedValue
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "scenario_id", nullable = false)
    private Scenario scenario;

    @Column(nullable = false)
    private UUID evaluatorId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "participant_id")
    private RoomParticipant participant;

    @Column(nullable = false)
    private Instant evaluatedAt;

    @ElementCollection
    @CollectionTable(name = "scenario_evaluation_results", joinColumns = @JoinColumn(name = "evaluation_id"))
    @OrderColumn(name = "item_position")
    @Column(name = "met", nullable = false)
    private List<Boolean> results = new ArrayList<>();

    @ElementCollection
    @CollectionTable(name = "scenario_evaluation_neutral_items",
            joinColumns = @JoinColumn(name = "evaluation_id"))
    @Column(name = "item_position", nullable = false)
    private List<Integer> neutralPositions = new ArrayList<>();

    public ScenarioEvaluation(Scenario scenario, UUID evaluatorId, List<Boolean> results) {
        this(scenario, evaluatorId, null, results);
    }

    public ScenarioEvaluation(Scenario scenario, UUID evaluatorId, RoomParticipant participant,
                              List<Boolean> results) {
        this.scenario = scenario;
        this.evaluatorId = evaluatorId;
        this.participant = participant;
        replaceResults(results);
    }

    public void replaceResults(List<Boolean> results) {
        this.evaluatedAt = Instant.now();
        this.results.clear();
        this.neutralPositions.clear();
        for (int index = 0; index < results.size(); index++) {
            Boolean result = results.get(index);
            this.results.add(Boolean.TRUE.equals(result));
            if (result == null) {
                this.neutralPositions.add(index);
            }
        }
    }

    public List<Boolean> getResults() {
        List<Boolean> values = new ArrayList<>(results);
        for (Integer position : neutralPositions) {
            if (position >= 0 && position < values.size()) {
                values.set(position, null);
            }
        }
        return values;
    }
}
