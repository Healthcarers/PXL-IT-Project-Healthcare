import { AxiosError, AxiosHeaders } from "axios";
import { createPinia, setActivePinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import * as defibAudio from "../services/defibAudio.ts";
import { defibrillatorService } from "../services/defibrillatorService.ts";
import {
  AUTO_DISCHARGE_MS,
  CHARGE_DURATION_MS,
  DEFAULT_DEFIB_ENERGY,
  DEFIB_ENERGY_STEP,
  MAX_DEFIB_ENERGY,
  MIN_DEFIB_ENERGY,
  normalizeDefibEnergy,
  useDefibStore,
} from "./defibStore.ts";

describe("defibStore", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.restoreAllMocks();
  });

  afterEach(() => {
    const store = useDefibStore();
    store.cancelCharge();
    vi.useRealTimers();
  });

  it("starts with the default energy value of 150 J and idle charge state", () => {
    const store = useDefibStore();

    expect(store.selectedEnergy).toBe(DEFAULT_DEFIB_ENERGY);
    expect(store.selectedEnergy).toBe(150);
    expect(store.hasSelectedEnergy).toBe(true);
    expect(store.canDecrease).toBe(true);
    expect(store.canIncrease).toBe(true);
    expect(store.chargeStatus).toBe("idle");
    expect(store.chargeProgress).toBe(0);
    expect(store.chargedEnergy).toBeNull();
    expect(store.canCharge).toBe(true);
  });

  it("increases and decreases energy in steps of 10 J", () => {
    const store = useDefibStore();

    store.increaseEnergy();
    expect(store.selectedEnergy).toBe(160);

    store.decreaseEnergy();
    store.decreaseEnergy();
    expect(store.selectedEnergy).toBe(140);
  });

  it("clamps energy at minimum and maximum bounds", () => {
    const store = useDefibStore();

    store.setEnergy(MIN_DEFIB_ENERGY);
    expect(store.canDecrease).toBe(false);
    store.decreaseEnergy();
    expect(store.selectedEnergy).toBe(MIN_DEFIB_ENERGY);

    store.setEnergy(MAX_DEFIB_ENERGY);
    expect(store.canIncrease).toBe(false);
    store.increaseEnergy();
    expect(store.selectedEnergy).toBe(MAX_DEFIB_ENERGY);
  });

  it("snaps arbitrary values to the nearest step and handles invalid numbers", () => {
    expect(normalizeDefibEnergy(144)).toBe(140);
    expect(normalizeDefibEnergy(146)).toBe(150);
    expect(normalizeDefibEnergy(-50)).toBe(MIN_DEFIB_ENERGY);
    expect(normalizeDefibEnergy(999)).toBe(MAX_DEFIB_ENERGY);
    expect(normalizeDefibEnergy(Number.NaN)).toBe(DEFAULT_DEFIB_ENERGY);
    expect(DEFIB_ENERGY_STEP).toBe(10);
  });

  it("resets back to the default energy", () => {
    const store = useDefibStore();
    store.setEnergy(220);

    store.resetEnergy();

    expect(store.selectedEnergy).toBe(DEFAULT_DEFIB_ENERGY);
  });

  it("refuses to charge when no energy is selected (null)", () => {
    const startSoundSpy = vi.spyOn(defibAudio, "startChargeSound");
    const store = useDefibStore();

    store.clearEnergy();
    expect(store.selectedEnergy).toBeNull();
    expect(store.hasSelectedEnergy).toBe(false);
    expect(store.canDecrease).toBe(false);
    expect(store.canIncrease).toBe(true);
    expect(store.canCharge).toBe(false);

    expect(store.startCharge()).toBe(false);
    expect(store.chargeStatus).toBe("idle");
    expect(startSoundSpy).not.toHaveBeenCalled();

    store.increaseEnergy();
    expect(store.selectedEnergy).toBe(MIN_DEFIB_ENERGY);
    expect(store.canCharge).toBe(true);
  });

  it("charges over time with sound and resets charge when energy changes or cancelled", () => {
    vi.useFakeTimers();
    const startSoundSpy = vi.spyOn(defibAudio, "startChargeSound");
    const stopSoundSpy = vi.spyOn(defibAudio, "stopChargeSound");
    const store = useDefibStore();

    expect(store.startCharge()).toBe(true);
    expect(store.chargeStatus).toBe("charging");
    expect(store.isCharging).toBe(true);
    expect(store.canCharge).toBe(false);
    expect(startSoundSpy).toHaveBeenCalledOnce();
    expect(startSoundSpy).toHaveBeenCalledWith(CHARGE_DURATION_MS);

    // Cannot start a second charge while already charging
    expect(store.startCharge()).toBe(false);

    vi.advanceTimersByTime(CHARGE_DURATION_MS / 2);
    expect(store.chargeProgress).toBeGreaterThan(0);
    expect(store.chargeProgress).toBeLessThan(100);
    expect(store.chargeStatus).toBe("charging");

    vi.advanceTimersByTime(CHARGE_DURATION_MS / 2);
    expect(store.chargeProgress).toBe(100);
    expect(store.chargeStatus).toBe("charged");
    expect(store.isCharged).toBe(true);
    expect(store.chargedEnergy).toBe(150);

    // Changing energy discharges and stops any sound
    store.setEnergy(200);
    expect(store.chargeStatus).toBe("idle");
    expect(store.chargeProgress).toBe(0);
    expect(store.chargedEnergy).toBeNull();
    expect(stopSoundSpy).toHaveBeenCalled();
  });

  it("refuses shock when not charged and discharges immediately after delivering a shock", async () => {
    vi.useFakeTimers();
    const shockSpy = vi
      .spyOn(defibrillatorService, "deliverShock")
      .mockResolvedValue({
        heartRate: 0,
        spo2: 98,
        etco2: 38,
        respRate: 15,
        ampScale: 1,
        sysIbp: 120,
        diasIbp: 80,
        temperature: 36.5,
      });
    const store = useDefibStore();

    expect(store.canShock).toBe(false);
    expect(await store.deliverShock("ABC123")).toBe(false);
    expect(shockSpy).not.toHaveBeenCalled();

    store.startCharge();
    expect(store.canShock).toBe(false);
    expect(await store.deliverShock("ABC123")).toBe(false);

    vi.advanceTimersByTime(CHARGE_DURATION_MS);
    expect(store.isCharged).toBe(true);
    expect(store.canShock).toBe(true);

    const result = await store.deliverShock("ABC123");
    expect(result).toBe(true);
    expect(shockSpy).toHaveBeenCalledWith({
      energyJoules: 150,
      roomCode: "ABC123",
    });
    expect(store.chargeStatus).toBe("idle");
    expect(store.isCharged).toBe(false);
    expect(store.canShock).toBe(false);
    expect(store.chargedEnergy).toBeNull();
    expect(store.chargeProgress).toBe(0);
    expect(store.shockError).toBeNull();
  });

  it("keeps charge intact and records error if delivering shock fails", async () => {
    vi.useFakeTimers();
    vi.spyOn(defibrillatorService, "deliverShock").mockRejectedValue(
      new Error("Netwerkfout"),
    );
    const store = useDefibStore();

    store.startCharge();
    vi.advanceTimersByTime(CHARGE_DURATION_MS);

    const result = await store.deliverShock("ABC123");
    expect(result).toBe(false);
    expect(store.isCharged).toBe(true);
    expect(store.shockError).toBe("Netwerkfout");
    expect(store.isShocking).toBe(false);

    // Technische Axios 500 JSON-error geeft nette Nederlandse melding i.p.v. 'Request failed...'
    const headers = new AxiosHeaders();
    const axios500 = new AxiosError(
      "Request failed with status code 500",
      "ERR_BAD_RESPONSE",
      undefined,
      undefined,
      {
        status: 500,
        statusText: "Internal Server Error",
        headers,
        config: { headers },
        data: { status: 500, error: "Internal Server Error" },
      },
    );
    vi.spyOn(defibrillatorService, "deliverShock").mockRejectedValueOnce(
      axios500,
    );
    await store.deliverShock("ABC123");
    expect(store.shockError).toBe(
      "De schok kon niet worden toegediend. Probeer het opnieuw.",
    );

    // cancelCharge ruimt ook de foutmelding op (bv. bij sluiten dashboard)
    store.cancelCharge();
    expect(store.shockError).toBeNull();
  });

  it("ignores energy changes while a shock request is in flight", async () => {
    vi.useFakeTimers();
    let resolveShock!: () => void;
    vi.spyOn(defibrillatorService, "deliverShock").mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveShock = () =>
            resolve({
              heartRate: 0,
              spo2: 98,
              etco2: 38,
              respRate: 15,
              ampScale: 1,
              sysIbp: 120,
              diasIbp: 80,
              temperature: 36.5,
            });
        }),
    );
    const store = useDefibStore();
    store.startCharge();
    vi.advanceTimersByTime(CHARGE_DURATION_MS);

    const shockPromise = store.deliverShock("ABC123");
    expect(store.isShocking).toBe(true);
    store.setEnergy(200);
    expect(store.selectedEnergy).toBe(150);
    expect(store.isCharged).toBe(true);

    resolveShock();
    await shockPromise;
    expect(store.isShocking).toBe(false);
    expect(store.isCharged).toBe(false);
  });

  it("automatically discharges after 2 minutes when charged without delivering a shock", () => {
    vi.useFakeTimers();
    const stopSoundSpy = vi.spyOn(defibAudio, "stopChargeSound");
    const store = useDefibStore();

    expect(AUTO_DISCHARGE_MS).toBe(120_000);
    store.startCharge();
    vi.advanceTimersByTime(CHARGE_DURATION_MS);
    expect(store.isCharged).toBe(true);
    expect(store.chargedEnergy).toBe(150);

    vi.advanceTimersByTime(AUTO_DISCHARGE_MS - 1);
    expect(store.isCharged).toBe(true);
    expect(store.canShock).toBe(true);

    vi.advanceTimersByTime(1);
    expect(store.chargeStatus).toBe("idle");
    expect(store.isCharged).toBe(false);
    expect(store.canShock).toBe(false);
    expect(store.chargedEnergy).toBeNull();
    expect(store.chargeProgress).toBe(0);
    expect(store.canCharge).toBe(true);
    expect(stopSoundSpy).toHaveBeenCalled();
  });

  it("resets the 2-minute auto-discharge timer when cancelling or recharging and handles late shock failure", async () => {
    vi.useFakeTimers();
    const store = useDefibStore();

    store.startCharge();
    vi.advanceTimersByTime(CHARGE_DURATION_MS);
    vi.advanceTimersByTime(90_000);

    // Changing energy discharges and clears old timeout; recharging gets a fresh full 2 minutes
    store.setEnergy(200);
    expect(store.chargeStatus).toBe("idle");
    store.startCharge();
    vi.advanceTimersByTime(CHARGE_DURATION_MS);
    vi.advanceTimersByTime(60_000);
    expect(store.isCharged).toBe(true);

    // Shock initiated before timeout that fails after timeout discharges while preserving error
    let rejectShock!: (err: Error) => void;
    vi.spyOn(defibrillatorService, "deliverShock").mockImplementation(
      () =>
        new Promise((_, reject) => {
          rejectShock = reject;
        }),
    );
    const pendingShock = store.deliverShock("ABC123");
    vi.advanceTimersByTime(65_000);
    expect(store.isShocking).toBe(true);
    expect(store.isCharged).toBe(true);

    rejectShock(new Error("Time-out tijdens schok"));
    expect(await pendingShock).toBe(false);
    expect(store.chargeStatus).toBe("idle");
    expect(store.chargedEnergy).toBeNull();
    expect(store.shockError).toBe("Time-out tijdens schok");
  });

  it("clamps pacing current strictly to 0..100 mA and rate to 30..180 ppm", async () => {
    const store = useDefibStore();
    const pacingSpy = vi.spyOn(defibrillatorService, "updatePacing");

    await store.setPacingCurrent(-25);
    expect(store.pacingCurrentMa).toBe(0);
    await store.setPacingCurrent(140);
    expect(store.pacingCurrentMa).toBe(100);
    await store.setPacingCurrent(Number.NaN);
    expect(store.pacingCurrentMa).toBe(0);

    await store.setPacingRate(10);
    expect(store.pacingRatePpm).toBe(30);
    await store.setPacingRate(250);
    expect(store.pacingRatePpm).toBe(180);

    // Aanpassingen terwijl pacing uit staat sturen nog geen API-call
    expect(pacingSpy).not.toHaveBeenCalled();
  });

  it("starts pacing, pushes live adjustments while active, and stops cleanly", async () => {
    const updateSpy = vi
      .spyOn(defibrillatorService, "updatePacing")
      .mockResolvedValueOnce({
        active: true,
        ratePpm: 70,
        currentMa: 30,
        capturing: false,
        effectiveHeartRate: 35,
      })
      .mockResolvedValueOnce({
        active: true,
        ratePpm: 70,
        currentMa: 55,
        capturing: true,
        effectiveHeartRate: 70,
      })
      .mockResolvedValueOnce({
        active: false,
        ratePpm: 70,
        currentMa: 55,
        capturing: false,
        effectiveHeartRate: 35,
      });

    const store = useDefibStore();
    await store.setPacingCurrent(30, "RM01");
    expect(await store.startPacing("RM01")).toBe(true);
    expect(store.pacingActive).toBe(true);
    expect(store.pacingCapturing).toBe(false);

    // Live aanpassing tijdens actieve pacing stuurt direct PUT naar backend
    expect(await store.setPacingCurrent(55, "RM01")).toBe(true);
    expect(store.pacingCapturing).toBe(true);
    expect(store.pacingEffectiveHeartRate).toBe(70);

    expect(await store.stopPacing("RM01")).toBe(true);
    expect(store.pacingActive).toBe(false);
    expect(store.pacingCapturing).toBe(false);
    expect(updateSpy).toHaveBeenCalledTimes(3);
  });
});
