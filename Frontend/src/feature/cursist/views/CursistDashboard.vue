<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from "vue";
import { connected } from "../../../websocket/stompClient.ts";
import { resetChannelActive } from "../../../websocket/useChannelActive.ts";
import PatientMonitorGrid from "../../waveform/components/PatientMonitorGrid.vue";
import TwelveLeadEcgModal from "../../waveform/components/TwelveLeadEcgModal.vue";
import DefibrillatorPanel from "../../defibrillator/components/DefibrillatorPanel.vue";
import { useMonitorRoom } from "../../room/composable/useMonitorRoom.ts";
import { useDefibStore } from "../../defibrillator/stores/defibStore.ts";
import { useRoomStore } from "../../room/stores/roomStore.ts";
import {
  ECG_ACQUISITION_DURATION_MS,
  roomSimulationService,
  type TwelveLeadEcgCapture,
} from "../../room/services/roomSimulationService.ts";

const props = defineProps<{
  roomCode?: string;
}>();

const defibStore = useDefibStore();
const roomStore = useRoomStore();
const monitorRoom = useMonitorRoom();
const showDefibrillator = ref(false);
const showTwelveLead = ref(false);
const acquiringTwelveLead = ref(false);
const fetchingTwelveLead = ref(false);
const acquisitionRemainingSec = ref(
  Math.ceil(ECG_ACQUISITION_DURATION_MS / 1000),
);
const twelveLeadCapture = ref<TwelveLeadEcgCapture | null>(null);
const twelveLeadInfo = ref<string | null>(null);
const twelveLeadError = ref<string | null>(null);

let acquisitionInterval: ReturnType<typeof setInterval> | null = null;
let acquisitionTimeout: ReturnType<typeof setTimeout> | null = null;
let acquisitionVersion = 0;

const effectiveRoomCode = computed(
  () =>
    props.roomCode?.trim() ||
    monitorRoom.value ||
    roomStore.currentRoom?.code ||
    undefined,
);

const recordButtonLabel = computed(() => {
  if (acquiringTwelveLead.value) {
    return `Opnemen (${acquisitionRemainingSec.value} s)`;
  }
  if (fetchingTwelveLead.value) {
    return "Verwerken...";
  }
  return "12-lead opnemen";
});

function clearAcquisitionTimers() {
  if (acquisitionInterval !== null) {
    clearInterval(acquisitionInterval);
    acquisitionInterval = null;
  }
  if (acquisitionTimeout !== null) {
    clearTimeout(acquisitionTimeout);
    acquisitionTimeout = null;
  }
}

function resetTwelveLeadState() {
  acquisitionVersion++;
  clearAcquisitionTimers();
  acquiringTwelveLead.value = false;
  fetchingTwelveLead.value = false;
  twelveLeadCapture.value = null;
  twelveLeadInfo.value = null;
  twelveLeadError.value = null;
  showTwelveLead.value = false;
}

async function finishTwelveLeadCapture(code: string, version: number) {
  clearAcquisitionTimers();
  acquiringTwelveLead.value = false;
  fetchingTwelveLead.value = true;
  try {
    const result = await roomSimulationService.captureTwelveLeadEcg(code);
    if (version !== acquisitionVersion) return;
    if (!result) {
      twelveLeadInfo.value =
        "De simulatie is nog niet gestart. Zodra het scenario loopt kun je een 12-lead ECG opnemen.";
      twelveLeadError.value = null;
    } else {
      twelveLeadCapture.value = result;
      twelveLeadInfo.value = null;
      twelveLeadError.value = null;
    }
    showTwelveLead.value = true;
  } catch {
    if (version !== acquisitionVersion) return;
    twelveLeadInfo.value = null;
    twelveLeadError.value =
      "Kon het 12-lead ECG niet opnemen. Probeer het opnieuw.";
    showTwelveLead.value = true;
  } finally {
    if (version === acquisitionVersion) {
      fetchingTwelveLead.value = false;
    }
  }
}

