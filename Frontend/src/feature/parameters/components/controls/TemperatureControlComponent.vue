<script setup lang="ts">
import { computed } from "vue";
import { PARAMETER_BOUNDS } from "../../../lector/type/lector.ts";
import { useParameterStore } from "../../stores/ParameterStore.ts";

const store = useParameterStore();
const props = withDefaults(
  defineProps<{
    modelValue: number;
    roomCode: string;
    horizontal?: boolean;
    outOfRange?: boolean;
  }>(),
  {
    horizontal: false,
    outOfRange: false,
  },
);

const emit = defineEmits<{
  "update:modelValue": [value: number];
  "out-of-range": [];
}>();

const bounds = PARAMETER_BOUNDS.temperature;

const isOutOfRange = computed(
  () =>
    props.outOfRange ||
    props.modelValue < bounds.min ||
    props.modelValue > bounds.max,
);

const displayValue = computed(() =>
  props.modelValue.toLocaleString("nl-BE", {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  }),
);

async function handleChange(temperature: number) {
  await store.changeParameters("temperature", temperature, props.roomCode);
}

function stepBy(delta: number) {
  const next = Math.round((props.modelValue + delta) * 10) / 10;
  if (next < bounds.min || next > bounds.max) {
    emit("out-of-range");
    return;
  }
  emit("update:modelValue", next);
  handleChange(next);
}
</script>

<template>
  <article
    aria-label="Temperatuur"
    class="rounded-2xl border bg-[#141418] transition-colors"
    :class="[
      horizontal ? 'flex min-h-[72px] items-center p-2 sm:px-3' : 'p-2 sm:p-3',
      isOutOfRange ? 'border-[#ef4444]' : 'border-[#25252d]',
    ]"
  >
    <div
      v-if="horizontal"
      class="flex w-full min-w-0 items-center justify-between gap-3"
    >
      <div class="flex min-w-0 flex-col">
        <div class="flex items-baseline gap-1.5">
          <span class="text-sm font-bold text-white">Temperatuur</span>
          <span class="text-xs text-[#8e8e99]">{{ bounds.unit }}</span>
        </div>
        <span class="text-xs text-[#8e8e99]">{{ bounds.rangeLabel }}</span>
      </div>

      <div class="flex shrink-0 items-center gap-2">
        <span
          data-testid="temperature-value"
          class="text-3xl font-extrabold leading-none tabular-nums text-[#ff9a3c] sm:text-4xl"
        >
          {{ displayValue }}
        </span>
        <button
          type="button"
          aria-label="Temperatuur verlagen"
          class="flex h-10 w-10 items-center justify-center rounded-xl border border-[#3a3a44] bg-[#1a1a20] text-lg font-medium text-white transition hover:border-white/60 hover:bg-[#23232c]"
          @click="stepBy(-bounds.step)"
        >
          −
        </button>
        <button
          type="button"
          aria-label="Temperatuur verhogen"
          class="flex h-10 w-10 items-center justify-center rounded-xl border border-[#3a3a44] bg-[#1a1a20] text-lg font-medium text-white transition hover:border-white/60 hover:bg-[#23232c]"
          @click="stepBy(bounds.step)"
        >
          +
        </button>
      </div>
    </div>

    <div v-else class="flex h-full flex-col items-center gap-3">
      <div
        class="flex min-w-0 w-full flex-1 flex-col items-center justify-center text-center"
      >
        <div class="flex items-baseline justify-center gap-1.5">
          <span class="text-sm font-bold text-white">Temperatuur</span>
          <span class="text-xs text-[#8e8e99]">{{ bounds.unit }}</span>
        </div>

        <div class="mt-0.5 flex flex-col items-center gap-1">
          <span
            data-testid="temperature-value"
            class="text-3xl font-extrabold leading-none tabular-nums text-[#ff9a3c] sm:text-4xl"
          >
            {{ displayValue }}
          </span>

          <div class="flex items-center gap-2">
            <button
              type="button"
              aria-label="Temperatuur verlagen"
              class="flex h-10 w-10 items-center justify-center rounded-xl border border-[#3a3a44] bg-[#1a1a20] text-lg font-medium text-white transition hover:border-white/60 hover:bg-[#23232c]"
              @click="stepBy(-bounds.step)"
            >
              −
            </button>
            <button
              type="button"
              aria-label="Temperatuur verhogen"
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
