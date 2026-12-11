import axios from "axios";
import { defineStore } from "pinia";
import { computed, ref } from "vue";
import { startChargeSound, stopChargeSound } from "../services/defibAudio.ts";
import { defibrillatorService } from "../services/defibrillatorService.ts";

export const MIN_DEFIB_ENERGY = 10;
export const MAX_DEFIB_ENERGY = 360;
export const DEFIB_ENERGY_STEP = 10;
export const DEFAULT_DEFIB_ENERGY = 150;
export const CHARGE_DURATION_MS = 2200;
export const CHARGE_TICK_MS = 50;
export const AUTO_DISCHARGE_MS = 120_000;

export type DefibChargeStatus = "idle" | "charging" | "charged";

/** Rounds a joule value to the configured step and clamps it within the allowed defibrillator range. */
export function normalizeDefibEnergy(value: number): number {
  if (!Number.isFinite(value)) {
    return DEFAULT_DEFIB_ENERGY;
  }
  const snapped = Math.round(value / DEFIB_ENERGY_STEP) * DEFIB_ENERGY_STEP;
  return Math.min(MAX_DEFIB_ENERGY, Math.max(MIN_DEFIB_ENERGY, snapped));
}

export const useDefibStore = defineStore("defib", () => {
  const selectedEnergy = ref<number | null>(DEFAULT_DEFIB_ENERGY);
  const chargeStatus = ref<DefibChargeStatus>("idle");
  const chargeProgress = ref<number>(0);
  const chargedEnergy = ref<number | null>(null);
  const isShocking = ref<boolean>(false);
  const shockError = ref<string | null>(null);

  let chargeTimer: ReturnType<typeof setInterval> | null = null;
  let autoDischargeTimer: ReturnType<typeof setTimeout> | null = null;
  let chargeStartMs = 0;
  let chargedAtMs = 0;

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

  function extractErrorMessage(err: unknown): string {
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
        return "Je hebt geen toegang om in deze room een schok toe te dienen.";
      }
      if (err.response) {
        return "De schok kon niet worden toegediend. Probeer het opnieuw.";
      }
    }
    if (err instanceof Error && err.message.trim()) {
      return err.message;
    }
    return "De schok kon niet worden toegediend. Probeer het opnieuw.";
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
      return true;
    } catch (err: unknown) {
      shockError.value = extractErrorMessage(err);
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

  return {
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
    setEnergy,
    clearEnergy,
    increaseEnergy,
    decreaseEnergy,
    resetEnergy,
    startCharge,
    cancelCharge,
    deliverShock,
  };
});