async function startTwelveLeadCapture() {
  if (acquiringTwelveLead.value || fetchingTwelveLead.value) return;

  twelveLeadInfo.value = null;
  twelveLeadError.value = null;

  const code = effectiveRoomCode.value;
  if (!code) {
    twelveLeadError.value =
      "Geen actieve room gevonden voor een 12-lead ECG.";
    showTwelveLead.value = true;
    return;
  }

  const version = ++acquisitionVersion;
  try {
    const active = await roomSimulationService.isSimulationActive(code);
    if (version !== acquisitionVersion) return;
    if (!active) {
      twelveLeadInfo.value =
        "De simulatie is nog niet gestart. Zodra het scenario loopt kun je een 12-lead ECG opnemen.";
      showTwelveLead.value = true;
      return;
    }
  } catch {
    if (version !== acquisitionVersion) return;
    twelveLeadError.value =
      "Kon het 12-lead ECG niet opnemen. Probeer het opnieuw.";
    showTwelveLead.value = true;
    return;
  }

  acquiringTwelveLead.value = true;
  acquisitionRemainingSec.value = Math.ceil(
    ECG_ACQUISITION_DURATION_MS / 1000,
  );
  const startedAt = Date.now();

  acquisitionInterval = setInterval(() => {
    const remaining = Math.max(
      0,
      ECG_ACQUISITION_DURATION_MS - (Date.now() - startedAt),
    );
    acquisitionRemainingSec.value = Math.max(1, Math.ceil(remaining / 1000));
  }, 200);

  acquisitionTimeout = setTimeout(() => {
    void finishTwelveLeadCapture(code, version);
  }, ECG_ACQUISITION_DURATION_MS);
}

watch(
  effectiveRoomCode,
  () => {
    resetChannelActive();
    resetTwelveLeadState();
  },
  { immediate: true },
);

function toggleDefibrillator(): void {
  showDefibrillator.value = !showDefibrillator.value;
}

onUnmounted(() => {
  defibStore.cancelCharge();
  acquisitionVersion++;
  clearAcquisitionTimers();
});
</script>

<template>
  <div
    class="flex h-full min-h-0 flex-1 flex-col overflow-hidden box-border bg-[#050506] text-white"
  >
    <div
      class="flex h-11 shrink-0 items-center justify-between gap-4 border-b border-[#1a1a1d] px-5"
    >
      <div class="flex items-center gap-2 text-xs text-[#8b8b94]">
        <span
          class="size-2.5 rounded-full"
          :class="connected ? 'bg-green-500' : 'bg-[#555]'"
          :title="connected ? 'Connected' : 'Disconnected'"
        />
        <span>{{ connected ? "Live verbonden" : "Niet verbonden" }}</span>
      </div>

      <div class="flex items-center gap-2">
        <button
          type="button"
          data-testid="capture-12-lead"
          :disabled="acquiringTwelveLead || fetchingTwelveLead"
          class="cursor-pointer rounded-lg border border-[#383842] bg-[#141418] px-3.5 py-1.5 text-xs font-semibold tabular-nums text-white transition-colors hover:border-white/50 hover:bg-[#1e1e24] disabled:cursor-not-allowed disabled:opacity-60"
          @click="startTwelveLeadCapture"
        >
          {{ recordButtonLabel }}
        </button>

        <button
          type="button"
          data-testid="view-12-lead"
          :disabled="!twelveLeadCapture"
          class="cursor-pointer rounded-lg border border-[#383842] bg-[#141418] px-3.5 py-1.5 text-xs font-semibold text-white transition-colors hover:border-white/50 hover:bg-[#1e1e24] disabled:cursor-not-allowed disabled:opacity-45"
          @click="showTwelveLead = true"
        >
          Bekijk 12-lead
        </button>

        <button
          type="button"
          data-testid="toggle-defibrillator"
          :aria-pressed="showDefibrillator"
          class="cursor-pointer rounded-lg px-3.5 py-1.5 text-xs font-semibold transition-colors"
          :class="
            showDefibrillator
              ? 'border border-[#383842] bg-[#141418] text-white hover:bg-[#1e1e24]'
              : 'bg-[#ef4444] text-white hover:bg-[#dc2626]'
          "
          @click="toggleDefibrillator"
        >
          {{ showDefibrillator ? "Terug naar monitor" : "Defibrillator" }}
        </button>
      </div>
    </div>

    <PatientMonitorGrid :show-defibrillator="showDefibrillator">
      <template #defibrillator>
        <DefibrillatorPanel :room-code="effectiveRoomCode" />
      </template>
    </PatientMonitorGrid>

    <TwelveLeadEcgModal
      v-if="showTwelveLead"
      :room-code="effectiveRoomCode"
      :capture="twelveLeadCapture"
      :info-message="twelveLeadInfo"
      :error-message="twelveLeadError"
      :acquiring="acquiringTwelveLead"
      :fetching="fetchingTwelveLead"
      :remaining-sec="acquisitionRemainingSec"
      @recapture="startTwelveLeadCapture"
      @close="showTwelveLead = false"
    />
  </div>
</template>
