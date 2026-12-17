package be.pxl.healthcareapi.room.services;

import be.pxl.healthcareapi.defibrillator.dto.PacingStatusResponse;
import be.pxl.healthcareapi.room.domein.Room;
import be.pxl.healthcareapi.room.domein.RoomStatus;
import be.pxl.healthcareapi.scenario.domein.ScenarioStatus;
import be.pxl.healthcareapi.vitals.domein.VitalsSnapshot;
import be.pxl.healthcareapi.vitals.domein.rhythm.HeartRateRange;
import be.pxl.healthcareapi.vitals.domein.rhythm.PacingState;
import be.pxl.healthcareapi.vitals.domein.rhythm.RhythmType;
import be.pxl.healthcareapi.vitals.dto.RhythmInfo;
import be.pxl.healthcareapi.room.dto.RoomScenarioResponse;
import be.pxl.healthcareapi.vitals.dto.VitalsUpdateRequest;
import be.pxl.healthcareapi.vitals.dto.VitalsResponse;
import be.pxl.healthcareapi.exception.NotFoundException;
import be.pxl.healthcareapi.room.repository.RoomParticipantRepository;
import be.pxl.healthcareapi.room.repository.RoomRepository;
import be.pxl.healthcareapi.scenario.repository.ScenarioRepository;
import be.pxl.healthcareapi.vitals.services.VitalsRampService;
import lombok.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.MessagingException;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Map;
import java.util.HashMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;

@Service
public class RoomSimulationService implements RoomSimulationOperations {
    public enum Status { READY, RUNNING, PAUSED }
    public enum Action { START, PAUSE, RESTART }
    public record State(RoomScenarioResponse scenario, Status status, long elapsedMillis,
                        VitalsResponse vitals, RhythmInfo rhythm) {}
    public record StreamState(VitalsSnapshot vitals, RhythmType rhythm, PacingState pacing, boolean pacedCapture) {
        public StreamState(VitalsSnapshot vitals, RhythmType rhythm) {
            this(vitals, rhythm, PacingState.OFF, false);
        }
    }
    public record ShockFlatlineResult(String roomCode, long shockSequence, VitalsSnapshot flatline, double preShockHeartRate) {}

    private static final Logger log = LoggerFactory.getLogger(RoomSimulationService.class);
    private final RoomRepository rooms;
    private final RoomParticipantRepository participants;
    private final ScenarioRepository scenarios;
    private final SimpMessagingTemplate messaging;
    private final LongSupplier clock;
    private final Map<String, RoomSimulationSession> sessions = new ConcurrentHashMap<>();

    @Autowired
    public RoomSimulationService(RoomRepository rooms, RoomParticipantRepository participants,
                                 ScenarioRepository scenarios, SimpMessagingTemplate messaging) {
        this(rooms, participants, scenarios, messaging, () -> System.nanoTime() / 1_000_000);
    }

