import { defineStore } from "pinia";
import { ref } from "vue";
import api from "../../login/services/refreshService";
import { DEFAULT_PARAMETERS, type Parameters } from "../../lector/type/lector";
import type { ParameterKey } from "../../lector/type/lector";

export const useParameterStore = defineStore("parameters", () => {
  const error = ref<string | null>(null);

  async function changeParameters(
    parameter: ParameterKey,
    value: number,
    roomCode?: string,
  ): Promise<boolean> {
    error.value = null;

    try {
      const path = roomCode
        ? `/rooms/${encodeURIComponent(roomCode)}/simulation/vitals`
        : "/vitals";
      await api.patch(path, { [parameter]: value });
      return true;
    } catch (err: unknown) {
      error.value =
        err instanceof Error
          ? err.message
          : "De parameter kon niet worden aangepast.";
      return false;
    }
  }

  async function getParameters(): Promise<Parameters | null> {
    error.value = null;

    try {
      const res = await api.get("/vitals");
      return {
        ...DEFAULT_PARAMETERS,
        ...res.data,
      };
    } catch (err: unknown) {
      error.value =
        err instanceof Error
          ? err.message
          : "De parameters konden niet worden opgehaald.";
      return null;
    }
  }

  return {
    changeParameters,
    getParameters,
    error,
  };
});
