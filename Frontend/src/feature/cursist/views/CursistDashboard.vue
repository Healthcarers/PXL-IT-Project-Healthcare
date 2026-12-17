<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from "vue";
import { storeToRefs } from "pinia";
import { connected, subscribeTopic } from "../../../websocket/stompClient.ts";
import PatientMonitorGrid from "../../waveform/components/PatientMonitorGrid.vue";
import DefibrillatorPanel from "../../defibrillator/components/DefibrillatorPanel.vue";
import {
  monitorTopic,
  useMonitorRoom,
} from "../../room/composable/useMonitorRoom.ts";
import { useDefibStore } from "../../defibrillator/stores/defibStore.ts";
import {
  defibrillatorService,
  type PacingStatusResponse,
} from "../../defibrillator/services/defibrillatorService.ts";
import { useRoomStore } from "../../room/stores/roomStore.ts";

const props = defineProps<{
  roomCode?: string;
}>();

const defibStore = useDefibStore();
const { pacingActive, pacingRatePpm, pacingCurrentMa, pacingCapturing } =
  storeToRefs(defibStore);
const roomStore = useRoomStore();
const monitorRoom = useMonitorRoom();
const showDefibrillator = ref(false);
const effectiveRoomCode = computed(
  () =>
    props.roomCode?.trim() ||
    monitorRoom.value ||
    roomStore.currentRoom?.code ||
    undefined,
);

function toggleDefibrillator(): void {
  showDefibrillator.value = !showDefibrillator.value;
}

watch(
  [effectiveRoomCode, connected],
  ([code, isConnected], _, onCleanup) => {
    const normalizedCode = code?.toUpperCase();
    const unsubscribe = subscribeTopic<
      PacingStatusResponse | { available: false }
    >(monitorTopic(normalizedCode, "pacing"), (msg) => {
      defibStore.syncPacingFromServer("available" in msg ? null : msg);
    });

    let active = true;
    if (isConnected && normalizedCode) {
      void defibrillatorService
        .getRoomPacing(normalizedCode)
        .then((status) => {
          if (active) {
            defibStore.syncPacingFromServer(status);
          }
        })
        .catch(() => {
          // Negeer initiële fouten als simulatie nog niet gestart is
        });
    }

    onCleanup(() => {
      active = false;
      unsubscribe();
    });
  },
  { immediate: true },
);

onUnmounted(() => {
  defibStore.cancelCharge();
  defibStore.resetPacingLocal();
});
</script>

<template>
  <div
    class="flex h-full min-h-0 flex-1 flex-col overflow-hidden box-border bg-[#050506] text-white"
  >
    <div
      class="flex h-11 shrink-0 items-center justify-between gap-4 border-b border-[#1a1a1d] px-5"
    >
      <div class="flex items-center gap-3 text-xs text-[#8b8b94]">
        <div class="flex items-center gap-2">
          <span
            class="size-2.5 rounded-full"
            :class="connected ? 'bg-green-500' : 'bg-[#555]'"
            :title="connected ? 'Connected' : 'Disconnected'"
          />
          <span>{{ connected ? "Live verbonden" : "Niet verbonden" }}</span>
        </div>

        <span
          v-if="pacingActive"
          data-testid="pacing-active-badge"
          class="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-[11px] font-semibold"
          :class="
            pacingCapturing
              ? 'border-[#22c55e]/40 bg-[#22c55e]/15 text-[#22c55e]'
              : 'border-[#facc15]/40 bg-[#facc15]/15 text-[#facc15]'
          "
        >
          <span
            class="size-1.5 rounded-full"
            :class="pacingCapturing ? 'bg-[#22c55e]' : 'bg-[#facc15]'"
          />
          Pacing: {{ pacingRatePpm }} ppm · {{ pacingCurrentMa }} mA
        </span>
      </div>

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

    <PatientMonitorGrid :show-defibrillator="showDefibrillator">
      <template #defibrillator>
        <DefibrillatorPanel :room-code="effectiveRoomCode" />
      </template>
    </PatientMonitorGrid>
  </div>
</template>
