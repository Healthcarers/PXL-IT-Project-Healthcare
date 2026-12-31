import api from "../../login/services/refreshService.ts";
import type { VitalsResponse } from "../../vitals/type/vitals.ts";

export interface DeliverShockPayload {
  energyJoules: number;
  roomCode?: string;
}

export const defibrillatorService = {
  /** Verstuurt een defibrillatorschok naar de backend voor de opgegeven room. */
  async deliverShock(payload: DeliverShockPayload): Promise<VitalsResponse> {
    const trimmedCode = payload.roomCode?.trim();
    if (!trimmedCode) {
      throw new Error("Roomcode is verplicht om een schok toe te dienen.");
    }

    const response = await api.post<VitalsResponse>(
      "/defibrillator/shock",
      { energyJoules: payload.energyJoules, roomCode: trimmedCode },
    );
    return response.data;
  },
};
