<script setup lang="ts">
import { computed, ref } from "vue";
import {
  PARAMETER_BOUNDS,
  type Parameters,
  type ParameterKey,
} from "../../lector/type/lector.ts";
import HeartRateControlCard from "../components/controls/HeartRateControlCard.vue";
import { useParameterStore } from "../stores/ParameterStore.ts";
import Spo2ControlCard from "../components/controls/Spo2ControlCard.vue";
import CapnoRespControlCard from "../components/controls/CapnoRespControlCard.vue";
import type { CapnoRespMode } from "../../lector/type/lector.ts";
import BloodPressureControlCard from "../components/controls/BloodPressureControlCard.vue";
import TemperatureControlComponent from "../components/controls/TemperatureControlComponent.vue";
import type { RhythmInfo } from "../../room/services/roomSimulationService.ts";

const RHYTHM_LABELS: Record<string, string> = {
  SINUS: "Sinusritme",
  ASYSTOLE: "Asystolie",
};

const store = useParameterStore();

const props = withDefaults(
  defineProps<{
    roomCode: string;
    parameters: Parameters;
    expanded?: boolean;
    rhythms?: RhythmInfo[];
    activeRhythm?: RhythmInfo | null;
    rhythmBusy?: boolean;
    rhythmError?: string | null;
  }>(),
  {
    expanded: false,
    rhythms: () => [],
    activeRhythm: null,
    rhythmBusy: false,
    rhythmError: null,
  },
);

const emit = defineEmits<{
  "update:parameters": [value: Parameters];
  "select-rhythm": [type: string];
}>();

const selectedRhythmType = computed(
  () => props.activeRhythm?.type ?? props.rhythms[0]?.type ?? "",
);

function rhythmLabel(type: string): string {
  return RHYTHM_LABELS[type] ?? type;
}

function handleRhythmChange(event: Event) {
  const value = (event.target as HTMLSelectElement).value;
  if (value && value !== selectedRhythmType.value) {
    emit("select-rhythm", value);
  }
}

const outOfRangeKey = ref<ParameterKey | null>(null);

const capnoOutOfRangeMode = computed<CapnoRespMode | null>(() => {
  if (outOfRangeKey.value === "etco2") return "etco2";
  if (outOfRangeKey.value === "respRate") return "respRate";
  return null;
});

const activeErrorMessage = computed<string | null>(() => {
  if (!outOfRangeKey.value) return null;
  return PARAMETER_BOUNDS[outOfRangeKey.value].errorMessage;
});

function handleOutOfRange(key: ParameterKey) {
  outOfRangeKey.value = key;
}

function updateParam<K extends keyof Parameters>(
  field: K,
  value: Parameters[K],
) {
  outOfRangeKey.value = null;
  emit("update:parameters", {
    ...props.parameters,
    [field]: value,
  });
}
</script>

<template>
  <section
    aria-label="Parameters (realtime)"
    class="flex flex-col rounded-2xl border border-[#222228] bg-[#0e0e11] p-3 sm:p-4"
  >
    <div class="mb-3 flex flex-wrap items-center justify-between gap-2">
      <h2 class="!m-0 text-base font-bold text-white">Parameters (realtime)</h2>

      <div
        v-if="rhythms.length > 0"
        class="flex items-center gap-2"
      >
        <label
          for="rhythm-select"
          class="text-xs font-semibold uppercase tracking-wide text-[#a1a1aa]"
        >
          Hartritme
        </label>
        <select
          id="rhythm-select"
          data-testid="rhythm-select"
          aria-label="Hartritme"
          :value="selectedRhythmType"
          :disabled="rhythmBusy"
          class="rounded-xl border border-[#3a3a44] bg-[#141418] px-3 py-1.5 text-sm font-medium text-white outline-none transition hover:border-white/50 focus-visible:border-[#22c55e] disabled:cursor-not-allowed disabled:opacity-50"
          @change="handleRhythmChange"
        >
          <option
            v-for="rhythm in rhythms"
            :key="rhythm.type"
            :value="rhythm.type"
          >
            {{ rhythmLabel(rhythm.type) }}
          </option>
        </select>
      </div>
    </div>

    <p
      v-if="store.error || rhythmError"
      role="alert"
      class="mb-4 rounded-xl border border-[#ef4444] bg-[#ef4444]/10 px-4 py-3 text-sm text-[#fca5a5]"
    >
      {{ store.error || rhythmError }}
    </p>

    <div
      v-if="activeErrorMessage"
      role="alert"
      data-testid="parameter-range-alert"
      class="mb-4 flex items-center gap-3.5 rounded-xl border-2 border-[#ef4444] bg-[#fee2e2] px-4 py-3 text-[#b91c1c] shadow-md"
    >
      <span
        class="flex h-7 w-7 shrink-0 items-center justify-center rounded-full bg-[#ef4444] text-sm font-extrabold text-white"
        aria-hidden="true"
      >
        !
      </span>
      <p class="!m-0 text-sm font-medium leading-snug text-[#b91c1c]">
        {{ activeErrorMessage }}
      </p>
    </div>

    <div class="grid flex-1 grid-cols-1 gap-3 sm:grid-cols-2">
      <HeartRateControlCard
        :room-code="roomCode"
        :model-value="props.parameters.heartRate"
        :min="activeRhythm?.min"
        :max="activeRhythm?.max"
        :horizontal="expanded"
        :out-of-range="outOfRangeKey === 'heartRate'"
        @update:model-value="updateParam('heartRate', $event)"
        @out-of-range="handleOutOfRange('heartRate')"
      />

      <Spo2ControlCard
        :room-code="roomCode"
        :model-value="props.parameters.spo2"
        :horizontal="expanded"
        :out-of-range="outOfRangeKey === 'spo2'"
        @update:model-value="updateParam('spo2', $event)"
        @out-of-range="handleOutOfRange('spo2')"
      />

      <BloodPressureControlCard
        :room-code="roomCode"
        :systolic="props.parameters.sysIbp"
        :diastolic="props.parameters.diasIbp"
        :horizontal="expanded"
        :out-of-range="outOfRangeKey === 'sysIbp'"
        @update:systolic="updateParam('sysIbp', $event)"
        @update:diastolic="updateParam('diasIbp', $event)"
        @out-of-range="handleOutOfRange('sysIbp')"
      />

      <CapnoRespControlCard
        :room-code="roomCode"
        :etco2="parameters.etco2"
        :resp-rate="parameters.respRate"
        :horizontal="expanded"
        :out-of-range-mode="capnoOutOfRangeMode"
        @update:etco2="updateParam('etco2', $event)"
        @update:resp-rate="updateParam('respRate', $event)"
        @out-of-range="handleOutOfRange($event)"
      />

      <div class="col-span-full w-full">
        <TemperatureControlComponent
          :model-value="props.parameters.temperature"
          :room-code="roomCode"
          horizontal
          :out-of-range="outOfRangeKey === 'temperature'"
          @update:model-value="updateParam('temperature', $event)"
          @out-of-range="handleOutOfRange('temperature')"
        />
      </div>
    </div>
  </section>
</template>
