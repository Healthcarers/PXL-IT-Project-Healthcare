import api from "../../login/services/refreshService";
import type { RoomScenario } from "../types/room";
import type { VitalsResponse } from "../../vitals/composable/useVitals";

export const ECG_ACQUISITION_DURATION_MS = 10_000;

export type SimulationAction = "START" | "PAUSE" | "RESTART";
export interface RhythmInfo {
  type: string;
  min: number;
  defaultBpm: number;
  max: number;
}
export interface RoomSimulation {
  scenario: RoomScenario | null;
  status: "READY" | "RUNNING" | "PAUSED";
  elapsedMillis: number;
  vitals: VitalsResponse;
  rhythm?: RhythmInfo;
}

export type EcgLeadKey =
  | "I"
  | "II"
  | "III"
  | "aVR"
  | "aVL"
  | "aVF"
  | "V1"
  | "V2"
  | "V3"
  | "V4"
  | "V5"
  | "V6";

export interface TwelveLeadEcgCapture {
  sampleRate: number;
  durationSeconds: number;
  heartRate: number;
  capturedAt: string;
  leads: Record<EcgLeadKey, number[]>;
}

function path(code: string) {
  return `/rooms/${encodeURIComponent(code)}/simulation`;
}

export const roomSimulationService = {
  async get(code: string) {
    return (await api.get<RoomSimulation>(path(code))).data;
  },
  async load(code: string, scenarioId: string) {
    return (
      await api.put<RoomSimulation>(`${path(code)}/scenario`, { scenarioId })
    ).data;
  },
  async control(code: string, action: SimulationAction) {
    return (await api.post<RoomSimulation>(path(code), { action })).data;
  },
  async updateVitals(code: string, update: Partial<VitalsResponse>) {
    return (await api.patch<RoomSimulation>(`${path(code)}/vitals`, update))
      .data;
  },
  async listRhythms() {
    return (await api.get<RhythmInfo[]>("/rhythms")).data;
  },
  async updateRhythm(code: string, type: string) {
    return (
      await api.put<RoomSimulation>(`${path(code)}/rhythm`, { type })
    ).data;
  },
  async isSimulationActive(code: string): Promise<boolean> {
    const response = await api.get<RhythmInfo>(
      `/rooms/${encodeURIComponent(code)}/rhythm`,
    );
    return response.status !== 204 && Boolean(response.data);
  },
  async captureTwelveLeadEcg(code: string): Promise<TwelveLeadEcgCapture | null> {
    const response = await api.get<TwelveLeadEcgCapture>(
      `/rooms/${encodeURIComponent(code)}/ecg/12-lead`,
    );
    if (response.status === 204 || !response.data) {
      return null;
    }
    return response.data;
  },
};
