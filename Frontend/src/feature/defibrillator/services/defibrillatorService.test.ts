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
});
