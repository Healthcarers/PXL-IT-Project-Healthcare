import { flushPromises, mount } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { defibrillatorService } from "../services/defibrillatorService.ts";
import { useDefibStore } from "../stores/defibStore.ts";
import PacingPanel from "./PacingPanel.vue";

describe("PacingPanel.vue", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.restoreAllMocks();
  });

  it("renders ON/OFF buttons, default 70 ppm and 0 mA, and prevents mA outside 0..100", async () => {
    const wrapper = mount(PacingPanel, { props: { roomCode: "ABC123" } });

    expect(wrapper.get('[data-testid="pacing-rate-value"]').text()).toBe("70");
    expect(wrapper.get('[data-testid="pacing-current-value"]').text()).toBe("0");
    expect(wrapper.get('[data-testid="pacing-status"]').text()).toBe(
      "Status: pacing uit",
    );

    const decCurrent = wrapper.get('[data-testid="pacing-current-decrease"]');
    const incCurrent = wrapper.get('[data-testid="pacing-current-increase"]');
    const onBtn = wrapper.get('[data-testid="pacing-on-button"]');
    const offBtn = wrapper.get('[data-testid="pacing-off-button"]');

    expect(decCurrent.attributes("disabled")).toBeDefined();
    expect(onBtn.attributes("disabled")).toBeUndefined();
    expect(offBtn.attributes("disabled")).toBeDefined();

    // Slider kan nooit boven 100 mA of onder 0 mA uitkomen
    const currentSlider = wrapper.get('[data-testid="pacing-current-slider"]');
    await currentSlider.setValue("150");
    expect(wrapper.get('[data-testid="pacing-current-value"]').text()).toBe(
      "100",
    );
    expect(incCurrent.attributes("disabled")).toBeDefined();

    await currentSlider.setValue("-20");
    expect(wrapper.get('[data-testid="pacing-current-value"]').text()).toBe("0");
    expect(decCurrent.attributes("disabled")).toBeDefined();
  });

  it("activates pacing, updates status to capture when current increases, and turns off", async () => {
    const updateSpy = vi
      .spyOn(defibrillatorService, "updatePacing")
      .mockResolvedValueOnce({
        active: true,
        ratePpm: 75,
        currentMa: 30,
        capturing: false,
        effectiveHeartRate: 35,
      })
      .mockResolvedValueOnce({
        active: true,
        ratePpm: 75,
        currentMa: 55,
        capturing: true,
        effectiveHeartRate: 75,
      })
      .mockResolvedValueOnce({
        active: false,
        ratePpm: 75,
        currentMa: 55,
        capturing: false,
        effectiveHeartRate: 35,
      });

    const wrapper = mount(PacingPanel, { props: { roomCode: "ABC123" } });

    await wrapper.get('[data-testid="pacing-rate-increase"]').trigger("click");
    await wrapper.get('[data-testid="pacing-current-slider"]').setValue("30");
    await wrapper.get('[data-testid="pacing-on-button"]').trigger("click");
    await flushPromises();

    expect(updateSpy).toHaveBeenNthCalledWith(1, {
      active: true,
      ratePpm: 75,
      currentMa: 30,
      roomCode: "ABC123",
    });
    expect(wrapper.get('[data-testid="pacing-status"]').text()).toContain(
      "actief zonder capture",
    );
    expect(
      wrapper.get('[data-testid="pacing-off-button"]').attributes("disabled"),
    ).toBeUndefined();

    await wrapper.get('[data-testid="pacing-current-slider"]').setValue("55");
    await flushPromises();
    expect(wrapper.get('[data-testid="pacing-status"]').text()).toBe(
      "Status: actief met capture (75 ppm · 55 mA)",
    );

    await wrapper.get('[data-testid="pacing-off-button"]').trigger("click");
    await flushPromises();
    expect(wrapper.get('[data-testid="pacing-status"]').text()).toBe(
      "Status: pacing uit",
    );
    expect(useDefibStore().pacingActive).toBe(false);
  });

  it("shows error message when pacing API call fails", async () => {
    vi.spyOn(defibrillatorService, "updatePacing").mockRejectedValueOnce(
      new Error("Start eerst het scenario"),
    );

    const wrapper = mount(PacingPanel, { props: { roomCode: "ABC123" } });
    await wrapper.get('[data-testid="pacing-on-button"]').trigger("click");
    await flushPromises();

    expect(wrapper.get('[data-testid="pacing-error"]').text()).toBe(
      "Start eerst het scenario",
    );
  });
});
