import api from './refreshService.ts'
import type { VitalsResponse } from '../types/vitals'

export interface DeliverShockPayload {
  energyJoules: number
  roomCode?: string
}

export const defibrillatorService = {
  /** Verstuurt een defibrillatorschok naar de backend voor een optionele room. */
  async deliverShock(payload: DeliverShockPayload): Promise<VitalsResponse> {
    const trimmedCode = payload.roomCode?.trim()
    const body = trimmedCode
      ? { energyJoules: payload.energyJoules, roomCode: trimmedCode }
      : { energyJoules: payload.energyJoules }

    const response = await api.post<VitalsResponse>('/defibrillator/shock', body)
    return response.data
  },
}
