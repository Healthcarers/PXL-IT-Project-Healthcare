import axios from "axios";
import { defineStore } from "pinia";
import { computed, ref } from "vue";
import { startChargeSound, stopChargeSound } from "../services/defibAudio.ts";
import {
  defibrillatorService,
  type PacingStatusResponse,
} from "../services/defibrillatorService.ts";

export const MIN_DEFIB_ENERGY = 10;
export const MAX_DEFIB_ENERGY = 360;
export const DEFIB_ENERGY_STEP = 10;
export const DEFAULT_DEFIB_ENERGY = 150;
export const CHARGE_DURATION_MS = 2200;
export const CHARGE_TICK_MS = 50;
export const AUTO_DISCHARGE_MS = 120_000;

export const MIN_PACING_RATE = 30;
export const MAX_PACING_RATE = 180;
export const PACING_RATE_STEP = 5;
export const DEFAULT_PACING_RATE = 70;

export const MIN_PACING_CURRENT = 0;
export const MAX_PACING_CURRENT = 100;
export const PACING_CURRENT_STEP = 5;
export const DEFAULT_PACING_CURRENT = 0;
export const PACING_CAPTURE_THRESHOLD_MA = 50;

export type DefibChargeStatus = "idle" | "charging" | "charged";
export type DefibMode = "defibrillation" | "pacing";

/** Rounds a joule value to the configured step and clamps it within the allowed defibrillator range. */
export function normalizeDefibEnergy(value: number): number {
  if (!Number.isFinite(value)) {
    return DEFAULT_DEFIB_ENERGY;
  }
  const snapped = Math.round(value / DEFIB_ENERGY_STEP) * DEFIB_ENERGY_STEP;
  return Math.min(MAX_DEFIB_ENERGY, Math.max(MIN_DEFIB_ENERGY, snapped));
}

/** Clamps pacing rate (ppm) strictly within [MIN_PACING_RATE, MAX_PACING_RATE]. */
export function normalizePacingRate(value: number): number {
  if (!Number.isFinite(value)) {
    return DEFAULT_PACING_RATE;
  }
  const rounded = Math.round(value);
  return Math.min(MAX_PACING_RATE, Math.max(MIN_PACING_RATE, rounded));
}

/** Clamps pacing current (mA) strictly within [0, 100] so values outside this range are impossible. */
export function normalizePacingCurrent(value: number): number {
  if (!Number.isFinite(value)) {
    return DEFAULT_PACING_CURRENT;
  }
  const rounded = Math.round(value);
  return Math.min(MAX_PACING_CURRENT, Math.max(MIN_PACING_CURRENT, rounded));
}

