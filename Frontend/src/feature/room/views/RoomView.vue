<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { useRouter } from "vue-router";
import { useRoom } from "../composable/useRoom";
import { useAuthStore } from "../../login/store/Authstore.ts";
import RoomClosedDialog from "../components/RoomClosedDialog.vue";

const props = defineProps<{
  code: string;
}>();

const router = useRouter();
const authStore = useAuthStore();

const {
  currentRoom: storedRoom,
  participants,
  loading,
  error,
  loadRoom,
  loadParticipants,
  joinRoom,
  startRoom,
  closeRoom,
  clearRoom,
} = useRoom();

const currentRoom = computed(() =>
  storedRoom.value?.code === props.code.trim().toUpperCase()
    ? storedRoom.value
    : null,
);

const showClosedDialog = ref(false);
const copyMessage = ref("");
const currentUserId = computed(() => authStore.person?.id ?? null);

const isHost = computed(
  () =>
    !!currentUserId.value && currentRoom.value?.ownerId === currentUserId.value,
);

const isParticipant = computed(
  () =>
    isHost.value ||
    (!!currentUserId.value &&
      participants.value.some(
        (participant) => participant.userId === currentUserId.value,
      )),
);

const hostCount = computed(
  () =>
    participants.value.filter(
      (participant) => participant.userId === currentRoom.value?.ownerId,
    ).length,
);

const statusLabel = computed(() => {
  switch (currentRoom.value?.status) {
    case "OPEN":
      return "Wacht op deelnemers";
    case "STARTED":
      return "Simulatie gestart";
    case "CLOSED":
      return "Room gesloten";
    default:
      return "Laden...";
  }
});

const sortedParticipants = computed(() => {
  return [...participants.value].sort((a, b) => {
    if (a.userId === currentRoom.value?.ownerId) return -1;
    if (b.userId === currentRoom.value?.ownerId) return 1;
    return 0;
  });
});

// Polling voor cursisten
let roomStatusInterval: ReturnType<typeof setInterval> | null = null;
let checkingRoomStatus = false;
let roomRequest = 0;

function stopRoomStatusPolling() {
  if (roomStatusInterval !== null) {
    clearInterval(roomStatusInterval);
    roomStatusInterval = null;
  }
}

async function checkRoomStatus() {
  if (checkingRoomStatus) return;

  checkingRoomStatus = true;
  const request = roomRequest;

  try {
    const room = await loadRoom(props.code);
    if (request === roomRequest) await handleParticipantStatus(room.status);
  } catch (err) {
    console.error("Roomstatus controleren mislukt:", err);
  } finally {
    checkingRoomStatus = false;
  }
}

async function handleParticipantStatus(status: "OPEN" | "STARTED" | "CLOSED") {
  if (status === "OPEN") return;

  stopRoomStatusPolling();
  if (!isParticipant.value) return;

  if (status === "CLOSED") {
    showClosedDialog.value = true;
  } else {
    await router.push({ name: "monitor", query: { code: props.code } });
  }
}

function returnToJoinPage() {
  clearRoom();
  return router.replace({ name: "home" });
}

function startRoomStatusPolling() {
  stopRoomStatusPolling();

  roomStatusInterval = setInterval(() => {
    checkRoomStatus();
  }, 2000);
}

function isForbiddenError(err: unknown): boolean {
  return err instanceof Error && err.message.startsWith("Aanvraag mislukt (403)");
}

async function refreshRoom() {
  const request = ++roomRequest;
  showClosedDialog.value = false;
  stopRoomStatusPolling();

  try {
    if (!authStore.person) {
      await authStore.isAuthenticated();
    }

    if (request !== roomRequest) return;
    const code = props.code;
    const room = await loadRoom(code);
    if (request !== roomRequest) return;
    try {
      await loadParticipants(code);
    } catch (err) {
      if (request !== roomRequest) return;
      if (isForbiddenError(err)) {
        participants.value = [];
        error.value = null;
      } else {
        throw err;
      }
    }
    if (request !== roomRequest) return;

    if (authStore.person?.role === "CURSIST") {
      if (room.status === "OPEN") {
        startRoomStatusPolling();
      } else {
        await handleParticipantStatus(room.status);
      }
    }
  } catch {
    // De foutmelding wordt weergegeven via useRoom().
  }
}

