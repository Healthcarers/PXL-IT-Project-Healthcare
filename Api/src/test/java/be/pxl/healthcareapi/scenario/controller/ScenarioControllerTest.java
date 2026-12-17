package be.pxl.healthcareapi.scenario.controller;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ScenarioControllerTest {
    private static final String SCENARIOS = "/api/scenarios";
    private static final String SCENARIO = """
            {
                "name": "Monitorsimulatie",
                "description": "Oefenen met de trainingsmonitor.",
                "initialVitals": {
                    "heartRate": 105, "spo2": 94, "respRate": 20, "etco2": 36,
                    "ampScale": 1.2, "sysIbp": 118, "diasIbp": 76, "temperature": 38.2
                },
                "feedbackItems": ["Monitor gecontroleerd", "Observaties gerapporteerd"]
            }
            """;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void legacyScenariosAndRequestsWithoutTemperatureUseDefault() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        var id = createScenario(lector);
        jdbcTemplate.update("update scenarios set temperature = null where id = ?", UUID.fromString(id));
        mockMvc.perform(get(SCENARIOS + "/{id}", id).with(lector))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.initialVitals.temperature").value(36.5));

        var legacyRequest = SCENARIO.replace(", \"temperature\": 38.2", "");
        mockMvc.perform(post(SCENARIOS).with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content(legacyRequest))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.initialVitals.temperature").value(36.5));
    }

    @Test
    void allowsScenarioWithoutFeedbackItems() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        var body = """
                {
                    "name": "Leeg scenario",
                    "description": "Een scenario zonder checklist",
                    "initialVitals": {
                        "heartRate": 75, "spo2": 98, "respRate": 16, "etco2": 38,
                        "ampScale": 1.0, "sysIbp": 120, "diasIbp": 80, "temperature": 36.5
                    }
                }
                """;

        mockMvc.perform(post(SCENARIOS).with(lector).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.feedbackItems").isEmpty());
    }

    @Test
    void storesScenarioAndManualEvaluationWithoutChangingLiveVitals() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        var scenarioId = createScenario(lector);

        mockMvc.perform(get(SCENARIOS).with(lector))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(scenarioId)));
        mockMvc.perform(get(SCENARIOS + "/{id}", scenarioId).with(lector))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Monitorsimulatie"))
                .andExpect(jsonPath("$.description").value("Oefenen met de trainingsmonitor."))
                .andExpect(jsonPath("$.initialVitals.heartRate").value(105))
                .andExpect(jsonPath("$.initialVitals.spo2").value(94))
                .andExpect(jsonPath("$.initialVitals.respRate").value(20))
                .andExpect(jsonPath("$.initialVitals.etco2").value(36))
                .andExpect(jsonPath("$.initialVitals.ampScale").value(1.2))
                .andExpect(jsonPath("$.initialVitals.sysIbp").value(118))
                .andExpect(jsonPath("$.initialVitals.diasIbp").value(76))
                .andExpect(jsonPath("$.initialVitals.temperature").value(38.2))
                .andExpect(jsonPath("$.feedbackItems[0]").value("Monitor gecontroleerd"))
                .andExpect(jsonPath("$.feedbackItems[1]").value("Observaties gerapporteerd"));

        var evaluation = mockMvc.perform(post(SCENARIOS + "/{id}/evaluations", scenarioId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"results\":[true,false]}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var evaluationId = objectMapper.readTree(evaluation).path("id").asString();
        var evaluationPath = SCENARIOS + "/{id}/evaluations/{evaluationId}";

        mockMvc.perform(get(evaluationPath, scenarioId, evaluationId).with(lector))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarioId").value(scenarioId))
                .andExpect(jsonPath("$.evaluatedAt").exists())
                .andExpect(jsonPath("$.results[0]").value(true))
                .andExpect(jsonPath("$.results[1]").value(false));
        mockMvc.perform(get(evaluationPath, scenarioId, evaluationId).with(auth("LECTOR", UUID.randomUUID())))
                .andExpect(status().isNotFound());
    }

    @Test
    void storesFeedbackForTheSelectedParticipantInTheStartedRoom() throws Exception {
        UUID lectorId = UUID.randomUUID();
        UUID learnerId = UUID.randomUUID();
        var lector = auth("LECTOR", lectorId);
        var roomResponse = mockMvc.perform(post("/api/rooms").with(lector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Feedback room\",\"description\":\"Oefening\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var roomCode = objectMapper.readTree(roomResponse).path("code").asString();
        var participantResponse = mockMvc.perform(post("/api/rooms/{code}/join", roomCode)
                        .with(auth("CURSIST", learnerId)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        var participantId = objectMapper.readTree(participantResponse).path("id").asString();
        var scenarioId = createScenario(lector);
        String participantEvaluationPath = SCENARIOS + "/{id}/evaluations/participant";

        mockMvc.perform(get(participantEvaluationPath, scenarioId).with(lector)
                        .param("roomCode", roomCode)
                        .param("participantId", participantId))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/rooms/{code}/start", roomCode).with(lector))
                .andExpect(status().isOk());

        mockMvc.perform(get(participantEvaluationPath, scenarioId).with(lector)
                        .param("roomCode", roomCode)
                        .param("participantId", participantId))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(participantEvaluationPath, UUID.randomUUID()).with(lector)
                        .param("roomCode", roomCode)
                        .param("participantId", participantId))
                .andExpect(status().isNotFound());

        var membersResponse = mockMvc.perform(get("/api/rooms/{code}/members", roomCode).with(lector))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String hostParticipantId = null;
        for (var member : objectMapper.readTree(membersResponse)) {
            if (lectorId.toString().equals(member.path("userId").asString())) {
                hostParticipantId = member.path("id").asString();
                break;
            }
        }
        org.junit.jupiter.api.Assertions.assertNotNull(hostParticipantId);

        var request = """
                {
                    "roomCode": "%s",
                    "participantId": "%s",
                    "results": [true, false]
                }
                """.formatted(roomCode, participantId);
        var savedEvaluation = mockMvc.perform(post(SCENARIOS + "/{id}/evaluations", scenarioId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.participantId").value(participantId))
                .andExpect(jsonPath("$.results[0]").value(true))
                .andExpect(jsonPath("$.results[1]").value(false))
                .andReturn().getResponse().getContentAsString();
        var evaluationId = objectMapper.readTree(savedEvaluation).path("id").asString();

        var updatedEvaluation = mockMvc.perform(post(SCENARIOS + "/{id}/evaluations", scenarioId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request.replace("[true, false]", "[null, true]")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(evaluationId))
                .andExpect(jsonPath("$.results[0]").value(nullValue()))
                .andExpect(jsonPath("$.results[1]").value(true))
                .andReturn().getResponse().getContentAsString();
        org.junit.jupiter.api.Assertions.assertEquals(evaluationId,
                objectMapper.readTree(updatedEvaluation).path("id").asString());

        mockMvc.perform(get(SCENARIOS + "/{id}/evaluations/{evaluationId}", scenarioId, evaluationId).with(lector))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.participantId").value(participantId))
                .andExpect(jsonPath("$.results[0]").value(nullValue()))
                .andExpect(jsonPath("$.results[1]").value(true));
        mockMvc.perform(get(participantEvaluationPath, scenarioId).with(lector)
                        .param("roomCode", roomCode)
                        .param("participantId", participantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[0]").value(nullValue()))
                .andExpect(jsonPath("$.results[1]").value(true));
        mockMvc.perform(get(participantEvaluationPath, scenarioId)
                        .with(auth("LECTOR", UUID.randomUUID()))
                        .param("roomCode", roomCode)
                        .param("participantId", participantId))
                .andExpect(status().isForbidden());

        mockMvc.perform(post(SCENARIOS + "/{id}/evaluations", scenarioId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(request.replace(participantId, UUID.randomUUID().toString())))
                .andExpect(status().isNotFound());

        String hostRequest = """
                {
                    "roomCode": "%s",
                    "participantId": "%s",
                    "results": [true, false]
                }
                """.formatted(roomCode, hostParticipantId);
        mockMvc.perform(post(SCENARIOS + "/{id}/evaluations", scenarioId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content(hostRequest))
                .andExpect(status().isBadRequest());

        mockMvc.perform(patch("/api/rooms/{code}/close", roomCode).with(lector))
                .andExpect(status().isOk());
        mockMvc.perform(get(participantEvaluationPath, scenarioId).with(lector)
                        .param("roomCode", roomCode)
                        .param("participantId", participantId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[1]").value(true));
        mockMvc.perform(post(SCENARIOS + "/{id}/evaluations", scenarioId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isBadRequest());
    }

    @Test
    void addsFeedbackItemsToPublishedScenariosWithoutEditingExistingItems() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        var scenarioId = createScenario(lector);
        var path = SCENARIOS + "/{id}/feedback-items";

        mockMvc.perform(post(path, scenarioId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"item\":\"Cursist controleert omgeving\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.feedbackItems[2]").value("Cursist controleert omgeving"));
        mockMvc.perform(get(SCENARIOS + "/{id}", scenarioId).with(lector))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.feedbackItems[2]").value("Cursist controleert omgeving"));

        mockMvc.perform(post(path, scenarioId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"item\":\"cursist controleert omgeving\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post(path, scenarioId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"item\":\" \"}"))
                .andExpect(status().isBadRequest());

        var draftBody = SCENARIO.replace("\"name\":", "\"status\": \"DRAFT\", \"name\":");
        var draftResponse = mockMvc.perform(post(SCENARIOS).with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content(draftBody))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        var draftId = objectMapper.readTree(draftResponse).path("id").asString();
        mockMvc.perform(post(path, draftId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"item\":\"Extra item\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void requiresCompleteAndInRangeInitialVitalsAndNonblankChecklistItems() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        for (String invalid : new String[]{
                SCENARIO.replace("\"heartRate\": 105, ", ""),
                SCENARIO.replace("\"spo2\": 94", "\"spo2\": 101"),
                SCENARIO.replace("\"temperature\": 38.2", "\"temperature\": 45.1"),
                SCENARIO.replace("Monitor gecontroleerd", " ")
        }) {
            mockMvc.perform(post(SCENARIOS).with(lector).contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void rejectsDiastolicPressureEqualToOrHigherThanSystolic() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        for (String invalid : new String[]{
                SCENARIO.replace("\"diasIbp\": 76", "\"diasIbp\": 118"),
                SCENARIO.replace("\"diasIbp\": 76", "\"diasIbp\": 130")
        }) {
            mockMvc.perform(post(SCENARIOS).with(lector).contentType(MediaType.APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }

        var id = createScenario(lector);
        var draftBody = SCENARIO.replace("\"name\":", "\"status\": \"DRAFT\", \"name\":");
        mockMvc.perform(put(SCENARIOS + "/{id}", id).with(lector).contentType(MediaType.APPLICATION_JSON)
                        .content(draftBody.replace("\"diasIbp\": 76", "\"diasIbp\": 130")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void allowsZeroBloodPressureForCardiacArrestScenario() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        var arrest = SCENARIO.replace("\"sysIbp\": 118, \"diasIbp\": 76", "\"sysIbp\": 0, \"diasIbp\": 0");
        mockMvc.perform(post(SCENARIOS).with(lector).contentType(MediaType.APPLICATION_JSON).content(arrest))
                .andExpect(status().isCreated());
    }

    @Test
    void requiresExactlyOneExplicitResultPerFeedbackItem() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        var scenarioId = createScenario(lector);
        for (String invalid : new String[]{"[true]", "[true,false,true]"}) {
            mockMvc.perform(post(SCENARIOS + "/{id}/evaluations", scenarioId).with(lector)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"results\":" + invalid + "}"))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void storesNeutralEvaluationResult() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        var scenarioId = createScenario(lector);
        var response = mockMvc.perform(post(SCENARIOS + "/{id}/evaluations", scenarioId).with(lector)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"results\":[true,null]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.results[0]").value(true))
                .andExpect(jsonPath("$.results[1]").value(nullValue()))
                .andReturn().getResponse().getContentAsString();
        var evaluationId = objectMapper.readTree(response).path("id").asString();

        mockMvc.perform(get(SCENARIOS + "/{id}/evaluations/{evaluationId}", scenarioId, evaluationId).with(lector))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.results[1]").value(nullValue()));
    }

    @Test
    void updatesAndPublishesDraftInPlaceBeforeAllowingEvaluation() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        var draftBody = SCENARIO.replace("\"name\":", "\"status\": \"DRAFT\", \"name\":");
        var draft = mockMvc.perform(post(SCENARIOS).with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content(draftBody))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andReturn().getResponse().getContentAsString();
        var id = objectMapper.readTree(draft).path("id").asString();
        var path = SCENARIOS + "/" + id;

        mockMvc.perform(post(path + "/evaluations").with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"results\":[true,false]}"))
                .andExpect(status().isConflict());
        mockMvc.perform(put(path).with(lector).contentType(MediaType.APPLICATION_JSON)
                        .content(draftBody.replace("Monitorsimulatie", "Gewijzigd concept")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));
        mockMvc.perform(get(path).with(lector))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Gewijzigd concept"));
        var publishBody = SCENARIO.replace("\"name\":", "\"status\": \"PUBLISHED\", \"name\":")
                .replace("Monitor gecontroleerd", "Monitor beoordeeld");
        mockMvc.perform(put(path).with(lector).contentType(MediaType.APPLICATION_JSON).content(publishBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id))
                .andExpect(jsonPath("$.status").value("PUBLISHED"))
                .andExpect(jsonPath("$.feedbackItems[0]").value("Monitor beoordeeld"));
        mockMvc.perform(post(path + "/evaluations").with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"results\":[true,false]}"))
                .andExpect(status().isCreated());
        mockMvc.perform(put(path).with(lector).contentType(MediaType.APPLICATION_JSON).content(draftBody))
                .andExpect(status().isConflict());
    }

    @Test
    void deletesOnlyTheRequestedScenarioAndItsEvaluations() throws Exception {
        var lector = auth("LECTOR", UUID.randomUUID());
        var otherLector = auth("LECTOR", UUID.randomUUID());
        var scenarioId = createScenario(lector);
        var retainedId = createScenario(lector);
        var evaluationPath = SCENARIOS + "/" + scenarioId + "/evaluations";
        var evaluationBody = "{\"results\":[true,false]}";
        var response = mockMvc.perform(post(evaluationPath).with(otherLector)
                        .contentType(MediaType.APPLICATION_JSON).content(evaluationBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var evaluationId = objectMapper.readTree(response).path("id").asString();
        var retainedPath = SCENARIOS + "/" + retainedId + "/evaluations";
        var retainedResponse = mockMvc.perform(post(retainedPath).with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content(evaluationBody))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        var retainedEvaluationId = objectMapper.readTree(retainedResponse).path("id").asString();

        mockMvc.perform(delete(SCENARIOS + "/{id}", scenarioId).with(auth("CURSIST", UUID.randomUUID())))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete(SCENARIOS + "/{id}", scenarioId).with(lector))
                .andExpect(status().isNoContent());
        mockMvc.perform(get(SCENARIOS).with(lector))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", not(hasItem(scenarioId))))
                .andExpect(jsonPath("$[*].id", hasItem(retainedId)));
        mockMvc.perform(get(evaluationPath + "/{id}", evaluationId).with(otherLector))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(retainedPath + "/{id}", retainedEvaluationId).with(lector))
                .andExpect(status().isOk());
        mockMvc.perform(delete(SCENARIOS + "/{id}", scenarioId).with(lector))
                .andExpect(status().isNotFound());
    }

    @Test
    void restrictsScenarioApiToLectors() throws Exception {
        mockMvc.perform(get(SCENARIOS)).andExpect(status().isUnauthorized());
        mockMvc.perform(post(SCENARIOS).with(auth("CURSIST", UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON).content(SCENARIO))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SCENARIOS + "/{id}/evaluations", UUID.randomUUID())
                        .with(auth("CURSIST", UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"results\":[true]}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post(SCENARIOS + "/{id}/feedback-items", UUID.randomUUID())
                        .with(auth("CURSIST", UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"item\":\"Extra item\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(put(SCENARIOS + "/{id}", UUID.randomUUID())
                        .with(auth("CURSIST", UUID.randomUUID()))
                        .contentType(MediaType.APPLICATION_JSON).content(SCENARIO))
                .andExpect(status().isForbidden());
    }

    private String createScenario(JwtRequestPostProcessor lector) throws Exception {
        var response = mockMvc.perform(post(SCENARIOS).with(lector)
                        .contentType(MediaType.APPLICATION_JSON).content(SCENARIO))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("id").asString();
    }

    private static JwtRequestPostProcessor auth(String role, UUID userId) {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
