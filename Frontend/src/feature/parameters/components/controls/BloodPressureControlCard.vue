<script setup lang="ts">
import { computed, ref } from "vue";
import { PARAMETER_BOUNDS } from "../../../lector/type/lector.ts";
import RotaryDialGauge from "../RotaryDialGauge.vue";
import { useParameterStore } from "../../stores/ParameterStore.ts";

const store = useParameterStore();
const props = withDefaults(
  defineProps<{
    systolic: number;
    diastolic: number;
    roomCode: string;
    horizontal?: boolean;
    outOfRange?: boolean;
  }>(),
  { horizontal: false, outOfRange: false },
);
const emit = defineEmits<{
  "update:systolic": [value: number];
  "update:diastolic": [value: number];
  "out-of-range": [];
}>();

const bounds = PARAMETER_BOUNDS.sysIbp;
const activeTarget = ref<"systolic" | "diastolic">("systolic");
const activeValue = computed(() =>
  activeTarget.value === "systolic" ? props.systolic : props.diastolic,
);
const isOutOfRange = computed(
  () =>
    props.outOfRange ||
    props.systolic < bounds.min ||
    props.systolic > bounds.max ||
    props.diastolic < bounds.min ||
    props.diastolic > bounds.max,
);

function updateActiveValue(value: number) {
  if (activeTarget.value === "systolic") emit("update:systolic", value);
  else emit("update:diastolic", value);
}

async function handleChange(value: number) {
  const key = activeTarget.value === "systolic" ? "sysIbp" : "diasIbp";
  await store.changeParameters(key, value, props.roomCode);
}

function stepBy(delta: number) {
  const next = activeValue.value + delta;
  if (next < bounds.min || next > bounds.max) {
    emit("out-of-range");
    return;
  }
  updateActiveValue(next);
  handleChange(next);
}
</script>

<template>
  <article
    aria-label="Bloeddruk"
    class="w-full min-w-0 rounded-2xl border bg-[#141418] p-2 transition-colors sm:p-3"
    :class="isOutOfRange ? 'border-[#ef4444]' : 'border-[#25252d]'"
  >
    <div class="flex h-full min-w-0 flex-col justify-between gap-1">
      <div class="flex justify-center">
        <RotaryDialGauge
          :model-value="activeValue"
          :min="bounds.min"
          :max="bounds.max"
          :step="bounds.step"
          color="#ef4444"
          :size="horizontal ? 'lg' : 'sm'"
          :label="
            activeTarget === 'systolic'
              ? 'Systolische bloeddruk regelaar'
              : 'Diastolische bloeddruk regelaar'
          "
          @update:model-value="updateActiveValue"
          @release="handleChange"
        />
      </div>
      <div
        class="flex min-w-0 w-full flex-1 flex-col items-center justify-center text-center"
      >
        <div class="flex items-baseline justify-center gap-1.5">
          <span class="text-sm font-bold text-[#ef4444]">Bloeddruk</span>
          <span class="text-xs text-[#8e8e99]">{{ bounds.unit }}</span>
        </div>
        <div class="mt-0.5 flex min-w-0 flex-col items-center gap-1">
          <div
            data-testid="blood-pressure-value"
            class="flex min-w-0 items-center text-3xl font-extrabold leading-none tabular-nums sm:text-4xl"
          >
            <button
              type="button"
              aria-label="Systolische bloeddruk selecteren"
              :aria-pressed="activeTarget === 'systolic'"
              class="cursor-pointer rounded px-0.5 text-[#ef4444] hover:bg-white/5 focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#ef4444]"
              :class="
                activeTarget === 'systolic' ? 'border-2 border-[#ef4444]' : ''
              "
              @click="activeTarget = 'systolic'"
            >
              {{ systolic }}
            </button>
            <span class="px-1 text-[#8e8e99]">/</span>
            <button
              type="button"
              aria-label="Diastolische bloeddruk selecteren"
              :aria-pressed="activeTarget === 'diastolic'"
              class="cursor-pointer rounded px-0.5 text-[#ef4444] hover:bg-white/5 focus-visible:outline focus-visible:outline-2 focus-visible:outline-[#ef4444]"
              :class="
                activeTarget === 'diastolic' ? 'border-2 border-[#ef4444]' : ''
              "
              @click="activeTarget = 'diastolic'"
            >
              {{ diastolic }}
            </button>
          </div>
          <div class="flex shrink-0 items-center gap-2">
            <button
              type="button"
              :aria-label="`${activeTarget === 'systolic' ? 'Systolische' : 'Diastolische'} bloeddruk verlagen`"
              class="flex h-10 w-10 items-center justify-center rounded-xl border border-[#3a3a44] bg-[#1a1a20] text-lg font-medium text-white transition hover:border-white/60 hover:bg-[#23232c]"
              @click="stepBy(-bounds.step)"
            >
              −
            </button>
            <button
              type="button"
              :aria-label="`${activeTarget === 'systolic' ? 'Systolische' : 'Diastolische'} bloeddruk verhogen`"
              class="flex h-10 w-10 items-center justify-center rounded-xl border border-[#3a3a44] bg-[#1a1a20] text-lg font-medium text-white transition hover:border-white/60 hover:bg-[#23232c]"
              @click="stepBy(bounds.step)"
            >
              +
            </button>
          </div>
        </div>
      </div>
    </div>
  </article>
</template>