async function handleJoin() {
  try {
    await joinRoom();
    if (
      authStore.person?.role === "CURSIST" &&
      currentRoom.value?.status === "OPEN" &&
      roomStatusInterval === null
    ) {
      startRoomStatusPolling();
    }
  } catch {
    // De foutmelding wordt weergegeven via useRoom().
  }
}

async function handleStart() {
  try {
    await startRoom();
  } catch {
    // De foutmelding wordt weergegeven via useRoom().
  }
}

async function handleClose() {
  if (!window.confirm("Ben je zeker dat je deze room wilt sluiten?")) {
    return;
  }

  try {
    stopRoomStatusPolling();
    await closeRoom();
  } catch {
    // De foutmelding wordt weergegeven via useRoom().
  }
}

async function copyRoomCode() {
  if (!currentRoom.value) return;

  try {
    await navigator.clipboard.writeText(currentRoom.value.code);
    copyMessage.value = "Roomcode gekopieerd.";
  } catch {
    copyMessage.value = "De roomcode kon niet worden gekopieerd.";
  }
}

onMounted(refreshRoom);

watch(() => props.code, refreshRoom);

onUnmounted(() => {
  roomRequest++;
  stopRoomStatusPolling();
});
</script>

<template>
  <RoomClosedDialog v-if="showClosedDialog" @acknowledge="returnToJoinPage" />
  <main v-else class="bg-[#f7f5f0] px-4 py-10 text-black">
    <section class="mx-auto w-full max-w-4xl">
      <div class="rounded-2xl border border-[#d6d5d2] bg-white p-6 sm:p-10">
        <div class="mb-6 h-1 w-14 bg-[#ae9a64]"></div>

        <template v-if="currentRoom">
          <!-- Room header -->
          <div class="flex flex-wrap items-start justify-between gap-4">
            <div>
              <p
                class="text-sm font-semibold uppercase tracking-wider text-gray-400"
              >
                Healthcare Simulator
              </p>

              <h1 class="mt-2 text-3xl font-extrabold">
                {{ currentRoom.name }}
              </h1>

              <p class="mt-2 text-sm text-gray-500">
                {{ isHost ? "Jouw room" : "Gedeelde room" }}
              </p>
            </div>

            <span
              class="rounded-full px-4 py-2 text-xs font-bold"
              :class="{
                'bg-green-50 text-green-800': currentRoom.status === 'OPEN',
                'bg-blue-50 text-blue-800': currentRoom.status === 'STARTED',
                'bg-red-50 text-red-800': currentRoom.status === 'CLOSED',
              }"
            >
              {{ statusLabel }}
            </span>
          </div>

          <!-- Room code -->
          <div class="mt-8 rounded-xl bg-[#f7f5f0] p-5">
            <div class="flex flex-wrap items-center justify-between gap-4">
              <div>
                <p
                  class="text-xs font-bold uppercase tracking-wider text-gray-400"
                >
                  Roomcode
                </p>

                <p
                  class="mt-1 font-mono text-3xl font-extrabold tracking-[0.2em]"
                >
                  {{ currentRoom.code }}
                </p>

                <p class="mt-2 text-xs text-gray-500">
                  Deel deze code met andere deelnemers.
                </p>
              </div>

              <div class="flex flex-col items-end">
                <button
                  type="button"
                  class="rounded-lg border border-gray-300 bg-white px-4 py-3 text-sm font-bold hover:bg-gray-100"
                  @click="copyRoomCode"
                >
                  Code kopiëren
                </button>
                <p v-if="copyMessage" role="status" class="mt-2 text-xs">
                  {{ copyMessage }}
                </p>
              </div>
            </div>
          </div>

          <div
            v-if="currentRoom.description || currentRoom.preHistory"
            class="mt-8 space-y-6"
          >
            <section v-if="currentRoom.description">
              <h2
                class="text-sm font-bold uppercase tracking-wider text-gray-400"
              >
                Beschrijving
              </h2>
              <p class="mt-2 whitespace-pre-wrap leading-relaxed">
                {{ currentRoom.description }}
              </p>
            </section>
            <section v-if="currentRoom.preHistory">
              <h2
                class="text-sm font-bold uppercase tracking-wider text-gray-400"
              >
                Voorgeschiedenis
              </h2>
              <p class="mt-2 whitespace-pre-wrap leading-relaxed">
                {{ currentRoom.preHistory }}
              </p>
            </section>
          </div>

          <!-- Statistics -->
          <div class="mt-8 grid grid-cols-2 gap-4">
            <div class="rounded-xl border border-gray-200 p-5">
              <p class="text-sm text-gray-500">Totaal deelnemers</p>
              <p class="mt-2 text-3xl font-extrabold">
                {{ isParticipant ? participants.length : currentRoom.participantCount }}
              </p>
            </div>

            <div class="rounded-xl border border-gray-200 p-5">
              <p class="text-sm text-gray-500">Hosts</p>
              <p class="mt-2 text-3xl font-extrabold">
                {{ isParticipant ? hostCount : 1 }}
              </p>
            </div>
          </div>

          <!-- Participants -->
          <div class="mt-8 border-t border-gray-200 pt-6">
            <div class="flex items-center justify-between">
              <div>
                <h2 class="text-xl font-bold">Deelnemers</h2>
                <p class="mt-1 text-sm text-gray-500">
                  Overzicht van iedereen in deze room.
                </p>
              </div>

              <button
                class="text-sm font-semibold text-gray-500 hover:text-black"
                :disabled="loading"
                @click="refreshRoom"
              >
                Vernieuwen
              </button>
            </div>

            <template v-if="isParticipant">
              <ul class="mt-5 space-y-3">
                <li
                  v-for="participant in sortedParticipants"
                  :key="participant.id"
                  class="flex items-center justify-between rounded-xl border border-gray-200 p-4"
                  :class="{
                    'border-[#ae9a64] bg-[#faf8f2]':
                      participant.userId === currentRoom.ownerId,
                  }"
                >
                  <div class="min-w-0">
                    <p class="font-bold">
                      {{
                        participant.userId === currentRoom.ownerId
                          ? "Room host"
                          : "Deelnemer"
                      }}
                      <span
                        v-if="participant.userId === currentUserId"
                        class="ml-1 text-xs text-gray-400"
                      >
                        (Jij)
                      </span>
                    </p>

                    <p class="mt-1 text-sm font-medium text-[#555555]">
                      {{ participant.firstname }} {{ participant.lastname }}
                    </p>

                    <p class="mt-1 text-xs text-gray-400">
                      Deelgenomen:
                      {{ new Date(participant.joinedAt).toLocaleString("nl-BE") }}
                    </p>
                  </div>

                  <span
                    v-if="participant.userId === currentRoom.ownerId"
                    class="ml-3 rounded-full bg-[#f4f0e6] px-3 py-1 text-xs font-bold text-[#806d3d]"
                  >
                    Host
                  </span>
                  <span
                    v-else
                    class="ml-3 rounded-full bg-gray-100 px-3 py-1 text-xs font-semibold text-gray-600"
                  >
                    Deelnemer
                  </span>
                </li>
              </ul>

              <p
                v-if="participants.length === 0"
                class="mt-4 text-sm text-gray-500"
              >
                Er zijn nog geen deelnemers.
              </p>
            </template>
            <p v-else class="mt-4 text-sm text-gray-500">
              Neem deel aan deze room om de deelnemers te zien.
            </p>
          </div>

          <!-- Host dashboard -->
          <div
            v-if="isHost"
            class="mt-8 rounded-xl border border-[#d6d5d2] p-6"
          >
            <p
              class="text-xs font-bold uppercase tracking-wider text-[#806d3d]"
            >
              Host dashboard
            </p>

            <h2 class="mt-2 text-xl font-extrabold">Roombeheer</h2>

            <p class="mt-2 text-sm text-gray-500">
              Je beheert deze room. Je kunt de simulatie starten of de room
              sluiten.
            </p>

            <div v-if="currentRoom.status === 'OPEN'" class="mt-6 space-y-3">
              <button
                :disabled="loading"
                class="w-full rounded-lg bg-black px-5 py-4 font-bold text-white transition hover:bg-gray-800 disabled:opacity-50"
                @click="handleStart"
              >
                {{ loading ? "Bezig..." : "Simulatie starten" }}
              </button>

              <button
                :disabled="loading"
                class="w-full rounded-lg border border-red-300 px-5 py-4 font-bold text-red-700 transition hover:bg-red-50 disabled:opacity-50"
                @click="handleClose"
              >
                Room sluiten
              </button>
            </div>

            <div
              v-else-if="currentRoom.status === 'STARTED'"
              class="mt-6 rounded-lg bg-blue-50 p-4 text-sm font-semibold text-blue-800"
            >
              De simulatie is gestart. De room kan niet meer worden gestart.
            </div>

            <div
              v-else
              class="mt-6 rounded-lg bg-red-50 p-4 text-sm font-semibold text-red-800"
            >
              Deze room is gesloten.
            </div>
          </div>

          <!-- Participant dashboard -->
          <div v-else class="mt-8 border-t border-gray-200 pt-6">
            <button
              v-if="!isParticipant && currentRoom.status === 'OPEN'"
              :disabled="loading"
              class="w-full rounded-lg bg-black px-5 py-4 font-bold text-white hover:bg-gray-800 disabled:opacity-50"
              @click="handleJoin"
            >
              {{ loading ? "Bezig met deelnemen..." : "Deelnemen aan room" }}
            </button>

            <p
              v-else-if="isParticipant && currentRoom.status === 'OPEN'"
              class="rounded-lg bg-green-50 p-4 text-sm font-semibold text-green-800"
            >
              Je neemt deel aan deze room. De host kan de simulatie starten.
            </p>

            <p
              v-else-if="currentRoom.status === 'STARTED'"
              class="rounded-lg bg-blue-50 p-4 text-sm font-semibold text-blue-800"
            >
              De simulatie is gestart.
            </p>

            <p
              v-else
              class="rounded-lg bg-red-50 p-4 text-sm font-semibold text-red-800"
            >
              Deze room is gesloten.
            </p>
          </div>
        </template>

        <div v-else-if="loading" class="py-12 text-center text-gray-500">
          Room wordt geladen...
        </div>

        <div v-else class="py-8">
          <h1 class="text-2xl font-bold">Room niet beschikbaar</h1>
          <p class="mt-2 text-sm text-gray-500">
            Controleer de roomcode of probeer opnieuw.
          </p>
          <button
            class="mt-6 rounded-lg border border-gray-300 bg-white px-4 py-3 text-sm font-bold hover:bg-gray-100"
            @click="returnToJoinPage"
          >
            Ga terug
          </button>
        </div>

        <p
          v-if="error"
          role="alert"
          class="mt-6 rounded-lg border-l-4 border-red-700 bg-red-50 px-4 py-3 text-sm text-red-800"
        >
          {{ error }}
        </p>

        <button
          v-if="currentRoom && error"
          class="mt-3 text-sm font-semibold underline"
          @click="refreshRoom"
        >
          Opnieuw proberen
        </button>
      </div>
    </section>
  </main>
</template>
