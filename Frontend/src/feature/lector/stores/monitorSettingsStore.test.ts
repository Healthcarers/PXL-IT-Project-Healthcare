import { createPinia, setActivePinia } from "pinia";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { useMonitorSettingsStore } from "./monitorSettingsStore";
import { createDefaultMonitorSettings } from "../../room/types/room";

const { apiRequestMock } = vi.hoisted(() => ({
  apiRequestMock: vi.fn(),
}));

vi.mock("../../../websocket/api", () => ({
  apiRequest: apiRequestMock,
}));

describe("monitorSettingsStore", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    apiRequestMock.mockReset();
  });

  it("loads room settings from the monitor-settings endpoint", async () => {
    const settings = createDefaultMonitorSettings();
    apiRequestMock.mockResolvedValue(settings);
    const store = useMonitorSettingsStore();

    await store.loadSettings("AB 1234");

    expect(apiRequestMock).toHaveBeenCalledWith(
      "/rooms/AB%201234/monitor-settings",
    );
    expect(store.settings).toEqual(settings);
  });

  it("saves the full settings object to the monitor-settings endpoint", async () => {
    const settings = {
      graphs: { ecg: true, spo2: false, etco2: true, ibp: false },
      numericValues: { ecg: false, spo2: true, etco2: true, ibp: false },
      showControlsPanel: true,
    };
    apiRequestMock.mockResolvedValue(settings);
    const store = useMonitorSettingsStore();

    await store.updateSettings("AB1234", settings);

    expect(apiRequestMock).toHaveBeenCalledWith(
      "/rooms/AB1234/monitor-settings",
      {
        method: "PATCH",
        body: JSON.stringify(settings),
      },
    );
    expect(store.settings).toEqual(settings);
  });
});
