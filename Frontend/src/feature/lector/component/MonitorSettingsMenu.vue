<script setup lang="ts">
import { computed, ref, watch } from "vue";
import {
  createDefaultMonitorSettings,
  type MonitorSettings,
} from "../../room/types/room.ts";

const props = withDefaults(
  defineProps<{
    settings: MonitorSettings;
    open: boolean;
    loading?: boolean;
    disabled?: boolean;
    error?: string | null;
  }>(),
  {
    loading: false,
    disabled: false,
    error: null,
  },
);
const emit = defineEmits<{
  "update:open": [open: boolean];
  save: [settings: MonitorSettings];
}>();

const graphOptions = [
  { value: "ecg", label: "ECG", color: "#22c55e" },
  { value: "spo2", label: "SpO₂", color: "#38bdf8" },
  { value: "etco2", label: "EtCO₂", color: "#facc15" },
  { value: "ibp", label: "IBP", color: "#ff0707" },
] as const;

const draft = ref<MonitorSettings>(createDefaultMonitorSettings());
const selectedGraphCount = computed(
  () => Object.values(draft.value.graphs).filter(Boolean).length,
);
const currentSettingsLabel = computed(() => {
  const selectedGraphs: string[] = graphOptions
    .filter((graph) => props.settings.graphs[graph.value])
    .map((graph) => graph.label);
  if (props.settings.showControlsPanel) {
    selectedGraphs.push("Bedieningspaneel");
  }
  return selectedGraphs.length > 0
    ? selectedGraphs.join(", ")
    : "Geen grafieken geselecteerd";
});

function cloneSettings(settings: MonitorSettings): MonitorSettings {
  return {
    graphs: { ...settings.graphs },
    numericValues: { ...settings.numericValues },
    showControlsPanel: settings.showControlsPanel,
  };
}

watch(
  () => props.open,
  (open) => {
    if (open) draft.value = cloneSettings(props.settings);
  },
);

function closeMenu() {
  emit("update:open", false);
}

function saveSettings() {
  emit("save", cloneSettings(draft.value));
}
</script>

<template>
  <div
    class="flex min-h-[78px] items-center justify-between gap-4 rounded-xl border border-[#29292f] bg-[#111113] px-5 py-3"
  >
    <div class="flex min-w-0 flex-col gap-1">
      <span class="text-base leading-tight text-white/65">
        Huidige monitorweergave
      </span>
      <h2 class="!m-0 truncate text-xl font-bold leading-tight text-white">
        {{ currentSettingsLabel }}
      </h2>
    </div>
    <button
      type="button"
      :disabled="loading || disabled"
      class="min-w-[104px] rounded-lg border-2 border-white/90 px-4 py-3 text-base font-bold text-white transition hover:border-white hover:bg-white/10 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-white/60 disabled:cursor-not-allowed disabled:opacity-50"
      @click="emit('update:open', true)"
    >
      Instellen
    </button>
  </div>

  <div
    v-if="open"
    class="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4"
    @click.self="closeMenu"
  >
    <section
      role="dialog"
      aria-modal="true"
      aria-labelledby="monitor-settings-title"
      class="w-full max-w-lg rounded-2xl border border-[#29292f] bg-[#111113] p-5 text-white shadow-2xl"
    >
      <div class="mb-4 flex items-center justify-between gap-4">
        <h2 id="monitor-settings-title" class="!m-0 text-lg font-bold">
          Monitorinstellingen
        </h2>
        <button
          type="button"
          class="rounded-lg px-3 py-1 text-sm text-white/70 hover:bg-white/10 hover:text-white"
          aria-label="Sluiten"
          @click="closeMenu"
        >
          Sluiten
        </button>
      </div>
      <fieldset class="flex flex-col gap-3">
        <legend class="mb-2 text-sm font-semibold text-white/70">
          Grafieken
        </legend>
        <div
          v-for="graph in graphOptions"
          :key="graph.value"
          class="rounded-xl border p-3"
          :style="{
            borderColor: `${graph.color}66`,
            backgroundColor: `${graph.color}0a`,
          }"
        >
          <label
            class="flex cursor-pointer items-center gap-3 font-semibold"
            :style="{ color: graph.color }"
          >
            <input
              v-model="draft.graphs[graph.value]"
              type="checkbox"
              :data-testid="`graph-${graph.value}`"
              class="size-4"
              :style="{ accentColor: graph.color }"
            />
            <span>{{ graph.label }}</span>
          </label>
          <label
            class="ml-7 mt-3 flex cursor-pointer items-center gap-3 text-sm text-white/75"
            :class="{ 'cursor-not-allowed opacity-45': !draft.graphs[graph.value] }"
          >
            <input
              v-model="draft.numericValues[graph.value]"
              type="checkbox"
              :data-testid="`numeric-values-${graph.value}`"
              :disabled="!draft.graphs[graph.value]"
              class="size-4"
              :style="{ accentColor: graph.color }"
            />
            <span>Numerieke waarden tonen</span>
          </label>
        </div>
      </fieldset>
      <label
        class="mt-5 flex cursor-pointer items-center gap-3 rounded-xl border border-[#3a3a44] px-4 py-3 font-semibold"
      >
        <input
          v-model="draft.showControlsPanel"
          type="checkbox"
          data-testid="controls-panel"
          class="size-4 accent-white"
        />
        <span>Bedieningspaneel tonen</span>
      </label>
      <p v-if="selectedGraphCount === 0" class="mt-3 text-sm text-amber-200">
        Selecteer minstens één grafiek.
      </p>
      <p v-if="error" role="alert" class="mt-3 text-sm text-red-300">
        {{ error }}
      </p>
      <div class="mt-5 flex justify-end gap-3">
        <button
          type="button"
          class="rounded-lg border border-white/50 px-4 py-2 text-sm font-semibold transition hover:bg-white/10"
          :disabled="loading"
          @click="closeMenu"
        >
          Annuleren
        </button>
        <button
          type="button"
          class="rounded-lg border border-white/70 bg-white px-4 py-2 text-sm font-semibold text-[#111113] transition hover:bg-white/80 disabled:cursor-not-allowed disabled:opacity-50"
          :disabled="loading || disabled || selectedGraphCount === 0"
          @click="saveSettings"
        >
          {{ loading ? "Opslaan..." : "Opslaan" }}
        </button>
      </div>
    </section>
  </div>
</template>
