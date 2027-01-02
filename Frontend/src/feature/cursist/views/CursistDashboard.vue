<script setup lang="ts">
import { computed, onUnmounted, ref, watch } from "vue";
import { connected } from "../../../websocket/stompClient.ts";
import { subscribeTopic } from "../../../websocket/stompClient.ts";
import { monitorTopic } from "../../room/composable/useMonitorRoom.ts";
import {
  createDefaultMonitorSettings,
  type MonitorSettings,
} from "../../room/types/room.ts";
import { resetChannelActive } from "../../../websocket/useChannelActive.ts";
import PatientMonitorGrid from "../../waveform/components/PatientMonitorGrid.vue";
import DefibrillatorPanel from "../../defibrillator/components/DefibrillatorPanel.vue";
import { useMonitorRoom } from "../../room/composable/useMonitorRoom.ts";
import { useDefibStore } from "../../defibrillator/stores/defibStore.ts";
import { useRoomStore } from "../../room/stores/roomStore.ts";
import { useMonitorSettingsStore } from "../../lector/stores/monitorSettingsStore.ts";

const props = defineProps<{
  roomCode?: string;
}>();

const defibStore = useDefibStore();
const roomStore = useRoomStore();
const monitorRoom = useMonitorRoom();
const monitorSettingsStore = useMonitorSettingsStore();
const showDefibrillator = ref(false);
let unsubscribeSettings: (() => void) | undefined;
let settingsSyncRevision = 0;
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

async function syncMonitorSettings(code: string | undefined): Promise<void> {
  const revision = ++settingsSyncRevision;
  unsubscribeSettings?.();
  unsubscribeSettings = undefined;
  if (!code) {
    monitorSettingsStore.settings = createDefaultMonitorSettings();
    monitorSettingsStore.error = null;
    return;
  }

  let latestRealtimeSettings: MonitorSettings | undefined;
  unsubscribeSettings = subscribeTopic<MonitorSettings>(
    monitorTopic(code, "monitor-settings-changed"),
    (settings) => {
      if (revision !== settingsSyncRevision) return;
      latestRealtimeSettings = settings;
      monitorSettingsStore.settings = settings;
      monitorSettingsStore.error = null;
    },
  );

  try {
    await monitorSettingsStore.loadSettings(code);
  } catch {
    // De standaardmonitor blijft staan wanneer instellingen niet beschikbaar zijn.
  }

  if (revision !== settingsSyncRevision) return;
  if (latestRealtimeSettings) {
    monitorSettingsStore.settings = latestRealtimeSettings;
    monitorSettingsStore.error = null;
  }
}

watch(effectiveRoomCode, (code) => void syncMonitorSettings(code), {
  immediate: true,
});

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
        v-if="!monitorSettingsStore.settings.showControlsPanel"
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

    <p
      v-if="monitorSettingsStore.error"
      role="status"
      class="shrink-0 border-b border-[#ae9a64]/40 bg-[#141418] px-5 py-2 text-xs text-[#e4e4e7]"
    >
      Monitorinstellingen niet opgehaald; de standaardweergave wordt getoond.
    </p>

    <PatientMonitorGrid
      :settings="monitorSettingsStore.settings"
      :show-defibrillator="
        showDefibrillator && !monitorSettingsStore.settings.showControlsPanel
      "
    >
      <template #defibrillator>
        <DefibrillatorPanel :room-code="effectiveRoomCode" />
      </template>
    </PatientMonitorGrid>
  </div>
</template>
