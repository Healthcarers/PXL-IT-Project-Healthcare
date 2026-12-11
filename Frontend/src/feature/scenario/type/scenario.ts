import type { VitalsResponse } from "../../vitals/type/vitals";

export type ScenarioStatus = "DRAFT" | "PUBLISHED";

export interface ScenarioInput {
  name: string;
  description: string;
  initialVitals: VitalsResponse;
  feedbackItems: string[];
  status: ScenarioStatus;
}

export interface Scenario extends ScenarioInput {
  id: string;
}

export interface ScenarioEvaluationInput {
  roomCode: string;
  participantId: string;
  results: (boolean | null)[];
}

export interface ScenarioEvaluation {
  id: string;
  scenarioId: string;
  evaluatorId: string;
  participantId: string | null;
  evaluatedAt: string;
  results: (boolean | null)[];
}

export type SavedScenarioEvaluation = ScenarioEvaluation | null;
