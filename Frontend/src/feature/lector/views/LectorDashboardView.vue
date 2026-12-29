<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { useRouter } from "vue-router";
import CursistPreviewCard from "../component/CursistPreviewCard.vue";
import ConfirmModal from "../../../components/ConfirmModal.vue";
import LectorTopbar from "../component/LectorTopbar.vue";
import FeedbackView from "./FeedbackView.vue";
import { useRoom } from "../../room/composable/useRoom.ts";
import { useAuthStore } from "../../login/store/Authstore.ts";
import { provideMonitorRoom } from "../../room/composable/useMonitorRoom.ts";
import ScenarioPlaybackCard from "../../scenario/components/ScenarioPlaybackCard.vue";
import ParametersPanel from "../../parameters/views/ParametersPanel.vue";
import { useMonitorLayoutStore } from "../stores/monitorLayoutStore.ts";
import type { MonitorLayout } from "../../room/types/room.ts";
import {
  roomSimulationService,
  type RhythmInfo,
} from "../../room/services/roomSimulationService.ts";
import { DEFAULT_PARAMETERS, type Parameters } from "../type/lector.ts";

const PARTICIPANTS_POLL_MS = 5000;

const props = defineProps<{
  code: string;
}>();
const emit = defineEmits<{ "request-logout": [] }>();
provideMonitorRoom(() => props.code);

const router = useRouter();
const authStore = useAuthStore();

const {
  currentRoom,
  participants,
  error,
  loadRoom,
  loadParticipants,
  closeRoom,
  clearRoom,
} = useRoom();

const previewCollapsed = ref(false);
const feedbackOpen = ref(false);
const activeScenarioId = ref<string | null | undefined>(undefined);
const closeRoomModalOpen = ref(false);
const closingRoom = ref(false);
const feedbackNotice = ref("");
const parameters = ref<Parameters>({
  ...DEFAULT_PARAMETERS,
});
const availableRhythms = ref<RhythmInfo[]>([]);
const activeRhythm = ref<RhythmInfo | null>(null);
const rhythmBusy = ref(false);
const rhythmError = ref<string | null>(null);
const returningToCreate = ref(false);
const layoutStore = useMonitorLayoutStore();
const layoutChooserOpen = ref(false);
const layoutOptions: { value: MonitorLayout; label: string }[] = [
  { value: "STANDARD_4_GRAPHS", label: "Standaard (4 grafieken)" },
  { value: "THREE_GRAPHS", label: "3 grafieken en numerieke waarden" },
  {
    value: "MONITOR_WITH_CONTROLS",
    label: "4 grafieken met bedieningspaneel",
  },
];

const selectedLayoutLabel = computed(
  () =>
    layoutOptions.find((option) => option.value === layoutStore.layout)?.label ??
    "Standaard (4 grafieken)",
);

let participantsPollInterval: ReturnType<typeof setInterval> | null = null;
let pollingParticipants = false;
let returnTimer: ReturnType<typeof setTimeout> | undefined;
let dashboardVersion = 0;

function cancelPendingReturn() {
  dashboardVersion++;
  clearTimeout(returnTimer);
  returningToCreate.value = false;
  closeRoomModalOpen.value = false;
  closingRoom.value = false;
  feedbackOpen.value = false;
  feedbackNotice.value = "";
}

const displayRoomCode = computed(
  () => currentRoom.value?.code ?? props.code.toUpperCase(),
);

const lectorName = computed(() => {
  const person = authStore.person;
  if (!person) return "Lector";
  const fullName = [person.firstname, person.lastname]
    .filter(Boolean)
    .join(" ")
    .trim();
  return fullName || "Lector";
});

const cursistCount = computed(() => {
  const ownerId = currentRoom.value?.ownerId;
  if (!ownerId) return participants.value.length;
  return participants.value.filter((p) => p.userId !== ownerId).length;
});

function stopParticipantsPolling() {
  if (participantsPollInterval !== null) {
    clearInterval(participantsPollInterval);
    participantsPollInterval = null;
  }
}

async function pollParticipants() {
  if (pollingParticipants) return;
  pollingParticipants = true;
  try {
    await loadParticipants(props.code);
  } catch {
    // Error wordt weergegeven via useRoom().
  } finally {
    pollingParticipants = false;
  }
}

function startParticipantsPolling() {
  stopParticipantsPolling();
  participantsPollInterval = setInterval(() => {
    void pollParticipants();
  }, PARTICIPANTS_POLL_MS);
}

async function initializeDashboard() {
  stopParticipantsPolling();

  try {
    if (!authStore.person) {
      await authStore.isAuthenticated();
    }

    const room = await loadRoom(props.code);
    const currentUserId = authStore.person?.id ?? null;

    if (
      !currentUserId ||
      room.ownerId !== currentUserId ||
      room.status !== "STARTED"
    ) {
      await router.replace({
        name: "host-dashboard",
        params: { code: room.code ?? props.code },
      });
      return;
    }

    await loadParticipants(props.code);
    try {
      await layoutStore.loadLayout(props.code);
    } catch {
      // De layout blijft standaard wanneer het ophalen tijdelijk faalt.
    }
    void loadAvailableRhythms();
    startParticipantsPolling();
  } catch {
    // Foutmelding wordt beheerd door useRoom().
  }
}

