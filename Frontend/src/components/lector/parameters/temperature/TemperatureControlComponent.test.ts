import { createPinia, setActivePinia } from "pinia";
import { mount } from "@vue/test-utils";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { useParameterStore } from "../../../../stores/ParameterStore.ts";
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
});
