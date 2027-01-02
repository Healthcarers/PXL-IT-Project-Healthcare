<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from "vue";
import type { TwelveLeadEcgCapture } from "../../room/services/roomSimulationService.ts";
import TwelveLeadEcgCanvas from "./TwelveLeadEcgCanvas.vue";

const props = withDefaults(
  defineProps<{
    roomCode?: string;
    capture?: TwelveLeadEcgCapture | null;
    infoMessage?: string | null;
    errorMessage?: string | null;
    acquiring?: boolean;
    fetching?: boolean;
    remainingSec?: number;
  }>(),
  {
    capture: null,
    infoMessage: null,
    errorMessage: null,
    acquiring: false,
    fetching: false,
    remainingSec: 10,
  },
);

const emit = defineEmits<{
  close: [];
  recapture: [];
}>();

const canvasCompRef = ref<InstanceType<typeof TwelveLeadEcgCanvas> | null>(null);

const formattedTime = computed(() => {
  if (!props.capture?.capturedAt) return "";
  const date = new Date(props.capture.capturedAt);
  if (Number.isNaN(date.getTime())) return props.capture.capturedAt;
  return date.toLocaleTimeString("nl-BE", {
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
  });
});

const roundedHeartRate = computed(() =>
  props.capture ? Math.round(props.capture.heartRate) : null,
);

const recaptureButtonLabel = computed(() => {
  if (props.acquiring) return `Opnemen (${props.remainingSec} s)`;
  if (props.fetching) return "Verwerken...";
  return "Nieuwe opname";
});

function downloadPng() {
  const dataUrl = canvasCompRef.value?.toPngDataUrl();
  if (!dataUrl) return;
  const link = document.createElement("a");
  const code = props.roomCode?.trim().toUpperCase() || "ECG";
  link.download = `12-lead-ecg-${code}.png`;
  link.href = dataUrl;
  link.click();
}

function handleKeydown(event: KeyboardEvent) {
  if (event.key === "Escape") {
    emit("close");
  }
}

onMounted(() => {
  window.addEventListener("keydown", handleKeydown);
});

onUnmounted(() => {
  window.removeEventListener("keydown", handleKeydown);
});
</script>

<template>
  <div
    role="dialog"
    aria-modal="true"
    aria-labelledby="twelve-lead-modal-title"
    data-testid="twelve-lead-modal"
    class="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-3 sm:p-5"
    @click.self="emit('close')"
  >
    <div
      class="flex max-h-[94vh] w-full max-w-[1380px] flex-col overflow-hidden rounded-2xl border border-[#2a2a32] bg-[#0e0e11] text-white shadow-2xl"
    >
      <header
        class="flex items-start justify-between gap-3 border-b border-[#222228] px-4 py-3 sm:px-5"
      >
        <div class="flex min-w-0 flex-1 flex-wrap items-center justify-between gap-x-4 gap-y-2">
          <div class="flex flex-wrap items-center gap-x-4 gap-y-1">
            <h2 id="twelve-lead-modal-title" class="!m-0 text-base font-bold text-white">
              12-lead ECG
            </h2>
            <div
              v-if="capture"
              data-testid="twelve-lead-meta"
              class="flex flex-wrap items-center gap-3 text-xs text-[#a1a1aa]"
            >
              <span v-if="roomCode">Room {{ roomCode.toUpperCase() }}</span>
              <span>HF: <strong class="text-white">{{ roundedHeartRate }} bpm</strong></span>
              <span>25 mm/s &bull; 10 mm/mV</span>
              <span v-if="formattedTime">Opname: {{ formattedTime }}</span>
            </div>
          </div>

          <div class="flex items-center gap-2">
            <button
              type="button"
              data-testid="twelve-lead-recapture"
              :disabled="acquiring || fetching"
              class="cursor-pointer rounded-lg border border-[#3a3a44] bg-[#141418] px-3 py-1.5 text-xs font-semibold tabular-nums text-white transition hover:border-white/50 hover:bg-[#1e1e24] disabled:cursor-not-allowed disabled:opacity-60"
              @click="emit('recapture')"
            >
              {{ recaptureButtonLabel }}
            </button>

            <button
              v-if="capture"
              type="button"
              data-testid="twelve-lead-download"
              class="cursor-pointer rounded-lg border border-[#3a3a44] bg-[#141418] px-3 py-1.5 text-xs font-semibold text-white transition hover:border-white/50 hover:bg-[#1e1e24]"
              @click="downloadPng"
            >
              Download PNG
            </button>
          </div>
        </div>

        <button
          type="button"
          data-testid="twelve-lead-close"
          aria-label="Sluiten"
          class="flex size-8 shrink-0 cursor-pointer items-center justify-center rounded-lg text-[#a1a1aa] transition hover:bg-[#27272f] hover:text-white"
          @click="emit('close')"
        >
          <svg
            aria-hidden="true"
            viewBox="0 0 20 20"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            class="size-4"
          >
            <path d="M5 5l10 10M15 5L5 15" />
          </svg>
        </button>
      </header>

      <div class="flex-1 overflow-y-auto p-4 sm:p-5">
        <p
          v-if="errorMessage"
          role="alert"
          data-testid="twelve-lead-error"
          class="mb-4 rounded-xl border border-[#ef4444] bg-[#ef4444]/10 px-4 py-3 text-sm text-[#fca5a5]"
        >
          {{ errorMessage }}
        </p>

        <p
          v-else-if="infoMessage"
          role="status"
          data-testid="twelve-lead-info"
          class="mb-4 rounded-xl border border-[#3a3a44] bg-[#141418] px-4 py-3 text-sm text-[#d4d4d8]"
        >
          {{ infoMessage }}
        </p>

        <TwelveLeadEcgCanvas
          v-if="capture"
          ref="canvasCompRef"
          :capture="capture"
        />
      </div>
    </div>
  </div>
</template>
