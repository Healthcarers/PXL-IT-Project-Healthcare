import type { VitalsResponse } from "../../vitals/type/vitals";

export type RoomStatus = "OPEN" | "STARTED" | "CLOSED";
export type MonitorLayout =
  | "STANDARD_4_GRAPHS"
  | "THREE_GRAPHS"
  | "MONITOR_WITH_CONTROLS";

export interface MonitorSettings {
  graphs: {
    ecg: boolean;
    spo2: boolean;
    etco2: boolean;
    ibp: boolean;
  };
  numericValues: {
    ecg: boolean;
    spo2: boolean;
    etco2: boolean;
    ibp: boolean;
  };
  showControlsPanel: boolean;
}

export function createDefaultMonitorSettings(): MonitorSettings {
  return {
    graphs: {
      ecg: true,
      spo2: true,
      etco2: true,
      ibp: true,
    },
    numericValues: {
      ecg: true,
      spo2: true,
      etco2: true,
      ibp: true,
    },
    showControlsPanel: false,
  };
}

export interface RoomScenario {
  id: string;
  name: string;
  initialVitals: VitalsResponse;
}

export interface Room {
  id: string;
  code: string;
  name: string;
  description: string | null;
  preHistory: string | null;
  createdAt: string;
  status: RoomStatus;
  ownerId: string;
  participantCount: number;
}

export interface RoomParticipant {
  id: string;
  userId: string;
  firstname: string;
  lastname: string;
  joinedAt: string;
}

export interface CreateRoomRequest {
  name: string;
}

export interface UpdateRoomInformationRequest {
  description: string | null;
  preHistory: string | null;
}
