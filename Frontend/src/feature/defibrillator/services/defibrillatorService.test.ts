import { beforeEach, describe, expect, it, vi } from "vitest";
import api from "../../login/services/refreshService.ts";
import { defibrillatorService } from "./defibrillatorService.ts";

describe("defibrillatorService", () => {
  beforeEach(() => {
    vi.restoreAllMocks();
  });

  it("posts shock energy and trimmed roomCode to /defibrillator/shock", async () => {
    const vitals = {
      heartRate: 0,
      spo2: 98,
      etco2: 38,
      respRate: 15,
      ampScale: 1,
      sysIbp: 120,
      diasIbp: 80,
      temperature: 36.5,
    };
    const postSpy = vi.spyOn(api, "post").mockResolvedValue({ data: vitals });

    const res = await defibrillatorService.deliverShock({
      energyJoules: 150,
      roomCode: " ABC123 ",
    });

    expect(postSpy).toHaveBeenCalledWith("/defibrillator/shock", {
      energyJoules: 150,
      roomCode: "ABC123",
    });
    expect(res).toEqual(vitals);
  });

  it("omits roomCode when omitted or blank", async () => {
    const postSpy = vi
      .spyOn(api, "post")
      .mockResolvedValue({ data: { heartRate: 0 } });

    await defibrillatorService.deliverShock({
      energyJoules: 200,
      roomCode: "   ",
    });

    expect(postSpy).toHaveBeenCalledWith("/defibrillator/shock", {
      energyJoules: 200,
    });
  });

  it("sends PUT /defibrillator/pacing with trimmed roomCode and reads room pacing state", async () => {
    const status = {
      active: true,
      ratePpm: 70,
      currentMa: 60,
      capturing: true,
      effectiveHeartRate: 70,
    };
    const putSpy = vi.spyOn(api, "put").mockResolvedValue({ data: status });
    const getSpy = vi.spyOn(api, "get").mockResolvedValue({ status: 200, data: status });

    const updated = await defibrillatorService.updatePacing({
      active: true,
      ratePpm: 70,
      currentMa: 60,
      roomCode: " ABC123 ",
    });

    expect(putSpy).toHaveBeenCalledWith("/defibrillator/pacing", {
      active: true,
      ratePpm: 70,
      currentMa: 60,
      roomCode: "ABC123",
    });
    expect(updated).toEqual(status);

    const fetched = await defibrillatorService.getRoomPacing(" ABC123 ");
    expect(getSpy).toHaveBeenCalledWith("/rooms/ABC123/pacing");
    expect(fetched).toEqual(status);

    getSpy.mockResolvedValueOnce({ status: 204, data: "" });
    expect(await defibrillatorService.getRoomPacing("ABC123")).toBeNull();
  });
});
