package be.pxl.healthcareapi.scenario.repository;

import be.pxl.healthcareapi.scenario.domein.ScenarioEvaluation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface ScenarioEvaluationRepository extends JpaRepository<ScenarioEvaluation, UUID> {
    Optional<ScenarioEvaluation> findByIdAndScenario_IdAndEvaluatorId(UUID id, UUID scenarioId, UUID evaluatorId);

    Optional<ScenarioEvaluation> findFirstByScenario_IdAndEvaluatorIdAndParticipant_IdOrderByEvaluatedAtDescIdDesc(
            UUID scenarioId, UUID evaluatorId, UUID participantId);

    void deleteByScenario_Id(UUID scenarioId);
}
