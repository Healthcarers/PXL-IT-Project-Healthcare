import api from "../../login/services/refreshService.ts";
import type {
  Scenario,
  ScenarioEvaluation,
  ScenarioEvaluationInput,
  ScenarioInput,
  SavedScenarioEvaluation,
} from "../type/scenario.ts";

export type { Scenario, ScenarioInput } from "../type/scenario.ts";

export const scenarioService = {
  async list() {
    return (await api.get<Scenario[]>("/scenarios")).data;
  },

  async get(id: string) {
    return (await api.get<Scenario>(`/scenarios/${encodeURIComponent(id)}`))
      .data;
  },

  async addFeedbackItem(id: string, item: string) {
    return (
      await api.post<Scenario>(
        `/scenarios/${encodeURIComponent(id)}/feedback-items`,
        { item },
      )
    ).data;
  },

  async evaluate(id: string, evaluation: ScenarioEvaluationInput) {
    return (
      await api.post<ScenarioEvaluation>(
        `/scenarios/${encodeURIComponent(id)}/evaluations`,
        evaluation,
      )
    ).data;
  },

  async getEvaluation(id: string, roomCode: string, participantId: string) {
    return (
      await api.get<SavedScenarioEvaluation>(
        `/scenarios/${encodeURIComponent(id)}/evaluations/participant`,
        { params: { roomCode, participantId } },
      )
    ).data;
  },

  async remove(id: string) {
    await api.delete(`/scenarios/${id}`);
  },

  async save(scenario: ScenarioInput, draftId?: string) {
    return draftId
      ? (await api.put<Scenario>(`/scenarios/${draftId}`, scenario)).data
      : (await api.post<Scenario>("/scenarios", scenario)).data;
  },
};