    RoomSimulationService(RoomRepository rooms, RoomParticipantRepository participants,
                          ScenarioRepository scenarios, SimpMessagingTemplate messaging, LongSupplier clock) {
        this.rooms = rooms;
        this.participants = participants;
        this.scenarios = scenarios;
        this.messaging = messaging;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    @Override
    public State get(String code, UUID userId) {
        return session(hostRoom(code, userId)).lecturerState(clock);
    }

    @Transactional(readOnly = true)
    @Override
    public VitalsResponse getVitals(String code, UUID userId) {
        Room room = startedRoom(code);
        requireMember(room, userId);
        RoomSimulationSession session = session(room);
        synchronized (session) {
            return session.status == Status.READY ? null : session.state(clock).vitals();
        }
    }

    @Transactional(readOnly = true)
    @Override
    public RhythmInfo getRhythm(String code, UUID userId) {
        Room room = startedRoom(code);
        requireMember(room, userId);
        RoomSimulationSession session = session(room);
        synchronized (session) {
            return session.status == Status.READY ? null : RhythmInfo.from(session.rhythm);
        }
    }

    @Transactional(readOnly = true)
    @Override
    public PacingStatusResponse getPacing(String code, UUID userId) {
        Room room = startedRoom(code);
        requireMember(room, userId);
        RoomSimulationSession session = session(room);
        synchronized (session) {
            return session.status == Status.READY
                    ? null
                    : PacingStatusResponse.from(session.pacing, session.vitals.heartRate());
        }
    }

    @Transactional(readOnly = true)
    @Override
    public PacingStatusResponse updatePacing(String code, UUID userId, PacingState pacing) {
        if (pacing == null) {
            throw new IllegalArgumentException("Pacing-instellingen zijn verplicht");
        }
        Room room = startedRoom(code);
        requireMember(room, userId);
        RoomSimulationSession session = session(room);
        synchronized (session) {
            if (session.status == Status.READY) {
                throw new IllegalStateException("Start eerst het scenario voordat je actieve hartstimulatie gebruikt.");
            }
            session.pacing = pacing;
            publish(room.getCode(), session);
            return PacingStatusResponse.from(session.pacing, session.vitals.heartRate());
        }
    }

    @Transactional(readOnly = true)
    @Override
    public State load(String code, UUID userId, UUID scenarioId) {
        Room room = hostRoom(code, userId);
        if (scenarioId == null) throw new IllegalArgumentException("scenarioId is verplicht");
        var scenario = scenarios.findById(scenarioId)
                .orElseThrow(() -> new NotFoundException("Scenario niet gevonden: " + scenarioId));
        if (scenario.getStatus() != ScenarioStatus.PUBLISHED) {
            throw new IllegalStateException("Je kunt alleen een gepubliceerd scenario laden.");
        }
        RoomSimulationSession session = session(room);
        synchronized (session) {
            session.pendingScenario = RoomScenarioResponse.from(scenario);
            session.pendingInitial = scenario.getInitialVitals();
            session.pendingVitals = session.pendingInitial;
            session.pendingInitialRhythm = RhythmType.SINUS;
            session.pendingRhythm = RhythmType.SINUS;
            return session.lecturerState(clock);
        }
    }

    @Transactional(readOnly = true)
    @Override
    public State control(String code, UUID userId, Action action) {
        Room room = hostRoom(code, userId);
        if (action == null) throw new IllegalArgumentException("action is verplicht");
        RoomSimulationSession session = session(room);
        synchronized (session) {
            applyAction(session, action);
            publish(room.getCode(), session);
            return session.lecturerState(clock);
        }
    }

    @Transactional(readOnly = true)
    @Override
    public State updateRhythm(String code, UUID userId, RhythmType type) {
        if (type == null) throw new IllegalArgumentException("Rhythm type is verplicht");
        Room room = hostRoom(code, userId);
        RoomSimulationSession session = session(room);
        synchronized (session) {
            double defaultBpm = type.heartRate().defaultBpm();
            if (session.pendingScenario != null) {
                session.pendingRhythm = type;
                session.pendingInitialRhythm = type;
                session.pendingVitals = session.pendingVitals.withHeartRate(defaultBpm);
                session.pendingInitial = session.pendingVitals;
                return session.lecturerState(clock);
            }
            session.rhythm = type;
            session.vitals = session.vitals.withHeartRate(defaultBpm);
            session.targetVitals = session.targetVitals.withHeartRate(defaultBpm);
            session.shockSequence++;
            session.pendingShockRecoveryHeartRate = null;
            if (session.status == Status.READY) {
                session.initialRhythm = type;
                session.initial = session.vitals;
            }
            publish(room.getCode(), session);
            return session.lecturerState(clock);
        }
    }

    @Transactional(readOnly = true)
    @Override
    public State updateVitals(String code, UUID userId, VitalsUpdateRequest update) {
        Room room = hostRoom(code, userId);
        validateNonHeartRateVitals(update);
        RoomSimulationSession session = session(room);
        synchronized (session) {
            boolean editingPending = session.pendingScenario != null;
            RhythmType activeRhythm = editingPending ? session.pendingRhythm : session.rhythm;
            validateHeartRate(update.heartRate(), activeRhythm.heartRate());
            VitalsSnapshot updated = getUpdated(update, editingPending, session);
            if (editingPending) {
                session.pendingVitals = updated;
                session.pendingInitial = updated;
                return session.lecturerState(clock);
            }
            session.targetVitals = updated;
            if (update.heartRate() != null) {
                session.shockSequence++;
                session.pendingShockRecoveryHeartRate = null;
            }
            if (session.status == Status.READY) {
                session.vitals = updated;
                session.initial = updated;
                publish(room.getCode(), session);
            }
            return session.lecturerState(clock);
        }
    }

    private static @NonNull VitalsSnapshot getUpdated(VitalsUpdateRequest update, boolean editingPending, RoomSimulationSession session) {
        VitalsSnapshot current = editingPending ? session.pendingVitals : session.targetVitals;
        VitalsSnapshot updated = new VitalsSnapshot(
                value(update.heartRate(), current.heartRate()),
                value(update.spo2(), current.spo2()),
                value(update.respRate(), current.respRate()),
                value(update.etco2(), current.etco2()),
                value(update.ampScale(), current.ampScale()),
                value(update.sysIbp(), current.sysIbp()),
                value(update.diasIbp(), current.diasIbp()),
                value(update.temperature(), current.temperature()));
        return updated;
    }

    private static double value(Double update, double current) {
        return update == null ? current : update;
    }

    private static void validateNonHeartRateVitals(VitalsUpdateRequest update) {
        if (update == null) throw new IllegalArgumentException("Vitale waarden zijn verplicht");
        if (update.heartRate() == null && update.spo2() == null && update.respRate() == null
                && update.etco2() == null && update.ampScale() == null && update.sysIbp() == null
                && update.diasIbp() == null && update.temperature() == null) {
            throw new IllegalArgumentException("Minstens één vitale waarde is verplicht");
        }

        validateRange("spo2", update.spo2(), 0, 100);
        validateRange("respRate", update.respRate(), 0, 60);
        validateRange("etco2", update.etco2(), 0, 100);
        validateRange("ampScale", update.ampScale(), 0.1, 3);
        validateRange("sysIbp", update.sysIbp(), 0, 300);
        validateRange("diasIbp", update.diasIbp(), 0, 300);
        validateRange("temperature", update.temperature(), 20, 45);
    }

    static void validateHeartRate(Double value, HeartRateRange range) {
        if (value == null || value == 0.0) return;
        validateRange("heartRate", value, range.min(), range.max());
    }

    private static void validateRange(String name, Double value, double min, double max) {
        if (value != null && (!Double.isFinite(value) || value < min || value > max)) {
            throw new IllegalArgumentException(name + " moet liggen tussen " + min + " en " + max);
        }
    }

    public Map<String, VitalsSnapshot> snapshots() {
        return sessions.entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey, entry -> {
            synchronized (entry.getValue()) {
                return entry.getValue().vitals;
            }
        }));
    }

    @Override
    public Map<String, StreamState> streamingStates() {
        Map<String, StreamState> visible = new HashMap<>();
        sessions.forEach((code, session) -> {
            synchronized (session) {
                if (session.status != Status.READY) {
                    visible.put(code, new StreamState(
                            session.effectiveVitals(),
                            session.rhythm,
                            session.pacing,
                            session.isPacingCaptured()));
                }
            }
        });
        return visible;
    }

    @Override
    public Map<String, VitalsSnapshot> streamingSnapshots() {
        Map<String, VitalsSnapshot> visible = new HashMap<>();
        streamingStates().forEach((code, state) -> visible.put(code, state.vitals()));
        return visible;
    }

    @Override
    public void endAfterCommit(String code) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sessions.remove(code.toUpperCase());
                }
            });
        } else {
            sessions.remove(code.toUpperCase());
        }
    }

    private Room startedRoom(String code) {
        Room room = rooms.findByCode(code.toUpperCase())
                .orElseThrow(() -> new NotFoundException("Room niet gevonden: " + code));
        if (room.getStatus() != RoomStatus.STARTED) {
            throw new IllegalStateException("De simulatie van deze room is niet actief.");
        }
        return room;
    }

    private Room hostRoom(String code, UUID userId) {
        Room room = startedRoom(code);
        if (!room.getOwnerId().equals(userId)) {
            throw new AccessDeniedException("Alleen de host kan het scenario bedienen.");
        }
        return room;
    }

    private void requireMember(Room room, UUID userId) {
        if (userId == null || (!room.getOwnerId().equals(userId)
                && !participants.existsByRoomIdAndUserId(room.getId(), userId))) {
            throw new AccessDeniedException("Je neemt niet deel aan deze room.");
        }
    }

    private RoomSimulationSession session(Room room) {
        return sessions.computeIfAbsent(room.getCode(), ignored -> createSession(room));
    }

    private RoomSimulationSession createSession(Room room) {
        var selected = room.getScenario();
        return new RoomSimulationSession(
                selected == null ? null : RoomScenarioResponse.from(selected),
                selected == null ? VitalsSnapshot.defaults() : selected.getInitialVitals());
    }

    private void applyAction(RoomSimulationSession session, Action action) {
        if ((action == Action.START || action == Action.RESTART) && session.pendingScenario != null) {
            session.activatePending();
        }
        switch (action) {
            case START -> start(session);
            case PAUSE -> pause(session);
            case RESTART -> restart(session);
        }
    }

    private void start(RoomSimulationSession session) {
        if (session.status == Status.RUNNING) {
            throw new IllegalStateException("Het scenario is al gestart.");
        }
        requireScenario(session);
        if (session.status != Status.PAUSED) resetVitals(session);
        session.startedAt = clock.getAsLong();
        session.status = Status.RUNNING;
    }

    private void pause(RoomSimulationSession session) {
        if (session.status != Status.RUNNING) {
            throw new IllegalStateException("Start het scenario voordat je pauzeert.");
        }
        session.elapsed = session.elapsedMillis(clock);
        session.status = Status.PAUSED;
    }

    private void restart(RoomSimulationSession session) {
        requireScenario(session);
        resetVitals(session);
        session.startedAt = clock.getAsLong();
        session.status = Status.RUNNING;
    }

    @Scheduled(fixedRate = 100)
    public void rampTick() {
        sessions.forEach((code, session) -> {
            synchronized (session) {
                if (session.status == Status.READY) {
                    return;
                }
                VitalsSnapshot before = session.vitals;
                VitalsSnapshot beforeEffective = session.effectiveVitals();
                boolean beforeCapturing = session.isPacingCaptured();
                VitalsSnapshot after = VitalsRampService.step(before, session.targetVitals);
                if (!after.equals(before)) {
                    session.vitals = after;
                    if (!session.effectiveVitals().equals(beforeEffective)) {
                        publishVitals(code, session);
                    }
                    if (session.isPacingCaptured() != beforeCapturing) {
                        publishPacing(code, session);
                    }
                }
            }
        });
    }

    private static void resetVitals(RoomSimulationSession session) {
        session.vitals = session.initial;
        session.targetVitals = session.initial;
        session.rhythm = session.initialRhythm;
        session.pacing = PacingState.OFF;
        session.elapsed = 0;
        session.shockSequence++;
        session.pendingShockRecoveryHeartRate = null;
    }

    @Transactional(readOnly = true)
    @Override
    public ShockFlatlineResult startShockFlatline(String code, UUID userId) {
        Room room = startedRoom(code);
        requireMember(room, userId);
        RoomSimulationSession session = session(room);
        synchronized (session) {
            if (session.status == Status.READY) {
                throw new IllegalStateException("Start eerst het scenario voordat je een schok toedient.");
            }
            session.pacing = PacingState.OFF;
            session.shockSequence++;
            VitalsSnapshot current = session.vitals;
            double preShockHeartRate = session.pendingShockRecoveryHeartRate != null
                    ? session.pendingShockRecoveryHeartRate
                    : current.heartRate();
            session.pendingShockRecoveryHeartRate = preShockHeartRate;
            VitalsSnapshot flatline = current.withHeartRate(0.0);
            session.vitals = flatline;
            session.targetVitals = session.targetVitals.withHeartRate(0.0);
            publish(room.getCode(), session);
            return new ShockFlatlineResult(room.getCode(), session.shockSequence, flatline, preShockHeartRate);
        }
    }

    @Override
    public void finishShockRecovery(String roomCode, long expectedSequence, double recoveredHeartRate) {
        String normalizedCode = roomCode.toUpperCase();
        RoomSimulationSession session = sessions.get(normalizedCode);
        if (session == null) {
            return;
        }
        synchronized (session) {
            if (session.shockSequence != expectedSequence || session.status == Status.READY) {
                return;
            }
            session.pendingShockRecoveryHeartRate = null;
            session.vitals = session.vitals.withHeartRate(recoveredHeartRate);
            session.targetVitals = session.targetVitals.withHeartRate(recoveredHeartRate);
            session.rhythm = RhythmType.SINUS;
            publish(normalizedCode, session);
        }
    }

    private static void requireScenario(RoomSimulationSession session) {
        if (session.scenario == null) throw new IllegalStateException("Laad eerst een scenario.");
    }

    private void publishVitals(String code, RoomSimulationSession session) {
        try {
            Object update = session.status == Status.READY
                    ? Map.of("available", false)
                    : VitalsResponse.from(session.effectiveVitals());
            messaging.convertAndSend("/topic/rooms/" + code + "/vitals", update);
        } catch (MessagingException exception) {
            log.warn("Kon de vitale waarden voor room {} niet versturen.", code, exception);
        }
    }

    private void publishRhythm(String code, RoomSimulationSession session) {
        try {
            Object update = session.status == Status.READY
                    ? Map.of("available", false)
                    : RhythmInfo.from(session.rhythm);
            messaging.convertAndSend("/topic/rooms/" + code + "/rhythm", update);
        } catch (MessagingException exception) {
            log.warn("Kon het hartritme voor room {} niet versturen.", code, exception);
        }
    }

    private void publishPacing(String code, RoomSimulationSession session) {
        try {
            Object update = session.status == Status.READY
                    ? Map.of("available", false)
                    : PacingStatusResponse.from(session.pacing, session.vitals.heartRate());
            messaging.convertAndSend("/topic/rooms/" + code + "/pacing", update);
        } catch (MessagingException exception) {
            log.warn("Kon de pacing-status voor room {} niet versturen.", code, exception);
        }
    }

    private void publishSimulationChanged(String code) {
        try {
            messaging.convertAndSend("/topic/rooms/" + code + "/simulation-changed", Boolean.TRUE);
        } catch (MessagingException exception) {
            log.warn("Kon de simulatie-update voor room {} niet versturen.", code, exception);
        }
    }

    private void publish(String code, RoomSimulationSession session) {
        publishVitals(code, session);
        publishRhythm(code, session);
        publishPacing(code, session);
        publishSimulationChanged(code);
    }

}
