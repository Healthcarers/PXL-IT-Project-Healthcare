import { flushPromises, mount } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { defineComponent, h, ref } from "vue";
import * as defibAudio from "../../defibrillator/services/defibAudio.ts";
import { defibrillatorService } from "../../defibrillator/services/defibrillatorService.ts";
import {
  ECG_ACQUISITION_DURATION_MS,
  roomSimulationService,
  type EcgLeadKey,
  type TwelveLeadEcgCapture,
} from "../../room/services/roomSimulationService.ts";
import { provideMonitorRoom } from "../../room/composable/useMonitorRoom.ts";
import { CHARGE_DURATION_MS, useDefibStore } from "../../defibrillator/stores/defibStore.ts";
import { useRoomStore } from "../../room/stores/roomStore.ts";
import {
  resetChannelActive,
  useChannelActive,
} from "../../../websocket/useChannelActive.ts";
import CursistDashboard from "./CursistDashboard.vue";

vi.mock("../../../websocket/stompClient.ts", () => ({
  connected: ref(true),
  subscribeTopic: vi.fn(() => vi.fn()),
}));

vi.mock("../../vitals/composable/useVitals.ts", () => ({
  useVitals: () => ({ vitals: ref(null) }),
}));

vi.mock("../../waveform/composable/useHeartbeatSound.ts", () => ({
  useHeartbeatSound: vi.fn(),
}));

vi.mock("../../waveform/components/SweepChart.vue", () => ({
  default: defineComponent({
    render: () => h("div", { "data-testid": "sweep-chart" }),
  }),
}));

