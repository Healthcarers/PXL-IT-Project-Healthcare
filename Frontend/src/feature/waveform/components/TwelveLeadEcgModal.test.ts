// @vitest-environment happy-dom

import { mount } from "@vue/test-utils";
import { describe, expect, it } from "vitest";
import type {
  EcgLeadKey,
  TwelveLeadEcgCapture,
} from "../../room/services/roomSimulationService.ts";
import TwelveLeadEcgModal from "./TwelveLeadEcgModal.vue";

function makeCapture(heartRate = 75): TwelveLeadEcgCapture {
  const keys: EcgLeadKey[] = [
    "I",
    "II",
    "III",
    "aVR",
    "aVL",
    "aVF",
    "V1",
    "V2",
    "V3",
    "V4",
    "V5",
    "V6",
  ];
  const leads = Object.fromEntries(
    keys.map((k) => [k, new Array<number>(2500).fill(0)]),
  ) as Record<EcgLeadKey, number[]>;

  return {
    sampleRate: 250,
    durationSeconds: 10,
    heartRate,
    capturedAt: "2027-01-02T01:30:00Z",
    leads,
  };
}

describe("TwelveLeadEcgModal.vue", () => {
  it("toont de titel zonder (10 s), kalibratie en HF zonder ritmenaam en sluit via X-knop of Escape", async () => {
    const wrapper = mount(TwelveLeadEcgModal, {
      props: { roomCode: "RM42", capture: makeCapture(75) },
    });

    expect(wrapper.get("#twelve-lead-modal-title").text()).toBe("12-lead ECG");
    expect(wrapper.find('[data-testid="twelve-lead-canvas"]').exists()).toBe(true);

    const meta = wrapper.get('[data-testid="twelve-lead-meta"]').text();
    expect(meta).toContain("Room RM42");
    expect(meta).toContain("HF: 75 bpm");
    expect(meta).toContain("25 mm/s");
    expect(meta).toContain("10 mm/mV");
    expect(wrapper.text()).not.toContain("SINUS");
    expect(wrapper.text()).not.toContain("Sinusritme");

    const closeBtn = wrapper.get('[data-testid="twelve-lead-close"]');
    expect(closeBtn.attributes("aria-label")).toBe("Sluiten");
    expect(closeBtn.text()).toBe("");

    await closeBtn.trigger("click");
    window.dispatchEvent(new KeyboardEvent("keydown", { key: "Escape" }));
    expect(wrapper.emitted("close")).toHaveLength(2);

    wrapper.unmount();
  });

  it("toont aftelling inline op de knop Nieuwe opname zonder banner terwijl vorige opname zichtbaar blijft", async () => {
    const wrapper = mount(TwelveLeadEcgModal, {
      props: {
        roomCode: "RM42",
        capture: makeCapture(75),
        acquiring: false,
        remainingSec: 10,
      },
    });

    const recaptureBtn = wrapper.get('[data-testid="twelve-lead-recapture"]');
    expect(recaptureBtn.text()).toBe("Nieuwe opname");
    expect(recaptureBtn.attributes("disabled")).toBeUndefined();
    await recaptureBtn.trigger("click");
    expect(wrapper.emitted("recapture")).toHaveLength(1);

    await wrapper.setProps({ acquiring: true, remainingSec: 6 });
    expect(recaptureBtn.text()).toBe("Opnemen (6 s)");
    expect(recaptureBtn.attributes("disabled")).toBeDefined();
    expect(wrapper.find('[data-testid="twelve-lead-canvas"]').exists()).toBe(true);
    expect(wrapper.text()).not.toContain("10-seconden opname bezig");

    wrapper.unmount();
  });

  it("toont info- of foutmelding wanneer aanwezig", () => {
    const infoWrapper = mount(TwelveLeadEcgModal, {
      props: { roomCode: "RM42", infoMessage: "De simulatie is nog niet gestart." },
    });
    expect(infoWrapper.get('[data-testid="twelve-lead-info"]').text()).toContain(
      "nog niet gestart",
    );
    infoWrapper.unmount();

    const errorWrapper = mount(TwelveLeadEcgModal, {
      props: { roomCode: "RM42", errorMessage: "Kon het 12-lead ECG niet opnemen." },
    });
    expect(errorWrapper.get('[data-testid="twelve-lead-error"]').text()).toContain(
      "Kon het 12-lead ECG niet opnemen",
    );
    errorWrapper.unmount();
  });
});
