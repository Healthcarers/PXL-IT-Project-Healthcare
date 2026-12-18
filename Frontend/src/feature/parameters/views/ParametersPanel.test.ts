import { createPinia, setActivePinia } from "pinia";
import { mount } from "@vue/test-utils";
import { beforeEach, describe, expect, it, vi } from "vitest";
import {
  DEFAULT_PARAMETERS,
  type Parameters,
} from "../../lector/type/lector.ts";
import { useParameterStore } from "../stores/ParameterStore.ts";
import ParametersPanel from "./ParametersPanel.vue";

const RED_BORDER = "border-[#ef4444]";

function mountPanel(overrides: Partial<Parameters>) {
  return mount(ParametersPanel, {
    props: {
      roomCode: "ROOM42",
      parameters: { ...DEFAULT_PARAMETERS, ...overrides },
    },
  });
}

describe("ParametersPanel out-of-range feedback", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.restoreAllMocks();
    vi.spyOn(useParameterStore(), "changeParameters").mockResolvedValue(true);
  });

  it("marks the blood pressure card red when + is pressed at 300 mmHg", async () => {
    const wrapper = mountPanel({ sysIbp: 300 });
    const card = () => wrapper.get('[aria-label="Bloeddruk"]');

    expect(card().classes()).not.toContain(RED_BORDER);

    await wrapper
      .get('[aria-label="Systolische bloeddruk verhogen"]')
      .trigger("click");

    expect(card().classes()).toContain(RED_BORDER);
    expect(wrapper.text()).toContain("tussen 0 en 300 mmHg");
  });

  it("marks the temperature card red when + is pressed at 45 °C", async () => {
    const wrapper = mountPanel({ temperature: 45 });
    const card = () => wrapper.get('[aria-label="Temperatuur"]');

    expect(card().classes()).not.toContain(RED_BORDER);

    await wrapper.get('[aria-label="Temperatuur verhogen"]').trigger("click");

    expect(card().classes()).toContain(RED_BORDER);
    expect(wrapper.text()).toContain("tussen 20,0 en 45,0 °C");
  });

  it("marks the SpO2 card red when + is pressed at 100 %", async () => {
    const wrapper = mountPanel({ spo2: 100 });
    const card = () => wrapper.get('[aria-label="SpO2"]');

    expect(card().classes()).not.toContain(RED_BORDER);

    await wrapper.get('[aria-label="SpO2 verhogen"]').trigger("click");

    expect(card().classes()).toContain(RED_BORDER);
    expect(wrapper.text()).toContain("tussen 0 en 100 %");
  });
});
