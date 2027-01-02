import { mount } from "@vue/test-utils";
import { defineComponent, h } from "vue";
import { describe, expect, it, vi } from "vitest";
import PatientMonitorGrid from "./PatientMonitorGrid.vue";

function stub(testId: string) {
  return defineComponent({
    render() {
      return h("div", { "data-testid": testId });
    },
  });
}

vi.mock("./MonitorChartsWrapper.vue", () => ({
  default: defineComponent({
    props: { settings: Object },
    render() {
      return h("div", { "data-testid": "charts" });
    },
  }),
}));
vi.mock("./HeartRateCard.vue", () => ({ default: stub("heart-rate") }));
vi.mock("./SpO2Card.vue", () => ({ default: stub("spo2-value") }));
vi.mock("./Etco2Card.vue", () => ({ default: stub("etco2-value") }));
vi.mock("./IbpCard.vue", () => ({ default: stub("ibp-value") }));
vi.mock("./TemperatureCard.vue", () => ({ default: stub("temperature-value") }));
vi.mock("./RespirationRateCard.vue", () => ({ default: stub("respiration-value") }));

describe("PatientMonitorGrid.vue", () => {
  it("shows only selected graphs' numeric cards and enables the controls panel", () => {
    const wrapper = mount(PatientMonitorGrid, {
      props: {
        settings: {
          graphs: { ecg: true, spo2: false, etco2: true, ibp: false },
          numericValues: { ecg: false, spo2: true, etco2: true, ibp: true },
          showControlsPanel: true,
        },
      },
      slots: { defibrillator: "<div>Defibrillatie</div>" },
    });

    expect(wrapper.find('[data-testid="heart-rate"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="spo2-value"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="etco2-value"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="ibp-value"]').exists()).toBe(false);
    expect(wrapper.find('[data-testid="temperature-value"]').exists()).toBe(true);
    expect(wrapper.find('[data-testid="respiration-value"]').exists()).toBe(true);
    expect(wrapper.find('[aria-label="Bedieningspaneel"]').exists()).toBe(true);

    wrapper.unmount();
  });
});