describe("CursistDashboard.vue", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.restoreAllMocks();
    resetChannelActive();
  });

  afterEach(() => {
    useDefibStore().cancelCharge();
    vi.useRealTimers();
  });

  it("toggles between monitor and defibrillator view while preserving selected joules", async () => {
    const wrapper = mount(CursistDashboard);
    await vi.dynamicImportSettled();
    await flushPromises();

    const toggleBtn = wrapper.get('[data-testid="toggle-defibrillator"]');
    expect(toggleBtn.text()).toBe("Defibrillator");
    expect(wrapper.find('[data-testid="energy-value"]').exists()).toBe(false);

    await toggleBtn.trigger("click");
    expect(toggleBtn.text()).toBe("Terug naar monitor");
    expect(wrapper.get('[data-testid="energy-value"]').text()).toBe("150 J");

    await wrapper
      .get('button[aria-label="Verhoog energie met 10 J"]')
      .trigger("click");
    expect(wrapper.get('[data-testid="energy-value"]').text()).toBe("160 J");

    // Return to monitor and reopen defibrillator; chosen energy stays 160 J
    await toggleBtn.trigger("click");
    expect(toggleBtn.text()).toBe("Defibrillator");
    await toggleBtn.trigger("click");
    expect(wrapper.get('[data-testid="energy-value"]').text()).toBe("160 J");

    wrapper.unmount();
  });

  it("keeps charging when returning to monitor and cancels charge on dashboard unmount", async () => {
    vi.useFakeTimers();
    const stopSoundSpy = vi.spyOn(defibAudio, "stopChargeSound");
    const wrapper = mount(CursistDashboard);
    await vi.dynamicImportSettled();
    await flushPromises();

    const toggleBtn = wrapper.get('[data-testid="toggle-defibrillator"]');
    await toggleBtn.trigger("click");
    await wrapper.get('[data-testid="charge-button"]').trigger("click");

    // Returning to monitor keeps charging in background
    await toggleBtn.trigger("click");
    await vi.advanceTimersByTimeAsync(CHARGE_DURATION_MS);
    await toggleBtn.trigger("click");
    expect(wrapper.get('[data-testid="charge-status"]').text()).toBe(
      "Status: geladen (150 J)",
    );

    // Leaving the dashboard unmounts CursistDashboard and resets charge state + stops sound
    wrapper.unmount();
    expect(useDefibStore().chargeStatus).toBe("idle");
    expect(stopSoundSpy).toHaveBeenCalled();
  });

  it("passes active room code when delivering a shock from the monitor dashboard", async () => {
    vi.useFakeTimers();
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
    useRoomStore().setRoom({
      id: "room-1",
      code: "RM42",
      name: "Spoed",
      description: null,
      preHistory: null,
      status: "STARTED",
      ownerId: "host-1",
      createdAt: "2026-12-03T12:00:00",
      participantCount: 2,
    });

    const wrapper = mount(CursistDashboard);
    await vi.dynamicImportSettled();
    await flushPromises();

    await wrapper.get('[data-testid="toggle-defibrillator"]').trigger("click");
    await wrapper.get('[data-testid="charge-button"]').trigger("click");
    await vi.advanceTimersByTimeAsync(CHARGE_DURATION_MS);
    await wrapper.get('[data-testid="shock-button"]').trigger("click");
    await flushPromises();

    expect(shockSpy).toHaveBeenCalledWith({
      energyJoules: 150,
      roomCode: "RM42",
    });
    wrapper.unmount();
  });

  it("resets chart visibility when entering a room and when its room code changes", async () => {
    const ecg = useChannelActive("ecg");
    const spo2 = useChannelActive("spo2");
    ecg.active.value = true;
    spo2.active.value = true;

    const wrapper = mount(CursistDashboard, {
      props: { roomCode: "RM42" },
    });
    await vi.dynamicImportSettled();
    await flushPromises();

    expect(ecg.active.value).toBe(false);
    expect(spo2.active.value).toBe(false);

    ecg.active.value = true;
    spo2.active.value = true;
    await wrapper.setProps({ roomCode: "RM43" });

    expect(ecg.active.value).toBe(false);
    expect(spo2.active.value).toBe(false);
    wrapper.unmount();
  });

  it("forwards monitor room context code when shocking without props or roomStore entry", async () => {
    vi.useFakeTimers();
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

    const Host = defineComponent({
      components: { CursistDashboard },
      setup() {
        provideMonitorRoom(() => "pr38rm");
        return {};
      },
      template: "<CursistDashboard />",
    });

    const wrapper = mount(Host);
    await vi.dynamicImportSettled();
    await flushPromises();

    await wrapper.get('[data-testid="toggle-defibrillator"]').trigger("click");
    await wrapper.get('[data-testid="charge-button"]').trigger("click");
    await vi.advanceTimersByTimeAsync(CHARGE_DURATION_MS);
    await wrapper.get('[data-testid="shock-button"]').trigger("click");
    await flushPromises();

    expect(shockSpy).toHaveBeenCalledWith({
      energyJoules: 150,
      roomCode: "PR38RM",
    });
    wrapper.unmount();
  });

  it("runs a real 10-second 12-lead ECG acquisition via inline countdown and lets cursist view latest capture during a new recording", async () => {
    vi.useFakeTimers();
    const keys: EcgLeadKey[] = [
      "I", "II", "III", "aVR", "aVL", "aVF", "V1", "V2", "V3", "V4", "V5", "V6",
    ];
    const makeCapture = (heartRate: number): TwelveLeadEcgCapture => ({
      sampleRate: 250,
      durationSeconds: 10,
      heartRate,
      capturedAt: "2027-01-02T01:30:00Z",
      leads: Object.fromEntries(
        keys.map((k) => [k, new Array<number>(2500).fill(0)]),
      ) as Record<EcgLeadKey, number[]>,
    });

    const activeSpy = vi
      .spyOn(roomSimulationService, "isSimulationActive")
      .mockResolvedValue(true);
    const captureSpy = vi
      .spyOn(roomSimulationService, "captureTwelveLeadEcg")
      .mockResolvedValueOnce(makeCapture(75))
      .mockResolvedValueOnce(makeCapture(120));

    const wrapper = mount(CursistDashboard, {
      props: { roomCode: "RM42" },
    });
    await vi.dynamicImportSettled();
    await flushPromises();

    const recordBtn = wrapper.get('[data-testid="capture-12-lead"]');
    const viewBtn = wrapper.get('[data-testid="view-12-lead"]');
    expect(recordBtn.text()).toBe("12-lead opnemen");
    expect(viewBtn.attributes("disabled")).toBeDefined();

    // Start charging defibrillator, then start 10-second 12-lead recording
    await wrapper.get('[data-testid="toggle-defibrillator"]').trigger("click");
    await wrapper.get('[data-testid="charge-button"]').trigger("click");
    await recordBtn.trigger("click");
    await flushPromises();

    expect(activeSpy).toHaveBeenCalledWith("RM42");
    expect(recordBtn.text()).toBe("Opnemen (10 s)");
    expect(recordBtn.attributes("disabled")).toBeDefined();
    expect(wrapper.find('[data-testid="twelve-lead-modal"]').exists()).toBe(false);
    expect(captureSpy).not.toHaveBeenCalled();

    // Charge finishes cleanly while 12-lead acquisition is still counting down
    await vi.advanceTimersByTimeAsync(CHARGE_DURATION_MS);
    expect(wrapper.get('[data-testid="charge-status"]').text()).toBe(
      "Status: geladen (150 J)",
    );
    expect(captureSpy).not.toHaveBeenCalled();

    // Finish first 10-second recording; modal opens with HF 75 bpm
    await vi.advanceTimersByTimeAsync(ECG_ACQUISITION_DURATION_MS - CHARGE_DURATION_MS);
    await flushPromises();

    expect(captureSpy).toHaveBeenCalledTimes(1);
    expect(recordBtn.text()).toBe("12-lead opnemen");
    expect(viewBtn.attributes("disabled")).toBeUndefined();
    expect(wrapper.get('[data-testid="twelve-lead-meta"]').text()).toContain("HF: 75 bpm");

    // Close modal, start a second recording, and reopen modal mid-recording to keep viewing first capture
    await wrapper.get('[data-testid="twelve-lead-close"]').trigger("click");
    expect(wrapper.find('[data-testid="twelve-lead-modal"]').exists()).toBe(false);

    await recordBtn.trigger("click");
    await flushPromises();
    await vi.advanceTimersByTimeAsync(3000);
    expect(recordBtn.text()).toBe("Opnemen (7 s)");

    await viewBtn.trigger("click");
    expect(wrapper.find('[data-testid="twelve-lead-modal"]').exists()).toBe(true);
    expect(wrapper.get('[data-testid="twelve-lead-meta"]').text()).toContain("HF: 75 bpm");
    expect(wrapper.get('[data-testid="twelve-lead-recapture"]').text()).toBe("Opnemen (7 s)");

    // When second 10-second recording completes, modal updates in place to HF 120 bpm
    await vi.advanceTimersByTimeAsync(7000);
    await flushPromises();
    expect(captureSpy).toHaveBeenCalledTimes(2);
    expect(wrapper.get('[data-testid="twelve-lead-meta"]').text()).toContain("HF: 120 bpm");
    expect(wrapper.get('[data-testid="twelve-lead-recapture"]').text()).toBe("Nieuwe opname");

    wrapper.unmount();
  });

  it("reports READY rooms immediately without waiting 10 seconds", async () => {
    vi.useFakeTimers();
    const activeSpy = vi
      .spyOn(roomSimulationService, "isSimulationActive")
      .mockResolvedValue(false);
    const captureSpy = vi.spyOn(roomSimulationService, "captureTwelveLeadEcg");

    const wrapper = mount(CursistDashboard, {
      props: { roomCode: "RM42" },
    });
    await vi.dynamicImportSettled();
    await flushPromises();

    await wrapper.get('[data-testid="capture-12-lead"]').trigger("click");
    await flushPromises();

    expect(activeSpy).toHaveBeenCalledWith("RM42");
    expect(wrapper.get('[data-testid="capture-12-lead"]').text()).toBe(
      "12-lead opnemen",
    );
    expect(wrapper.get('[data-testid="twelve-lead-info"]').text()).toContain(
      "nog niet gestart",
    );
    expect(captureSpy).not.toHaveBeenCalled();

    wrapper.unmount();
  });
});
