import { flushPromises, mount } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import * as defibAudio from "../services/defibAudio.ts";
import { defibrillatorService } from "../services/defibrillatorService.ts";
import {
  AUTO_DISCHARGE_MS,
  CHARGE_DURATION_MS,
  useDefibStore,
} from "../stores/defibStore.ts";
import DefibrillatorPanel from "./DefibrillatorPanel.vue";

describe("DefibrillatorPanel.vue", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.restoreAllMocks();
  });

  afterEach(() => {
    useDefibStore().cancelCharge();
    vi.useRealTimers();
  });

  it("renders LADEN button, disabled SCHOK button and default status without progress bar", () => {
    const wrapper = mount(DefibrillatorPanel);

    expect(wrapper.get('[data-testid="energy-value"]').text()).toBe("150 J");
    expect(wrapper.get('[data-testid="charge-status"]').text()).toBe(
      "Status: niet geladen",
    );
    expect(wrapper.find('[role="progressbar"]').exists()).toBe(false);

    const chargeBtn = wrapper.get('[data-testid="charge-button"]');
    expect(chargeBtn.text()).toBe("LADEN");
    expect(chargeBtn.attributes("disabled")).toBeUndefined();

    const shockBtn = wrapper.get('[data-testid="shock-button"]');
    expect(shockBtn.text()).toBe("SCHOK");
    expect(shockBtn.attributes("disabled")).toBeDefined();
  });

  it("disables LADEN when no energy is selected (null)", async () => {
    const store = useDefibStore();
    store.clearEnergy();

    const wrapper = mount(DefibrillatorPanel);
    expect(wrapper.get('[data-testid="energy-value"]').text()).toBe("-- J");
    expect(wrapper.get('[data-testid="charge-status"]').text()).toBe(
      "Status: geen energie geselecteerd",
    );

    const chargeBtn = wrapper.get('[data-testid="charge-button"]');
    expect(chargeBtn.attributes("disabled")).toBeDefined();

    await chargeBtn.trigger("click");
    expect(store.chargeStatus).toBe("idle");
  });

  it("charges on LADEN click, illuminates SCHOK when ready, delivers shock without extra sound, and discharges", async () => {
    vi.useFakeTimers();
    const startSoundSpy = vi.spyOn(defibAudio, "startChargeSound");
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

    const wrapper = mount(DefibrillatorPanel, {
      props: { roomCode: "ABC123" },
    });
    const chargeBtn = wrapper.get('[data-testid="charge-button"]');
    const shockBtn = wrapper.get('[data-testid="shock-button"]');

    await chargeBtn.trigger("click");
    expect(startSoundSpy).toHaveBeenCalledOnce();
    expect(wrapper.get('[data-testid="charge-status"]').text()).toBe(
      "Status: aan het laden...",
    );
    expect(chargeBtn.text()).toBe("LADEN...");
    expect(chargeBtn.attributes("disabled")).toBeDefined();
    expect(shockBtn.attributes("disabled")).toBeDefined();

    await vi.advanceTimersByTimeAsync(CHARGE_DURATION_MS);
    expect(wrapper.get('[data-testid="charge-status"]').text()).toBe(
      "Status: geladen (150 J)",
    );
    expect(shockBtn.attributes("disabled")).toBeUndefined();
    expect(shockBtn.classes()).toContain("ring-white");
    expect(shockBtn.classes()).toContain("bg-[#ef4444]");
    expect(shockBtn.classes()).not.toContain("animate-pulse");

    // Changing energy while charged cancels charge and disables SCHOK again
    await wrapper
      .get('button[aria-label="Verhoog energie met 10 J"]')
      .trigger("click");
    expect(wrapper.get('[data-testid="energy-value"]').text()).toBe("160 J");
    expect(wrapper.get('[data-testid="charge-status"]').text()).toBe(
      "Status: niet geladen",
    );
    expect(chargeBtn.attributes("disabled")).toBeUndefined();
    expect(shockBtn.attributes("disabled")).toBeDefined();

    // Re-charge and click illuminated SCHOK button
    await chargeBtn.trigger("click");
    await vi.advanceTimersByTimeAsync(CHARGE_DURATION_MS);
    expect(shockBtn.attributes("disabled")).toBeUndefined();

    await shockBtn.trigger("click");
    await flushPromises();

    expect(shockSpy).toHaveBeenCalledWith({
      energyJoules: 160,
      roomCode: "ABC123",
    });
    expect(startSoundSpy).toHaveBeenCalledTimes(2);
    expect(wrapper.get('[data-testid="charge-status"]').text()).toBe(
      "Status: niet geladen",
    );
    expect(wrapper.find('[data-testid="shock-feedback"]').exists()).toBe(false);
    expect(shockBtn.attributes("disabled")).toBeDefined();
    expect(shockBtn.classes()).not.toContain("ring-white");
  });

  it("shows an error alert and keeps charge when shock request fails", async () => {
    vi.useFakeTimers();
    vi.spyOn(defibrillatorService, "deliverShock").mockRejectedValue(
      new Error("Schok mislukt"),
    );

    const wrapper = mount(DefibrillatorPanel);
    await wrapper.get('[data-testid="charge-button"]').trigger("click");
    await vi.advanceTimersByTimeAsync(CHARGE_DURATION_MS);

    const shockBtn = wrapper.get('[data-testid="shock-button"]');
    await shockBtn.trigger("click");
    await flushPromises();

    expect(wrapper.get('[data-testid="shock-error"]').text()).toBe(
      "Schok mislukt",
    );
    expect(shockBtn.attributes("disabled")).toBeUndefined();
  });

  it("automatically discharges the UI back to idle after 2 minutes", async () => {
    vi.useFakeTimers();
    const wrapper = mount(DefibrillatorPanel);
    const chargeBtn = wrapper.get('[data-testid="charge-button"]');
    const shockBtn = wrapper.get('[data-testid="shock-button"]');

    await chargeBtn.trigger("click");
    await vi.advanceTimersByTimeAsync(CHARGE_DURATION_MS);
    expect(wrapper.get('[data-testid="charge-status"]').text()).toBe(
      "Status: geladen (150 J)",
    );
    expect(shockBtn.attributes("disabled")).toBeUndefined();

    await vi.advanceTimersByTimeAsync(AUTO_DISCHARGE_MS);
    expect(wrapper.get('[data-testid="charge-status"]').text()).toBe(
      "Status: niet geladen",
    );
    expect(shockBtn.attributes("disabled")).toBeDefined();
    expect(chargeBtn.attributes("disabled")).toBeUndefined();
  });

  it("switches cleanly between Defibrillatie and Pacing tabs and displays active pacing indicator", async () => {
    const wrapper = mount(DefibrillatorPanel, { props: { roomCode: "ABC123" } });

    expect(wrapper.find('[data-testid="energy-value"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="pacing-on-button"]').exists()).toBe(false);

    await wrapper.get('[data-testid="tab-pacing"]').trigger("click");
    expect(wrapper.find('[data-testid="energy-value"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="pacing-on-button"]').exists()).toBe(true);

    useDefibStore().syncPacingFromServer({
      active: true,
      ratePpm: 70,
      currentMa: 60,
      capturing: true,
      effectiveHeartRate: 70,
    });
    await flushPromises();

    await wrapper.get('[data-testid="tab-defibrillation"]').trigger("click");
    expect(wrapper.find('[data-testid="energy-value"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="tab-pacing-indicator"]').exists()).toBe(
      true,
    );
  });
});
