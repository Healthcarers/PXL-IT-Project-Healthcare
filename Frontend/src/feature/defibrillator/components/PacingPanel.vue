<script setup lang="ts">
import { computed } from "vue";
import { storeToRefs } from "pinia";
import {
  MAX_PACING_CURRENT,
  MAX_PACING_RATE,
  MIN_PACING_CURRENT,
  MIN_PACING_RATE,
  PACING_CAPTURE_THRESHOLD_MA,
  PACING_CURRENT_STEP,
  PACING_RATE_STEP,
  useDefibStore,
} from "../stores/defibStore.ts";

const props = defineProps<{
  roomCode?: string;
}>();

const defibStore = useDefibStore();
const {
  pacingActive,
  pacingRatePpm,
  pacingCurrentMa,
  pacingCapturing,
  isUpdatingPacing,
  pacingError,
  canDecreasePacingRate,
  canIncreasePacingRate,
  canDecreasePacingCurrent,
  canIncreasePacingCurrent,
} = storeToRefs(defibStore);

const pacingStatusText = computed(() => {
  if (!pacingActive.value) {
    return "Status: pacing uit";
  }
  if (pacingCurrentMa.value === 0) {
    return "Status: pacing aan (0 mA — verhoog stroomsterkte)";
  }
  if (pacingCapturing.value) {
    return `Status: actief met capture (${pacingRatePpm.value} ppm · ${pacingCurrentMa.value} mA)`;
  }
  if (pacingCurrentMa.value >= PACING_CAPTURE_THRESHOLD_MA) {
    return `Status: stand-by (eigen hartritme ≥ ${pacingRatePpm.value} ppm)`;
  }
  return `Status: actief zonder capture (${pacingCurrentMa.value} mA — verhoog stroomsterkte)`;
});

const pacingStatusClass = computed(() => {
  if (!pacingActive.value) {
    return "text-[#d4d4d8]";
  }
  if (pacingCapturing.value) {
    return "text-[#22c55e]";
  }
  if (pacingCurrentMa.value >= PACING_CAPTURE_THRESHOLD_MA) {
    return "text-[#38bdf8]";
  }
  return "text-[#facc15]";
});

function handleRateSliderInput(event: Event) {
  const target = event.target as HTMLInputElement;
  void defibStore.setPacingRate(Number(target.value), props.roomCode);
}

function handleCurrentSliderInput(event: Event) {
  const target = event.target as HTMLInputElement;
  void defibStore.setPacingCurrent(Number(target.value), props.roomCode);
}
</script>