async function loadAvailableRhythms() {
  try {
    const rhythms = await roomSimulationService.listRhythms();
    availableRhythms.value = rhythms;
    if (!activeRhythm.value && rhythms.length > 0) {
      activeRhythm.value =
        rhythms.find((r) => r.type === "SINUS") ?? rhythms[0] ?? null;
    }
  } catch {
    // Ritmelijst is optioneel als het ophalen tijdelijk faalt.
  }
}

async function handleSelectRhythm(type: string) {
  if (rhythmBusy.value || closingRoom.value || returningToCreate.value) return;
  rhythmBusy.value = true;
  rhythmError.value = null;
  try {
    const updated = await roomSimulationService.updateRhythm(props.code, type);
    if (updated.rhythm) {
      activeRhythm.value = updated.rhythm;
    }
    if (updated.vitals) {
      parameters.value = { ...parameters.value, ...updated.vitals };
    }
  } catch {
    rhythmError.value = "Het hartritme kon niet worden aangepast.";
  } finally {
    rhythmBusy.value = false;
  }
}

async function handleUpdateMonitorLayout(nextLayout: MonitorLayout) {
  if (layoutStore.loading || closingRoom.value || returningToCreate.value) return;
  try {
    await layoutStore.updateLayout(props.code, nextLayout);
    layoutChooserOpen.value = false;
  } catch {
    // De foutmelding wordt in het layoutkeuzemenu weergegeven.
  }
}

async function handleConfirmCloseRoom() {
  if (closingRoom.value || returningToCreate.value) return;
  const request = dashboardVersion;
  closingRoom.value = true;
  try {
    const closed = await closeRoom();
    if (request !== dashboardVersion || closed?.status !== "CLOSED") return;
    closeRoomModalOpen.value = false;
    stopParticipantsPolling();
    returningToCreate.value = true;
    returnTimer = setTimeout(async () => {
      clearRoom();
      try {
        const failure = await router.push({ name: "create-room" });
        if (failure && request === dashboardVersion)
          error.value = "Room aanmaken kon niet worden geopend.";
      } catch {
        if (request === dashboardVersion)
          error.value = "Room aanmaken kon niet worden geopend.";
      }
    }, 5000);
  } catch {
    if (request === dashboardVersion) closeRoomModalOpen.value = false;
  } finally {
    if (request === dashboardVersion) closingRoom.value = false;
  }
}

async function toggleFeedbackPanel() {
  if (feedbackOpen.value) {
    feedbackOpen.value = false;
    feedbackNotice.value = "";
    return;
  }

  feedbackNotice.value = "";
  try {
    const roomParticipants = await loadParticipants(props.code);
    const ownerId = currentRoom.value?.ownerId ?? authStore.person?.id;
    if (
      !roomParticipants.some((participant) => participant.userId !== ownerId)
    ) {
      feedbackNotice.value = "Er zijn geen cursisten in deze room";
      return;
    }

    feedbackOpen.value = true;
  } catch {
    if (!error.value)
      error.value = "De cursisten konden niet worden opgehaald.";
  }
}

onMounted(() => {
  void initializeDashboard();
});

watch(
  () => props.code,
  () => {
    cancelPendingReturn();
    activeScenarioId.value = undefined;
    activeRhythm.value = null;
    rhythmError.value = null;
    void initializeDashboard();
  },
);

onUnmounted(() => {
  cancelPendingReturn();
  stopParticipantsPolling();
});
</script>

