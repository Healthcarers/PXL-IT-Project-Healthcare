import { defineStore } from "pinia";
import { ref } from "vue";
import { apiRequest } from "../../../websocket/api";
import type { MonitorLayout } from "../../room/types/room";

export type { MonitorLayout } from "../../room/types/room";

interface MonitorLayoutResponse {
  layout: MonitorLayout;
}

export const useMonitorLayoutStore = defineStore("monitorLayout", () => {
  const layout = ref<MonitorLayout>("STANDARD_4_GRAPHS");
  const loading = ref(false);
  const error = ref<string | null>(null);

  async function loadLayout(code: string): Promise<MonitorLayout> {
    loading.value = true;
    error.value = null;
    try {
      const response = await apiRequest<MonitorLayoutResponse>(
        `/rooms/${encodeURIComponent(code)}/layout`,
      );
      layout.value = response.layout;
      return response.layout;
    } catch (err) {
      error.value =
        err instanceof Error
          ? err.message
          : "De schermlayout kon niet worden opgehaald.";
      throw err;
    } finally {
      loading.value = false;
    }
  }

  async function updateLayout(
    code: string,
    nextLayout: MonitorLayout,
  ): Promise<MonitorLayout> {
    loading.value = true;
    error.value = null;
    try {
      const response = await apiRequest<MonitorLayoutResponse>(
        `/rooms/${encodeURIComponent(code)}/layout`,
        {
          method: "PATCH",
          body: JSON.stringify({ layout: nextLayout }),
        },
      );
      layout.value = response.layout;
      return response.layout;
    } catch (err) {
      error.value =
        err instanceof Error
          ? err.message
          : "De schermlayout kon niet worden aangepast.";
      throw err;
    } finally {
      loading.value = false;
    }
  }

  return { layout, loading, error, loadLayout, updateLayout };
});
