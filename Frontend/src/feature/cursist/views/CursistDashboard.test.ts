import { flushPromises, mount } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { defineComponent, h, ref } from "vue";
import * as defibAudio from "../../defibrillator/services/defibAudio.ts";
import { defibrillatorService } from "../../defibrillator/services/defibrillatorService.ts";
import { provideMonitorRoom } from "../../room/composable/useMonitorRoom.ts";
import { CHARGE_DURATION_MS, useDefibStore } from "../../defibrillator/stores/defibStore.ts";
import { useRoomStore } from "../../room/stores/roomStore.ts";
import { useMonitorSettingsStore } from "../../lector/stores/monitorSettingsStore.ts";
import {
  createDefaultMonitorSettings,
  type MonitorSettings,
} from "../../room/types/room.ts";
import {
  resetChannelActive,
  useChannelActive,
} from "../../../websocket/useChannelActive.ts";
import CursistDashboard from "./CursistDashboard.vue";

const { subscribeTopicMock } = vi.hoisted(() => ({
  subscribeTopicMock: vi.fn(),
}));

vi.mock("../../../websocket/stompClient.ts", () => ({
  connected: ref(true),
  subscribeTopic: subscribeTopicMock,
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
    subscribeTopicMock.mockClear();
    vi.spyOn(useMonitorSettingsStore(), "loadSettings").mockResolvedValue(
      createDefaultMonitorSettings(),
    );
  });

  afterEach(() => {
    useDefibStore().cancelCharge();
    vi.useRealTimers();
  });

  it("applies monitor settings received from the room WebSocket", async () => {
    const Host = defineComponent({
      components: { CursistDashboard },
      setup() {
        provideMonitorRoom(() => "RM42");
        return {};
      },
      template: "<CursistDashboard />",
    });
    const wrapper = mount(Host);
    await vi.dynamicImportSettled();
    await flushPromises();

    const subscription = subscribeTopicMock.mock.calls.find(([topic]) =>
      String(topic).endsWith("/monitor-settings-changed"),
    );
    expect(subscription).toBeDefined();
    const onSettingsChanged = subscription?.[1] as
      | ((settings: MonitorSettings) => void)
      | undefined;
    const settings: MonitorSettings = {
      graphs: { ecg: true, spo2: false, etco2: false, ibp: false },
      numericValues: { ecg: false, spo2: true, etco2: true, ibp: true },
      showControlsPanel: true,
    };

    onSettingsChanged?.(settings);
    await flushPromises();

    expect(useMonitorSettingsStore().settings).toEqual(settings);
    expect(wrapper.find('[data-testid="toggle-defibrillator"]').exists()).toBe(
      false,
    );
    expect(wrapper.find('[aria-label="Bedieningspaneel"]').exists()).toBe(true);

    wrapper.unmount();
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
});
