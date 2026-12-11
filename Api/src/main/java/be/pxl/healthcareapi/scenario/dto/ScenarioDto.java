package be.pxl.healthcareapi.scenario.dto;

import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.vitals.dto.VitalsUpdateRequest;
import be.pxl.healthcareapi.scenario.domein.ScenarioStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class ScenarioDto {
    private ScenarioDto() {
    }

    public record Create(
            @NotBlank @Size(max = 255) String name,
            @NotBlank @Size(max = 1000) String description,
            @NotNull VitalsUpdateRequest initialVitals,
            @Size(max = 100) List<@NotBlank @Size(max = 500) String> feedbackItems,
            ScenarioStatus status
    ) {
        public Create {
            feedbackItems = feedbackItems == null ? List.of() : feedbackItems;
            if (status == null) {
                status = ScenarioStatus.PUBLISHED;
            }
        }
    }

    public record Details(
            UUID id, String name, String description, VitalsResponse initialVitals, List<String> feedbackItems,
            ScenarioStatus status
    ) {
    }

    public record AddFeedbackItem(@NotBlank @Size(max = 500) String item) {
    }

    public record Evaluate(
            @Size(max = 100) List<Boolean> results,
            UUID participantId,
            @Pattern(regexp = "(?i)[A-Z0-9]{6}") String roomCode
    ) {
        public Evaluate {
            results = results == null ? List.of() : results;
        }
    }

    public record Evaluation(
            UUID id, UUID scenarioId, UUID evaluatorId, UUID participantId, Instant evaluatedAt,
            List<Boolean> results
    ) {
    }
}
