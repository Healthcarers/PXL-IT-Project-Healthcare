import api from "../../login/services/refreshService.ts";
import type { VitalsResponse } from "../../vitals/type/vitals.ts";

export interface DeliverShockPayload {
  energyJoules: number;
  roomCode?: string;
}

export interface UpdatePacingPayload {
  active: boolean;
  ratePpm: number;
  currentMa: number;
  roomCode?: string;
}

export interface PacingStatusResponse {
  active: boolean;
  ratePpm: number;
  currentMa: number;
  capturing: boolean;
  effectiveHeartRate: number;
}

export const defibrillatorService = {
  /** Verstuurt een defibrillatorschok naar de backend voor een optionele room. */
  async deliverShock(payload: DeliverShockPayload): Promise<VitalsResponse> {
    const trimmedCode = payload.roomCode?.trim();
    const body = trimmedCode
      ? { energyJoules: payload.energyJoules, roomCode: trimmedCode }
      : { energyJoules: payload.energyJoules };

    const response = await api.post<VitalsResponse>(
      "/defibrillator/shock",
      body,
    );
    return response.data;
  },

  /** Zet actieve hartstimulatie (pacing) aan/uit of past frequentie (ppm) en stroomsterkte (mA) aan. */
  async updatePacing(
    payload: UpdatePacingPayload,
  ): Promise<PacingStatusResponse> {
    const trimmedCode = payload.roomCode?.trim();
    const body = trimmedCode
      ? {
          active: payload.active,
          ratePpm: payload.ratePpm,
          currentMa: payload.currentMa,
          roomCode: trimmedCode,
        }
      : {
          active: payload.active,
          ratePpm: payload.ratePpm,
          currentMa: payload.currentMa,
        };

    const response = await api.put<PacingStatusResponse>(
      "/defibrillator/pacing",
      body,
    );
    return response.data;
  },

  /** Haalt de huidige pacing-status op voor een actieve room-simulatie. */
  async getRoomPacing(roomCode: string): Promise<PacingStatusResponse | null> {
    const trimmedCode = roomCode.trim();
    if (!trimmedCode) {
      return null;
    }
    const response = await api.get<PacingStatusResponse>(
      `/rooms/${encodeURIComponent(trimmedCode)}/pacing`,
    );
    if (response.status === 204 || !response.data) {
      return null;
    }
    return response.data;
  },
};
