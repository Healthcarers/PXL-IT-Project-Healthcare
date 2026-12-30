<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from "vue";
import { connected } from "../../../websocket/stompClient.ts";
import { resetChannelActive } from "../../../websocket/useChannelActive.ts";
import PatientMonitorGrid from "../../waveform/components/PatientMonitorGrid.vue";
import DefibrillatorPanel from "../../defibrillator/components/DefibrillatorPanel.vue";
import { useMonitorRoom } from "../../room/composable/useMonitorRoom.ts";
import { useDefibStore } from "../../defibrillator/stores/defibStore.ts";
import { useRoomStore } from "../../room/stores/roomStore.ts";

const props = defineProps<{
  roomCode?: string;
}>();

const defibStore = useDefibStore();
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

watch(effectiveRoomCode, resetChannelActive, { immediate: true });

function toggleDefibrillator(): void {
  showDefibrillator.value = !showDefibrillator.value;
}

onUnmounted(() => {
  defibStore.cancelCharge();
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