<template>
  <div class="flex min-h-screen flex-col bg-[#050506] text-white">
    <LectorTopbar
      :room-code="displayRoomCode"
      :lector-name="lectorName"
      :cursist-count="cursistCount"
      :closing="closingRoom || returningToCreate"
      :feedback-open="feedbackOpen"
      @close-room="closeRoomModalOpen = true"
      @give-feedback="toggleFeedbackPanel"
      @request-logout="emit('request-logout')"
    />
    <main
      class="mx-auto flex w-full max-w-[1360px] flex-1 flex-col gap-4 px-4 py-4 sm:px-6"
    >
      <p
        v-if="returningToCreate"
        role="status"
        class="rounded-xl border border-[#ae9a64]/60 bg-[#141418] px-4 py-3 text-sm text-[#e4e4e7]"
      >
        Deze room is gesloten. Je gaat over 5 seconden terug naar Room aanmaken.
      </p>
      <p
        v-if="feedbackNotice"
        role="status"
        class="rounded-xl border border-[#ae9a64]/60 bg-[#141418] px-4 py-3 text-sm text-[#e4e4e7]"
      >
        {{ feedbackNotice }}
      </p>
      <div
        v-if="error"
        role="alert"
        class="flex items-center justify-between gap-3 rounded-xl border border-[#ef4444] bg-[#ef4444]/10 px-4 py-3 text-sm text-[#fecaca]"
      >
        <span>{{ error }}</span>
        <button
          type="button"
          class="rounded-lg border border-[#ef4444]/60 px-3 py-1 text-xs font-semibold text-white transition hover:bg-[#ef4444]/20"
          @click="initializeDashboard"
        >
          Opnieuw proberen
        </button>
      </div>

      <div
        class="grid flex-1 grid-cols-1 items-start gap-5"
        :class="
          feedbackOpen
            ? 'lg:grid-cols-[minmax(360px,0.9fr)_minmax(0,1.1fr)]'
            : previewCollapsed
              ? 'lg:grid-cols-[270px_minmax(0,1fr)]'
              : 'lg:grid-cols-[minmax(0,1fr)_minmax(0,1.05fr)]'
        "
      >
        <div class="flex flex-col gap-5">
          <div
            data-testid="preview-feedback-slot"
            class="min-h-0"
            :class="
              feedbackOpen || !previewCollapsed
                ? 'h-[clamp(380px,52vh,500px)]'
                : 'h-auto'
            "
          >
            <FeedbackView
              v-if="feedbackOpen"
              :code="code"
              embedded
              :active-scenario-id="activeScenarioId"
            />
            <CursistPreviewCard
              v-else
              :collapsed="previewCollapsed"
              :layout="layoutStore.layout"
              @toggle-collapse="previewCollapsed = !previewCollapsed"
            />
          </div>

          <ScenarioPlaybackCard
            :code="code"
            :disabled="closingRoom || returningToCreate"
            @update:vitals="parameters = { ...parameters, ...$event }"
            @update:scenario-id="activeScenarioId = $event"
            @update:rhythm="activeRhythm = $event"
          />

          <div
            class="flex min-h-[78px] items-center justify-between gap-4 rounded-xl border border-[#29292f] bg-[#111113] px-5 py-3"
          >
            <div class="flex flex-col gap-1">
              <span class="text-base leading-tight text-white/65">
                Schermweergave cursist
              </span>
              <h2 class="!m-0 text-xl font-bold leading-tight text-white">
                {{ selectedLayoutLabel }}
              </h2>
            </div>
            <button
              type="button"
              :disabled="layoutStore.loading || closingRoom || returningToCreate"
              class="min-w-[104px] rounded-lg border-2 border-white/90 px-4 py-3 text-base font-bold text-white transition hover:border-white hover:bg-white/10 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-white/60"
              @click="layoutChooserOpen = true"
            >
              Wijzigen
            </button>
          </div>
        </div>

        <ParametersPanel
          v-model:parameters="parameters"
          :room-code="code"
          :expanded="previewCollapsed"
          :rhythms="availableRhythms"
          :active-rhythm="activeRhythm"
          :rhythm-busy="rhythmBusy"
          :rhythm-error="rhythmError"
          @select-rhythm="handleSelectRhythm"
        />
      </div>
    </main>

    <div
      v-if="layoutChooserOpen"
      class="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4"
      @click.self="layoutChooserOpen = false"
    >
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="monitor-layout-title"
        class="w-full max-w-lg rounded-2xl border border-[#29292f] bg-[#111113] p-5 text-white shadow-2xl"
      >
        <div class="mb-4 flex items-center justify-between gap-4">
          <h2 id="monitor-layout-title" class="!m-0 text-lg font-bold">
            Schermweergave cursist
          </h2>
          <button
            type="button"
            class="rounded-lg px-3 py-1 text-sm text-white/70 hover:bg-white/10 hover:text-white"
            aria-label="Sluiten"
            @click="layoutChooserOpen = false"
          >
            Sluiten
          </button>
        </div>
        <div class="flex flex-col gap-2">
          <button
            v-for="option in layoutOptions"
            :key="option.value"
            type="button"
            :aria-pressed="layoutStore.layout === option.value"
            :disabled="layoutStore.loading"
            class="flex items-center justify-between gap-3 rounded-xl border border-[#3a3a44] px-4 py-3 text-left font-semibold transition hover:border-white/70 hover:bg-white/5 disabled:cursor-wait disabled:opacity-50"
            @click="handleUpdateMonitorLayout(option.value)"
          >
            <span>{{ option.label }}</span>
            <span v-if="layoutStore.layout === option.value" class="text-sm text-white/60">
              Geselecteerd
            </span>
          </button>
        </div>
        <p v-if="layoutStore.error" role="alert" class="mt-4 text-sm text-red-300">
          {{ layoutStore.error }}
        </p>
        <p class="mt-4 text-xs leading-relaxed text-white/50">
          De keuze wordt voor deze room opgeslagen en live naar de cursisten gestuurd.
        </p>
      </section>
    </div>

    <ConfirmModal
      :open="closeRoomModalOpen"
      title="Room sluiten?"
      message="Weet je zeker dat je deze room wilt sluiten? De simulatie wordt beëindigd voor alle verbonden cursisten."
      cancel-label="Annuleren"
      confirm-label="Room sluiten"
      :loading="closingRoom"
      @cancel="closeRoomModalOpen = false"
      @confirm="handleConfirmCloseRoom"
    />
  </div>
</template>