<template>
  <div class="flex min-h-0 flex-1 flex-col justify-between gap-4">
    <div class="grid min-h-0 flex-1 grid-cols-1 items-center gap-4 py-1 sm:grid-cols-2">
      <!-- Frequentie (ppm) -->
      <div
        class="flex flex-col gap-3 rounded-xl border border-[#232327] bg-[#16161a] p-4"
      >
        <div class="flex items-baseline justify-between gap-2">
          <span class="text-xs font-semibold uppercase tracking-wider text-[#a1a1aa]">
            Frequentie
          </span>
          <span class="text-[11px] text-[#71717a]">
            {{ MIN_PACING_RATE }}–{{ MAX_PACING_RATE }} ppm
          </span>
        </div>

        <div class="flex items-baseline gap-1.5">
          <span
            data-testid="pacing-rate-value"
            class="text-3xl font-extrabold tabular-nums text-[#22c55e]"
          >
            {{ pacingRatePpm }}
          </span>
          <span class="text-sm font-bold text-[#a1a1aa]">ppm</span>
        </div>

        <input
          type="range"
          data-testid="pacing-rate-slider"
          aria-label="Pacing frequentie in ppm"
          :min="MIN_PACING_RATE"
          :max="MAX_PACING_RATE"
          :step="PACING_RATE_STEP"
          :value="pacingRatePpm"
          class="h-2 w-full cursor-pointer accent-[#22c55e]"
          @input="handleRateSliderInput"
        />

        <div class="flex items-center justify-between gap-2">
          <button
            type="button"
            data-testid="pacing-rate-decrease"
            :aria-label="`Verlaag frequentie met ${PACING_RATE_STEP} ppm`"
            :disabled="!canDecreasePacingRate"
            class="flex h-10 w-12 cursor-pointer items-center justify-center rounded-lg border border-[#2f2f37] bg-[#1f1f26] text-lg font-bold text-white transition-colors hover:bg-[#2b2b34] disabled:cursor-not-allowed disabled:opacity-40"
            @click="defibStore.decreasePacingRate(props.roomCode)"
          >
            −
          </button>
          <span class="text-xs font-medium text-[#a1a1aa]">
            ±{{ PACING_RATE_STEP }} ppm
          </span>
          <button
            type="button"
            data-testid="pacing-rate-increase"
            :aria-label="`Verhoog frequentie met ${PACING_RATE_STEP} ppm`"
            :disabled="!canIncreasePacingRate"
            class="flex h-10 w-12 cursor-pointer items-center justify-center rounded-lg border border-[#2f2f37] bg-[#1f1f26] text-lg font-bold text-white transition-colors hover:bg-[#2b2b34] disabled:cursor-not-allowed disabled:opacity-40"
            @click="defibStore.increasePacingRate(props.roomCode)"
          >
            +
          </button>
        </div>
      </div>

      <!-- Stroomsterkte (mA) -->
      <div
        class="flex flex-col gap-3 rounded-xl border border-[#232327] bg-[#16161a] p-4"
      >
        <div class="flex items-baseline justify-between gap-2">
          <span class="text-xs font-semibold uppercase tracking-wider text-[#a1a1aa]">
            Stroomsterkte
          </span>
          <span class="text-[11px] text-[#71717a]">
            {{ MIN_PACING_CURRENT }}–{{ MAX_PACING_CURRENT }} mA
          </span>
        </div>

        <div class="flex items-baseline gap-1.5">
          <span
            data-testid="pacing-current-value"
            class="text-3xl font-extrabold tabular-nums text-[#facc15]"
          >
            {{ pacingCurrentMa }}
          </span>
          <span class="text-sm font-bold text-[#a1a1aa]">mA</span>
        </div>

        <input
          type="range"
          data-testid="pacing-current-slider"
          aria-label="Pacing stroomsterkte in mA"
          :min="MIN_PACING_CURRENT"
          :max="MAX_PACING_CURRENT"
          :step="PACING_CURRENT_STEP"
          :value="pacingCurrentMa"
          class="h-2 w-full cursor-pointer accent-[#facc15]"
          @input="handleCurrentSliderInput"
        />

        <div class="flex items-center justify-between gap-2">
          <button
            type="button"
            data-testid="pacing-current-decrease"
            :aria-label="`Verlaag stroomsterkte met ${PACING_CURRENT_STEP} mA`"
            :disabled="!canDecreasePacingCurrent"
            class="flex h-10 w-12 cursor-pointer items-center justify-center rounded-lg border border-[#2f2f37] bg-[#1f1f26] text-lg font-bold text-white transition-colors hover:bg-[#2b2b34] disabled:cursor-not-allowed disabled:opacity-40"
            @click="defibStore.decreasePacingCurrent(props.roomCode)"
          >
            −
          </button>
          <span class="text-xs font-medium text-[#a1a1aa]">
            ±{{ PACING_CURRENT_STEP }} mA
          </span>
          <button
            type="button"
            data-testid="pacing-current-increase"
            :aria-label="`Verhoog stroomsterkte met ${PACING_CURRENT_STEP} mA`"
            :disabled="!canIncreasePacingCurrent"
            class="flex h-10 w-12 cursor-pointer items-center justify-center rounded-lg border border-[#2f2f37] bg-[#1f1f26] text-lg font-bold text-white transition-colors hover:bg-[#2b2b34] disabled:cursor-not-allowed disabled:opacity-40"
            @click="defibStore.increasePacingCurrent(props.roomCode)"
          >
            +
          </button>
        </div>
      </div>
    </div>

    <div class="shrink-0 space-y-3">
      <div class="space-y-1">
        <p
          data-testid="pacing-status"
          class="text-sm font-medium"
          :class="pacingStatusClass"
        >
          {{ pacingStatusText }}
        </p>

        <p
          v-if="pacingError"
          role="alert"
          data-testid="pacing-error"
          class="text-xs font-medium text-[#fca5a5]"
        >
          {{ pacingError }}
        </p>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <button
          type="button"
          data-testid="pacing-on-button"
          :disabled="pacingActive || isUpdatingPacing"
          class="min-h-12 touch-none select-none rounded-xl px-4 py-3 text-base font-extrabold tracking-wide transition-colors"
          :class="
            pacingActive
              ? 'cursor-not-allowed border border-[#22c55e]/50 bg-[#22c55e]/20 text-[#22c55e]'
              : 'cursor-pointer bg-[#22c55e] text-[#052e16] hover:bg-[#4ade80] disabled:cursor-not-allowed disabled:opacity-50'
          "
          @click="defibStore.startPacing(props.roomCode)"
        >
          {{ pacingActive ? "PACING AAN" : "PACING AANZETTEN" }}
        </button>

        <button
          type="button"
          data-testid="pacing-off-button"
          :disabled="!pacingActive || isUpdatingPacing"
          class="min-h-12 touch-none select-none rounded-xl px-4 py-3 text-base font-extrabold tracking-wide transition-colors"
          :class="
            pacingActive
              ? 'cursor-pointer bg-[#ef4444] text-white hover:bg-[#dc2626] disabled:cursor-not-allowed disabled:opacity-50'
              : 'cursor-not-allowed bg-[#27272d] text-white/45'
          "
          @click="defibStore.stopPacing(props.roomCode)"
        >
          PACING UITZETTEN
        </button>
      </div>
    </div>
  </div>
</template>
