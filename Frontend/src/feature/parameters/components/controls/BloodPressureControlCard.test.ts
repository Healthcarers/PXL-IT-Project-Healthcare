import { createPinia, setActivePinia } from "pinia";
import { mount } from "@vue/test-utils";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { PARAMETER_BOUNDS } from "../../../lector/type/lector.ts";
import { useParameterStore } from "../../stores/ParameterStore.ts";
import BloodPressureControlCard from "./BloodPressureControlCard.vue";

function mountCard(systolic: number, diastolic: number) {
  return mount(BloodPressureControlCard, {
    props: { systolic, diastolic, roomCode: "ROOM42" },
  });
}

describe("BloodPressureControlCard", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.restoreAllMocks();
  });

  it("uses the same 0-300 mmHg range as the backend and the scenario form", () => {
    expect(PARAMETER_BOUNDS.sysIbp.min).toBe(0);
    expect(PARAMETER_BOUNDS.sysIbp.max).toBe(300);
    expect(PARAMETER_BOUNDS.diasIbp.max).toBe(300);
    expect(PARAMETER_BOUNDS.sysIbp.errorMessage).toContain("0 en 300 mmHg");
  });

  it("increases the systolic pressure above 200 mmHg", async () => {
    const store = useParameterStore();
    const changeParameters = vi
      .spyOn(store, "changeParameters")
      .mockResolvedValue(true);
    const wrapper = mountCard(200, 80);

    await wrapper
      .get('[aria-label="Systolische bloeddruk verhogen"]')
      .trigger("click");

    expect(wrapper.emitted("update:systolic")).toEqual([[201]]);
    expect(wrapper.emitted("out-of-range")).toBeUndefined();
    expect(changeParameters).toHaveBeenCalledWith("sysIbp", 201, "ROOM42");
  });

  it("decreases the diastolic pressure when it was set above 200 mmHg", async () => {
    const store = useParameterStore();
    const changeParameters = vi
      .spyOn(store, "changeParameters")
      .mockResolvedValue(true);
    const wrapper = mountCard(280, 250);

    await wrapper
      .get('[aria-label="Diastolische bloeddruk selecteren"]')
      .trigger("click");
    await wrapper
      .get('[aria-label="Diastolische bloeddruk verlagen"]')
      .trigger("click");

    expect(wrapper.emitted("update:diastolic")).toEqual([[249]]);
    expect(changeParameters).toHaveBeenCalledWith("diasIbp", 249, "ROOM42");
  });

  it("refuses to go above 300 mmHg", async () => {
    const store = useParameterStore();
    const changeParameters = vi
      .spyOn(store, "changeParameters")
      .mockResolvedValue(true);
    const wrapper = mountCard(300, 80);

    await wrapper
      .get('[aria-label="Systolische bloeddruk verhogen"]')
      .trigger("click");

    expect(wrapper.emitted("out-of-range")).toHaveLength(1);
    expect(wrapper.emitted("update:systolic")).toBeUndefined();
    expect(changeParameters).not.toHaveBeenCalled();
  });

  it("refuses to go below 0 mmHg", async () => {
    const store = useParameterStore();
    const changeParameters = vi
      .spyOn(store, "changeParameters")
      .mockResolvedValue(true);
    const wrapper = mountCard(0, 0);

    await wrapper
      .get('[aria-label="Systolische bloeddruk verlagen"]')
      .trigger("click");

    expect(wrapper.emitted("out-of-range")).toHaveLength(1);
    expect(changeParameters).not.toHaveBeenCalled();
  });

  it("shows a red border when the parent flags an out-of-range attempt", () => {
    const wrapper = mount(BloodPressureControlCard, {
      props: {
        systolic: 300,
        diastolic: 80,
        roomCode: "ROOM42",
        outOfRange: true,
      },
    });

    expect(wrapper.get('[aria-label="Bloeddruk"]').classes()).toContain(
      "border-[#ef4444]",
    );
  });

  it("has no red border for a valid value without an out-of-range attempt", () => {
    const wrapper = mountCard(300, 80);

    expect(wrapper.get('[aria-label="Bloeddruk"]').classes()).not.toContain(
      "border-[#ef4444]",
    );
  });
});
