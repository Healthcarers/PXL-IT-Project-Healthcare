package be.pxl.healthcareapi.scenario.services;

import be.pxl.healthcareapi.scenario.domein.Scenario;
import be.pxl.healthcareapi.scenario.domein.ScenarioEvaluation;
import be.pxl.healthcareapi.scenario.domein.ScenarioStatus;
import be.pxl.healthcareapi.scenario.dto.ScenarioDto;
import be.pxl.healthcareapi.room.domein.Room;
import be.pxl.healthcareapi.room.domein.RoomParticipant;
import be.pxl.healthcareapi.room.domein.RoomStatus;
import be.pxl.healthcareapi.room.repository.RoomParticipantRepository;
import be.pxl.healthcareapi.room.repository.RoomRepository;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.exception.BadRequestException;
import be.pxl.healthcareapi.exception.NotFoundException;
import be.pxl.healthcareapi.scenario.repository.ScenarioEvaluationRepository;
import be.pxl.healthcareapi.scenario.repository.ScenarioRepository;
import be.pxl.healthcareapi.vitals.services.VitalsService;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class ScenarioService {
    private static final int MAX_FEEDBACK_ITEMS = 100;

    private final ScenarioRepository scenarioRepository;
    private final ScenarioEvaluationRepository evaluationRepository;
    private final RoomRepository roomRepository;
    private final RoomParticipantRepository roomParticipantRepository;

    public ScenarioService(ScenarioRepository scenarioRepository, ScenarioEvaluationRepository evaluationRepository,
                           RoomRepository roomRepository, RoomParticipantRepository roomParticipantRepository) {
        this.scenarioRepository = scenarioRepository;
        this.evaluationRepository = evaluationRepository;
        this.roomRepository = roomRepository;
        this.roomParticipantRepository = roomParticipantRepository;
    }

    @Transactional
    public ScenarioDto.Details create(ScenarioDto.Create request) {
        validateBloodPressure(request);
        Scenario scenario = new Scenario(
                request.name().strip(), request.description().strip(),
                VitalsService.initialSnapshot(request.initialVitals()),
                cleanFeedbackItems(request), request.status());
        return toDetails(scenarioRepository.save(scenario));
    }

    @Transactional
    public ScenarioDto.Details updateDraft(UUID id, ScenarioDto.Create request) {
        validateBloodPressure(request);
        Scenario scenario = findScenarioForUpdate(id);
        scenario.updateDraft(request.name().strip(), request.description().strip(),
                VitalsService.initialSnapshot(request.initialVitals()), cleanFeedbackItems(request), request.status());
        return toDetails(scenario);
    }

    @Transactional
    public ScenarioDto.Details addFeedbackItem(UUID id, ScenarioDto.AddFeedbackItem request) {
        Scenario scenario = findScenarioForUpdate(id);
        String item = request.item().strip();
        if (scenario.getFeedbackItems().size() >= MAX_FEEDBACK_ITEMS) {
            throw new BadRequestException("Een scenario kan maximaal 100 feedbackitems bevatten.");
        }
        if (scenario.getFeedbackItems().stream().anyMatch(existing ->
                existing.equalsIgnoreCase(item))) {
            throw new BadRequestException("Dit feedbackitem bestaat al in het scenario.");
        }
        scenario.addFeedbackItem(item);
        return toDetails(scenario);
    }

    @Transactional
    public void delete(UUID id) {
        Scenario scenario = findScenarioForUpdate(id);
        evaluationRepository.deleteByScenario_Id(id);
        scenarioRepository.delete(scenario);
    }

    public List<ScenarioDto.Details> list() {
        return scenarioRepository.findAll(Sort.by("name", "id")).stream().map(ScenarioService::toDetails).toList();
    }

    public ScenarioDto.Details get(UUID id) {
        return toDetails(findScenario(id));
    }

    @Transactional
    public ScenarioDto.Evaluation evaluate(UUID id, UUID evaluatorId, ScenarioDto.Evaluate request) {
        Scenario scenario = findScenarioForUpdate(id);
        if (scenario.getStatus() != ScenarioStatus.PUBLISHED) {
            throw new IllegalStateException("Publiceer het scenario voordat je het beoordeelt.");
        }
        List<Boolean> results = request.results();
        if (results.size() != scenario.getFeedbackItems().size()) {
            throw new BadRequestException("Geef precies een beoordeling per feedbackitem.");
        }
        RoomParticipant participant = resolveParticipant(evaluatorId, request, true);
        if (participant != null) {
            Optional<ScenarioEvaluation> existing = evaluationRepository
                    .findFirstByScenario_IdAndEvaluatorIdAndParticipant_IdOrderByEvaluatedAtDescIdDesc(
                            id, evaluatorId, participant.getId());
            if (existing.isPresent()) {
                ScenarioEvaluation evaluation = existing.get();
                evaluation.replaceResults(results);
                return toEvaluation(evaluationRepository.save(evaluation));
            }
        }
        return toEvaluation(evaluationRepository.save(
                new ScenarioEvaluation(scenario, evaluatorId, participant, results)));
    }

    public ScenarioDto.Evaluation getEvaluation(UUID scenarioId, UUID evaluationId, UUID evaluatorId) {
        return evaluationRepository.findByIdAndScenario_IdAndEvaluatorId(evaluationId, scenarioId, evaluatorId)
                .map(ScenarioService::toEvaluation)
                .orElseThrow(() -> new NotFoundException("Evaluatie niet gevonden: " + evaluationId));
    }

    public Optional<ScenarioDto.Evaluation> getEvaluationForParticipant(UUID scenarioId, UUID evaluatorId,
                                                                        String roomCode, UUID participantId) {
        findScenario(scenarioId);
        RoomParticipant participant = resolveParticipant(evaluatorId, roomCode, participantId, false);
        return evaluationRepository
                .findFirstByScenario_IdAndEvaluatorIdAndParticipant_IdOrderByEvaluatedAtDescIdDesc(
                        scenarioId, evaluatorId, participant.getId())
                .map(ScenarioService::toEvaluation);
    }

    private Scenario findScenario(UUID id) {
        return scenarioRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Scenario niet gevonden: " + id));
    }

    private Scenario findScenarioForUpdate(UUID id) {
        return scenarioRepository.findForUpdate(id)
                .orElseThrow(() -> new NotFoundException("Scenario niet gevonden: " + id));
    }

    private RoomParticipant resolveParticipant(UUID evaluatorId, ScenarioDto.Evaluate request,
                                               boolean requireStartedRoom) {
        if (request.participantId() == null && request.roomCode() == null) return null;
        if (request.participantId() == null || request.roomCode() == null) {
            throw new BadRequestException("Roomcode en cursist zijn allebei verplicht.");
        }

        return resolveParticipant(evaluatorId, request.roomCode(), request.participantId(), requireStartedRoom);
    }

    private RoomParticipant resolveParticipant(UUID evaluatorId, String roomCode, UUID participantId,
                                               boolean requireStartedRoom) {
        Room room = roomRepository.findByCode(roomCode.toUpperCase(Locale.ROOT))
                .orElseThrow(() -> new NotFoundException("Room niet gevonden: " + roomCode));
        if (!room.getOwnerId().equals(evaluatorId)) {
            throw new AccessDeniedException("Alleen de lector van de room heeft toegang tot feedback.");
        }
        if (requireStartedRoom && room.getStatus() != RoomStatus.STARTED) {
            throw new BadRequestException("Feedback kan alleen tijdens een gestarte room worden opgeslagen.");
        }
        if (!requireStartedRoom && room.getStatus() == RoomStatus.OPEN) {
            throw new BadRequestException("Feedback is pas beschikbaar nadat de room is gestart.");
        }
        RoomParticipant participant = roomParticipantRepository.findByIdAndRoomId(participantId, room.getId())
                .orElseThrow(() -> new NotFoundException("Cursist niet gevonden in deze room."));
        if (participant.getUserId().equals(room.getOwnerId())) {
            throw new BadRequestException("De lector kan niet als cursist worden beoordeeld.");
        }
        return participant;
    }

    private static ScenarioDto.Details toDetails(Scenario scenario) {
        return new ScenarioDto.Details(scenario.getId(), scenario.getName(), scenario.getDescription(),
                VitalsResponse.from(scenario.getInitialVitals()), List.copyOf(scenario.getFeedbackItems()),
                scenario.getStatus());
    }

    private static void validateBloodPressure(ScenarioDto.Create request) {
        Double sys = request.initialVitals().sysIbp();
        Double dias = request.initialVitals().diasIbp();
        if (sys != null && dias != null && dias > 0 && dias >= sys) {
            throw new BadRequestException("De diastolische bloeddruk moet lager zijn dan de systolische bloeddruk.");
        }
    }

    private static List<String> cleanFeedbackItems(ScenarioDto.Create request) {
        return request.feedbackItems().stream().map(String::strip).toList();
    }

    private static ScenarioDto.Evaluation toEvaluation(ScenarioEvaluation evaluation) {
        return new ScenarioDto.Evaluation(evaluation.getId(), evaluation.getScenario().getId(),
                evaluation.getEvaluatorId(),
                evaluation.getParticipant() == null ? null : evaluation.getParticipant().getId(),
                evaluation.getEvaluatedAt(),
                Collections.unmodifiableList(new ArrayList<>(evaluation.getResults())));
    }
}