export const useDefibStore = defineStore("defib", () => {
  const activeMode = ref<DefibMode>("defibrillation");
  const selectedEnergy = ref<number | null>(DEFAULT_DEFIB_ENERGY);
  const chargeStatus = ref<DefibChargeStatus>("idle");
  const chargeProgress = ref<number>(0);
  const chargedEnergy = ref<number | null>(null);
  const isShocking = ref<boolean>(false);
  const shockError = ref<string | null>(null);

  const pacingActive = ref<boolean>(false);
  const pacingRatePpm = ref<number>(DEFAULT_PACING_RATE);
  const pacingCurrentMa = ref<number>(DEFAULT_PACING_CURRENT);
  const pacingCapturing = ref<boolean>(false);
  const pacingEffectiveHeartRate = ref<number | null>(null);
  const isUpdatingPacing = ref<boolean>(false);
  const pacingError = ref<string | null>(null);

  let chargeTimer: ReturnType<typeof setInterval> | null = null;
  let autoDischargeTimer: ReturnType<typeof setTimeout> | null = null;
  let chargeStartMs = 0;
  let chargedAtMs = 0;
  let pacingRequestSeq = 0;

  const hasSelectedEnergy = computed(
    () =>
      selectedEnergy.value !== null && Number.isFinite(selectedEnergy.value),
  );
  const canDecrease = computed(
    () =>
      selectedEnergy.value !== null && selectedEnergy.value > MIN_DEFIB_ENERGY,
  );
  const canIncrease = computed(
    () =>
      selectedEnergy.value === null || selectedEnergy.value < MAX_DEFIB_ENERGY,
  );
  const isCharging = computed(() => chargeStatus.value === "charging");
  const isCharged = computed(() => chargeStatus.value === "charged");
  const canCharge = computed(
    () =>
      hasSelectedEnergy.value &&
      chargeStatus.value === "idle" &&
      !isShocking.value,
  );
  const canShock = computed(() => isCharged.value && !isShocking.value);

  const canDecreasePacingRate = computed(
    () => pacingRatePpm.value > MIN_PACING_RATE,
  );
  const canIncreasePacingRate = computed(
    () => pacingRatePpm.value < MAX_PACING_RATE,
  );
  const canDecreasePacingCurrent = computed(
    () => pacingCurrentMa.value > MIN_PACING_CURRENT,
  );
  const canIncreasePacingCurrent = computed(
    () => pacingCurrentMa.value < MAX_PACING_CURRENT,
  );

  function setMode(mode: DefibMode) {
    activeMode.value = mode;
  }

  function clearChargeTimer() {
    if (chargeTimer !== null) {
      clearInterval(chargeTimer);
      chargeTimer = null;
    }
  }

  function clearAutoDischargeTimer() {
    if (autoDischargeTimer !== null) {
      clearTimeout(autoDischargeTimer);
      autoDischargeTimer = null;
    }
  }

  function resetChargeState() {
    clearChargeTimer();
    clearAutoDischargeTimer();
    stopChargeSound();
    chargeStatus.value = "idle";
    chargeProgress.value = 0;
    chargedEnergy.value = null;
    chargedAtMs = 0;
  }

  function scheduleAutoDischarge(delayMs = AUTO_DISCHARGE_MS) {
    clearAutoDischargeTimer();
    autoDischargeTimer = setTimeout(() => {
      autoDischargeTimer = null;
      if (chargeStatus.value !== "charged" || isShocking.value) {
        return;
      }
      cancelCharge();
    }, Math.max(0, delayMs));
  }

  /** Cancels any active charge or clears an existing charge state and stops the charge tone. */
  function cancelCharge() {
    resetChargeState();
    shockError.value = null;
  }

  function setEnergy(joules: number | null) {
    if (isShocking.value) return;
    if (joules === null) {
      selectedEnergy.value = null;
      cancelCharge();
      return;
    }
    const next = normalizeDefibEnergy(joules);
    if (next !== selectedEnergy.value) {
      selectedEnergy.value = next;
      cancelCharge();
    }
  }

  function clearEnergy() {
    setEnergy(null);
  }

  function increaseEnergy(step = DEFIB_ENERGY_STEP) {
    if (selectedEnergy.value === null) {
      setEnergy(MIN_DEFIB_ENERGY);
      return;
    }
    setEnergy(selectedEnergy.value + step);
  }

  function decreaseEnergy(step = DEFIB_ENERGY_STEP) {
    if (selectedEnergy.value === null) return;
    setEnergy(selectedEnergy.value - step);
  }

  function resetEnergy() {
    cancelCharge();
    shockError.value = null;
    selectedEnergy.value = DEFAULT_DEFIB_ENERGY;
  }

  /** Starts charging the defibrillator to the currently selected energy and plays the charge sweep. */
  function startCharge(): boolean {
    if (!canCharge.value || selectedEnergy.value === null) {
      return false;
    }

    clearChargeTimer();
    clearAutoDischargeTimer();
    const targetEnergy = selectedEnergy.value;
    shockError.value = null;
    chargeStatus.value = "charging";
    chargeProgress.value = 0;
    chargedEnergy.value = null;
    chargedAtMs = 0;
    chargeStartMs = Date.now();

    startChargeSound(CHARGE_DURATION_MS);

    chargeTimer = setInterval(() => {
      const elapsed = Date.now() - chargeStartMs;
      const progress = Math.min(
        100,
        Math.round((elapsed / CHARGE_DURATION_MS) * 100),
      );
      chargeProgress.value = progress;

      if (elapsed >= CHARGE_DURATION_MS) {
        clearChargeTimer();
        chargeProgress.value = 100;
        chargeStatus.value = "charged";
        chargedEnergy.value = targetEnergy;
        chargedAtMs = Date.now();
        scheduleAutoDischarge(AUTO_DISCHARGE_MS);
      }
    }, CHARGE_TICK_MS);

    return true;
  }

  function extractErrorMessage(
    err: unknown,
    forbiddenMessage: string,
    fallbackMessage: string,
  ): string {
    if (axios.isAxiosError(err)) {
      const data = err.response?.data;
      if (typeof data === "string" && data.trim()) {
        return data;
      }
      if (
        data &&
        typeof data === "object" &&
        "message" in data &&
        typeof data.message === "string" &&
        data.message.trim()
      ) {
        return data.message;
      }
      if (err.response?.status === 403) {
        return forbiddenMessage;
      }
      if (err.response) {
        return fallbackMessage;
      }
    }
    if (err instanceof Error && err.message.trim()) {
      return err.message;
    }
    return fallbackMessage;
  }

  /** Dient een schok toe met de geladen energie en ontlaadt de defibrillator direct daarna. */
  async function deliverShock(roomCode?: string): Promise<boolean> {
    if (!canShock.value || chargedEnergy.value === null) {
      return false;
    }

    const energyJoules = chargedEnergy.value;
    clearAutoDischargeTimer();
    isShocking.value = true;
    shockError.value = null;

    try {
      await defibrillatorService.deliverShock({ energyJoules, roomCode });
      cancelCharge();
      pacingActive.value = false;
      pacingCapturing.value = false;
      return true;
    } catch (err: unknown) {
      shockError.value = extractErrorMessage(
        err,
        "Je hebt geen toegang om in deze room een schok toe te dienen.",
        "De schok kon niet worden toegediend. Probeer het opnieuw.",
      );
      const remaining = AUTO_DISCHARGE_MS - (Date.now() - chargedAtMs);
      if (remaining > 0) {
        scheduleAutoDischarge(remaining);
      } else {
        resetChargeState();
      }
      return false;
    } finally {
      isShocking.value = false;
    }
  }

  function syncPacingFromServer(status: PacingStatusResponse | null) {
    if (isUpdatingPacing.value) {
      return;
    }
    if (!status) {
      pacingActive.value = false;
      pacingCapturing.value = false;
      pacingEffectiveHeartRate.value = null;
      return;
    }
    pacingActive.value = status.active;
    pacingRatePpm.value = normalizePacingRate(status.ratePpm);
    pacingCurrentMa.value = normalizePacingCurrent(status.currentMa);
    pacingCapturing.value = status.capturing;
    pacingEffectiveHeartRate.value = status.effectiveHeartRate;
    pacingError.value = null;
  }

  function resetPacingLocal() {
    pacingRequestSeq++;
    activeMode.value = "defibrillation";
    pacingActive.value = false;
    pacingRatePpm.value = DEFAULT_PACING_RATE;
    pacingCurrentMa.value = DEFAULT_PACING_CURRENT;
    pacingCapturing.value = false;
    pacingEffectiveHeartRate.value = null;
    isUpdatingPacing.value = false;
    pacingError.value = null;
  }

  async function applyPacing(
    active: boolean,
    ratePpm: number,
    currentMa: number,
    roomCode?: string,
  ): Promise<boolean> {
    const normalizedRate = normalizePacingRate(ratePpm);
    const normalizedCurrent = normalizePacingCurrent(currentMa);
    const seq = ++pacingRequestSeq;
    isUpdatingPacing.value = true;
    pacingError.value = null;

    try {
      const response = await defibrillatorService.updatePacing({
        active,
        ratePpm: normalizedRate,
        currentMa: normalizedCurrent,
        roomCode,
      });
      if (seq === pacingRequestSeq) {
        pacingActive.value = response.active;
        pacingRatePpm.value = normalizePacingRate(response.ratePpm);
        pacingCurrentMa.value = normalizePacingCurrent(response.currentMa);
        pacingCapturing.value = response.capturing;
        pacingEffectiveHeartRate.value = response.effectiveHeartRate;
      }
      return true;
    } catch (err: unknown) {
      if (seq === pacingRequestSeq) {
        pacingError.value = extractErrorMessage(
          err,
          "Je hebt geen toegang om in deze room pacing te bedienen.",
          "De pacing-instellingen konden niet worden opgeslagen. Probeer het opnieuw.",
        );
      }
      return false;
    } finally {
      if (seq === pacingRequestSeq) {
        isUpdatingPacing.value = false;
      }
    }
  }

  async function startPacing(roomCode?: string): Promise<boolean> {
    return applyPacing(
      true,
      pacingRatePpm.value,
      pacingCurrentMa.value,
      roomCode,
    );
  }

  async function stopPacing(roomCode?: string): Promise<boolean> {
    return applyPacing(
      false,
      pacingRatePpm.value,
      pacingCurrentMa.value,
      roomCode,
    );
  }

  async function setPacingRate(
    ppm: number,
    roomCode?: string,
  ): Promise<boolean> {
    const next = normalizePacingRate(ppm);
    if (next === pacingRatePpm.value) {
      return true;
    }
    pacingRatePpm.value = next;
    pacingError.value = null;
    if (pacingActive.value) {
      return applyPacing(true, next, pacingCurrentMa.value, roomCode);
    }
    return true;
  }

  async function setPacingCurrent(
    ma: number,
    roomCode?: string,
  ): Promise<boolean> {
    const next = normalizePacingCurrent(ma);
    if (next === pacingCurrentMa.value) {
      return true;
    }
    pacingCurrentMa.value = next;
    pacingError.value = null;
    if (pacingActive.value) {
      return applyPacing(true, pacingRatePpm.value, next, roomCode);
    }
    return true;
  }

  async function increasePacingRate(
    roomCode?: string,
    step = PACING_RATE_STEP,
  ): Promise<boolean> {
    return setPacingRate(pacingRatePpm.value + step, roomCode);
  }

  async function decreasePacingRate(
    roomCode?: string,
    step = PACING_RATE_STEP,
  ): Promise<boolean> {
    return setPacingRate(pacingRatePpm.value - step, roomCode);
  }

  async function increasePacingCurrent(
    roomCode?: string,
    step = PACING_CURRENT_STEP,
  ): Promise<boolean> {
    return setPacingCurrent(pacingCurrentMa.value + step, roomCode);
  }

  async function decreasePacingCurrent(
    roomCode?: string,
    step = PACING_CURRENT_STEP,
  ): Promise<boolean> {
    return setPacingCurrent(pacingCurrentMa.value - step, roomCode);
  }

  return {
    activeMode,
    selectedEnergy,
    chargeStatus,
    chargeProgress,
    chargedEnergy,
    isShocking,
    shockError,
    hasSelectedEnergy,
    canDecrease,
    canIncrease,
    isCharging,
    isCharged,
    canCharge,
    canShock,
    pacingActive,
    pacingRatePpm,
    pacingCurrentMa,
    pacingCapturing,
    pacingEffectiveHeartRate,
    isUpdatingPacing,
    pacingError,
    canDecreasePacingRate,
    canIncreasePacingRate,
    canDecreasePacingCurrent,
    canIncreasePacingCurrent,
    setMode,
    setEnergy,
    clearEnergy,
    increaseEnergy,
    decreaseEnergy,
    resetEnergy,
    startCharge,
    cancelCharge,
    deliverShock,
    syncPacingFromServer,
    resetPacingLocal,
    startPacing,
    stopPacing,
    setPacingRate,
    setPacingCurrent,
    increasePacingRate,
    decreasePacingRate,
    increasePacingCurrent,
    decreasePacingCurrent,
  };
});
