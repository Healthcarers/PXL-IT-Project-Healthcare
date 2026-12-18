import { createPinia, setActivePinia } from "pinia";
import { mount } from "@vue/test-utils";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { PARAMETER_BOUNDS } from "../../../lector/type/lector.ts";
import { useParameterStore } from "../../stores/ParameterStore.ts";
import TemperatureControlComponent from "./TemperatureControlComponent.vue";

describe("TemperatureControlComponent", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.restoreAllMocks();
  });

  it("increments the temperature by 0.5 and uses the horizontal layout", async () => {
    const store = useParameterStore();
    const changeParameters = vi
      .spyOn(store, "changeParameters")
      .mockResolvedValue(true);
    const wrapper = mount(TemperatureControlComponent, {
      props: { modelValue: 36.8, roomCode: "ROOM42", horizontal: true },
    });

    expect(wrapper.get('[data-testid="temperature-value"]').text()).toBe(
      "36,8",
    );
    expect(wrapper.text()).toContain("stap 0,5 °C");

    await wrapper.get('[aria-label="Temperatuur verhogen"]').trigger("click");

    expect(wrapper.emitted("update:modelValue")).toEqual([[37.3]]);
    expect(changeParameters).toHaveBeenCalledWith(
      "temperature",
      37.3,
      "ROOM42",
    );
  });
  it("uses the same 20-45 °C range as the backend and the scenario form", () => {
    expect(PARAMETER_BOUNDS.temperature.min).toBe(20);
    expect(PARAMETER_BOUNDS.temperature.max).toBe(45);
    expect(PARAMETER_BOUNDS.temperature.errorMessage).toContain(
      "20,0 en 45,0 °C",
    );
  });

  it("increases the temperature above 43 °C", async () => {
    const store = useParameterStore();
    const changeParameters = vi
      .spyOn(store, "changeParameters")
      .mockResolvedValue(true);
    const wrapper = mount(TemperatureControlComponent, {
      props: { modelValue: 43, roomCode: "ROOM42" },
    });

    await wrapper.get('[aria-label="Temperatuur verhogen"]').trigger("click");

    expect(wrapper.emitted("update:modelValue")).toEqual([[43.5]]);
    expect(changeParameters).toHaveBeenCalledWith(
      "temperature",
      43.5,
      "ROOM42",
    );
  });

  it("decreases the temperature below 30 °C", async () => {
    const store = useParameterStore();
    const changeParameters = vi
      .spyOn(store, "changeParameters")
      .mockResolvedValue(true);
    const wrapper = mount(TemperatureControlComponent, {
      props: { modelValue: 30, roomCode: "ROOM42" },
    });

    await wrapper.get('[aria-label="Temperatuur verlagen"]').trigger("click");

    expect(wrapper.emitted("update:modelValue")).toEqual([[29.5]]);
    expect(changeParameters).toHaveBeenCalledWith(
      "temperature",
      29.5,
      "ROOM42",
    );
  });

  it("refuses to go above 45 °C", async () => {
    const store = useParameterStore();
    const changeParameters = vi
      .spyOn(store, "changeParameters")
      .mockResolvedValue(true);
    const wrapper = mount(TemperatureControlComponent, {
      props: { modelValue: 45, roomCode: "ROOM42" },
    });

    await wrapper.get('[aria-label="Temperatuur verhogen"]').trigger("click");

    expect(wrapper.emitted("out-of-range")).toHaveLength(1);
    expect(wrapper.emitted("update:modelValue")).toBeUndefined();
    expect(changeParameters).not.toHaveBeenCalled();
  });

  it("refuses to go below 20 °C", async () => {
    const store = useParameterStore();
    const changeParameters = vi
      .spyOn(store, "changeParameters")
      .mockResolvedValue(true);
    const wrapper = mount(TemperatureControlComponent, {
      props: { modelValue: 20, roomCode: "ROOM42" },
    });

    await wrapper.get('[aria-label="Temperatuur verlagen"]').trigger("click");

    expect(wrapper.emitted("out-of-range")).toHaveLength(1);
    expect(changeParameters).not.toHaveBeenCalled();
  });

  it("shows a red border when the parent flags an out-of-range attempt", () => {
    const wrapper = mount(TemperatureControlComponent, {
      props: { modelValue: 45, roomCode: "ROOM42", outOfRange: true },
    });

    expect(wrapper.get('[aria-label="Temperatuur"]').classes()).toContain(
      "border-[#ef4444]",
    );
  });
});
