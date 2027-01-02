import { defineStore } from "pinia";
import { ref } from "vue";
import { apiRequest } from "../../../websocket/api";
import {
  createDefaultMonitorSettings,
  type MonitorSettings,
} from "../../room/types/room";

export const useMonitorSettingsStore = defineStore("monitorSettings", () => {
  const settings = ref<MonitorSettings>(createDefaultMonitorSettings());
  const loading = ref(false);
  const error = ref<string | null>(null);

  async function loadSettings(code: string): Promise<MonitorSettings> {
    loading.value = true;
    error.value = null;
    settings.value = createDefaultMonitorSettings();
    try {
      const response = await apiRequest<MonitorSettings>(
        `/rooms/${encodeURIComponent(code)}/monitor-settings`,
      );
      settings.value = response;
      return response;
    } catch (err) {
      error.value =
        err instanceof Error
          ? err.message
          : "De monitorinstellingen konden niet worden opgehaald.";
      throw err;
    } finally {
      loading.value = false;
    }
  }

  async function updateSettings(
    code: string,
    nextSettings: MonitorSettings,
  ): Promise<MonitorSettings> {
    loading.value = true;
    error.value = null;
    try {
      const response = await apiRequest<MonitorSettings>(
        `/rooms/${encodeURIComponent(code)}/monitor-settings`,
        {
          method: "PATCH",
          body: JSON.stringify(nextSettings),
        },
      );
      settings.value = response;
      return response;
    } catch (err) {
      error.value =
        err instanceof Error
          ? err.message
          : "De monitorinstellingen konden niet worden aangepast.";
      throw err;
    } finally {
      loading.value = false;
    }
  }

  return { settings, loading, error, loadSettings, updateSettings };
});
