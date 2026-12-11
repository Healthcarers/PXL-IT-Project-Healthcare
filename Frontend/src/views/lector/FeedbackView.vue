<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { useRouter } from "vue-router";
import { roomService } from "../../services/roomService";
import { roomSimulationService } from "../../services/roomSimulationService";
import { scenarioService } from "../../services/scenarioService";
import { useAuthStore } from "../../stores/Authstore";
import { useRoom } from "../../composables/useRoom";
import type { RoomParticipant } from "../../types/room";

const props = withDefaults(defineProps<{ code: string; embedded?: boolean }>(), {
  embedded: false,
});
const router = useRouter();
const authStore = useAuthStore();
const { currentRoom, loadParticipants, participants } = useRoom();

const learners = ref<RoomParticipant[]>([]);
const selectedLearnerId = ref("");
const scenarioId = ref("");
const scenarioName = ref("");
const feedbackItems = ref<string[]>([]);
const results = ref<(boolean | null)[]>([]);
const newFeedbackItem = ref("");
const editingFeedbackItems = ref(false);
const loading = ref(false);
const saving = ref(false);
const addingFeedbackItem = ref(false);
const evaluationLoading = ref(false);
const error = ref("");
const evaluationError = ref("");
const feedbackItemError = ref("");
const feedbackItemNotice = ref("");
const saveNotice = ref("");
const saveNoticeType = ref<"success" | "error" | "">("");
const learnerDrafts = new Map<string, { results: (boolean | null)[] }>();
let requestVersion = 0;
let evaluationRequestVersion = 0;
let autoSaveTimer: ReturnType<typeof setTimeout> | undefined;

const displayRoomCode = computed(() => props.code.toUpperCase());
const currentDate = new Intl.DateTimeFormat("nl-BE").format(new Date());

async function loadFeedbackPage() {
  const request = ++requestVersion;
  evaluationRequestVersion++;
  loading.value = true;
  error.value = "";
  evaluationError.value = "";
  evaluationLoading.value = false;
  saveNotice.value = "";
  saveNoticeType.value = "";

  try {
    if (!authStore.person) await authStore.isAuthenticated();
    const [room, simulation] = await Promise.all([
      roomService.getByCode(props.code),
      roomSimulationService.get(props.code),
    ]);

    if (request !== requestVersion) return;
    if (
      !authStore.person ||
      room.ownerId !== authStore.person.id ||
      room.status !== "STARTED"
    ) {
      await router.replace({
        name: "host-dashboard",
        params: { code: room.code ?? props.code },
      });
      return;
    }

    const roomParticipants =
      currentRoom.value?.id === room.id && participants.value.length
        ? participants.value
        : await loadParticipants(props.code);
    if (request !== requestVersion) return;

    const activeScenario =
      simulation.scenario ?? (await roomService.getScenario(props.code));
    const scenario = activeScenario
      ? await scenarioService.get(activeScenario.id)
      : null;
    if (request !== requestVersion) return;
    if (!scenario) {
      error.value = "Er is geen scenario gekozen of geladen voor deze room.";
      return;
    }

    learners.value = roomParticipants.filter(
      (participant) => participant.userId !== room.ownerId,
    );
    learnerDrafts.clear();
    scenarioId.value = scenario.id;
    scenarioName.value = scenario.name;
    feedbackItems.value = [...scenario.feedbackItems];
    results.value = scenario.feedbackItems.map(() => null);
    newFeedbackItem.value = "";
    editingFeedbackItems.value = false;
    feedbackItemError.value = "";
    feedbackItemNotice.value = "";
    selectedLearnerId.value = learners.value[0]?.id ?? "";
  } catch {
    if (request === requestVersion) {
      error.value = "De gegevens voor feedback konden niet worden opgehaald.";
    }
  } finally {
    if (request === requestVersion) loading.value = false;
  }
}

async function saveFeedback(learnerId = selectedLearnerId.value, resultValues = [...results.value]) {
  const learner = learners.value.find((candidate) => candidate.id === learnerId);
  if (
    !learner ||
    addingFeedbackItem.value ||
    !scenarioId.value
  ) return;

  saving.value = true;
  saveNotice.value = "";
  saveNoticeType.value = "";
  try {
    await scenarioService.evaluate(scenarioId.value, {
      roomCode: displayRoomCode.value,
      participantId: learner.id,
      results: [...resultValues],
    });
    saveNotice.value = "";
    saveNoticeType.value = "";
    learnerDrafts.set(learner.id, {
      results: [...resultValues],
    });
  } catch {
    saveNotice.value = "Feedback kon niet worden opgeslagen. Probeer het opnieuw.";
    saveNoticeType.value = "error";
  } finally {
    saving.value = false;
  }
}

function scheduleAutoSave() {
  if (autoSaveTimer) clearTimeout(autoSaveTimer);
  autoSaveTimer = setTimeout(() => {
    void saveFeedback();
  }, 300);
}

function setResult(index: number, value: boolean | null) {
  results.value[index] = value;
  learnerDrafts.set(selectedLearnerId.value, {
    results: [...results.value],
  });
  scheduleAutoSave();
}

async function addFeedbackItem() {
  const item = newFeedbackItem.value.trim();
  if (!item || addingFeedbackItem.value || !scenarioId.value) return;

  addingFeedbackItem.value = true;
  feedbackItemError.value = "";
  feedbackItemNotice.value = "";
  try {
    const scenario = await scenarioService.addFeedbackItem(scenarioId.value, item);
    feedbackItems.value = [...scenario.feedbackItems];
    results.value = [...results.value, null];
    for (const draft of learnerDrafts.values()) {
      draft.results.push(null);
    }
    newFeedbackItem.value = "";
    feedbackItemNotice.value = "Feedbackitem toegevoegd aan het scenario.";
  } catch {
    feedbackItemError.value =
      "Feedbackitem kon niet worden toegevoegd. Controleer of het item nieuw is en probeer opnieuw.";
  } finally {
    addingFeedbackItem.value = false;
  }
}

onMounted(() => {
  void loadFeedbackPage();
});

onUnmounted(() => {
  if (autoSaveTimer) clearTimeout(autoSaveTimer);
  requestVersion++;
  evaluationRequestVersion++;
});

watch(
  () => props.code,
  () => {
    void loadFeedbackPage();
  },
);

async function loadLearnerEvaluation(learnerId: string, request: number) {
  if (!learnerId || !scenarioId.value) return;

  evaluationLoading.value = true;
  evaluationError.value = "";
  try {
    const evaluation = await scenarioService.getEvaluation(
      scenarioId.value,
      displayRoomCode.value,
      learnerId,
    );
    if (request !== evaluationRequestVersion) return;
    if (evaluation) {
      results.value = feedbackItems.value.map(
        (_, index) => evaluation.results[index] ?? null,
      );
    }
  } catch {
    if (request === evaluationRequestVersion) {
      evaluationError.value = "Opgeslagen feedback kon niet worden opgehaald.";
    }
  } finally {
    if (request === evaluationRequestVersion) evaluationLoading.value = false;
  }
}

function retryLoadEvaluation() {
  const request = ++evaluationRequestVersion;
  void loadLearnerEvaluation(selectedLearnerId.value, request);
}

watch(selectedLearnerId, (learnerId, previousLearnerId) => {
  const request = ++evaluationRequestVersion;
  if (autoSaveTimer) {
    clearTimeout(autoSaveTimer);
    autoSaveTimer = undefined;
  }
  const canKeepPreviousDraft = !evaluationLoading.value && !evaluationError.value;
  evaluationLoading.value = false;
  evaluationError.value = "";
  if (previousLearnerId && canKeepPreviousDraft) {
    const previousResults = [...results.value];
    learnerDrafts.set(previousLearnerId, { results: previousResults });
    void saveFeedback(previousLearnerId, previousResults);
  }
  const draft = learnerDrafts.get(learnerId);
  results.value = draft
    ? [...draft.results]
    : feedbackItems.value.map(() => null);
  saveNotice.value = "";
  saveNoticeType.value = "";
  if (!draft) void loadLearnerEvaluation(learnerId, request);
});
</script>

<template>
  <main
    :data-testid="embedded ? 'feedback-panel' : undefined"
    :class="
      embedded
        ? 'flex h-full min-h-0 min-w-0 flex-col overflow-hidden rounded-2xl border border-[#27272a] bg-[#111113] p-4 text-white sm:p-5'
        : 'min-h-[calc(100vh-3.5rem)] bg-[#f5f3ee] px-4 py-6 text-pxl-black sm:px-8'
    "
  >
    <div :class="embedded ? 'flex min-h-0 min-w-0 flex-1 flex-col' : 'mx-auto max-w-[1180px]'">
      <header
        class="mb-4 flex flex-wrap justify-between gap-3"
        :class="embedded ? 'items-start' : 'items-end'"
      >
        <div>
          <h1 :class="embedded ? 'text-lg font-extrabold tracking-tight sm:text-xl' : 'text-3xl font-extrabold tracking-tight'">
            Feedback geven
          </h1>
          <p class="mt-1 text-sm" :class="embedded ? 'text-white/65' : 'text-black/65'">
            {{ scenarioName || "Scenario" }} · Room {{ displayRoomCode }} · {{ currentDate }}
          </p>
        </div>
        <div class="flex flex-wrap items-center gap-2">
          <label
            v-if="learners.length"
            class="flex min-w-0 items-center gap-2 rounded-lg px-3 py-2 text-sm font-semibold"
            :class="
              embedded
                ? 'border border-white/20 bg-[#1b1b1f] text-white'
                : 'border border-black bg-white text-black'
            "
          >
            <span class="sr-only">Cursist selecteren</span>
            <span>Cursist:</span>
            <select
              v-model="selectedLearnerId"
              class="min-w-0 max-w-48 bg-transparent outline-none"
              :class="embedded ? 'text-white' : 'text-black'"
              aria-label="Cursist"
            >
              <option
                v-for="learner in learners"
                :key="learner.id"
                :value="learner.id"
              >
                {{ learner.firstname }} {{ learner.lastname }}
              </option>
            </select>
          </label>
        </div>
      </header>

      <p v-if="loading" role="status" class="mb-4 text-sm">Feedbackgegevens laden…</p>
      <p v-if="error" role="alert" class="mb-4 rounded-lg bg-red-50 px-4 py-3 text-sm text-red-800">
        {{ error }}
      </p>

      <section
        v-if="!loading && !error"
        aria-label="Feedbackcriteria"
        class="space-y-3"
        :class="
          embedded
            ? 'min-h-0 flex-1 overflow-y-auto text-white'
            : 'text-pxl-black'
        "
      >
        <div
          v-for="(item, index) in feedbackItems"
          :key="`${index}-${item}`"
          class="grid min-w-0 grid-cols-[minmax(0,1fr)_auto] items-center gap-x-3 gap-y-2 rounded-xl border px-4 py-3 md:px-5"
          :class="
            embedded
              ? 'border-[#37373b] bg-[#19191c]'
              : 'border-[#e0dfdc] bg-white'
          "
        >
          <p class="m-0 min-w-0 break-words text-sm font-medium">{{ item }}</p>
          <div
            class="inline-flex w-fit shrink-0 overflow-hidden rounded-lg border"
            :class="embedded ? 'border-white/25' : 'border-black'"
          >
            <button
              type="button"
              :aria-label="`Niet behaald: ${item}`"
              title="Niet behaald"
              :aria-pressed="results[index] === false"
              :disabled="evaluationLoading || !!evaluationError"
              class="px-3 py-2 text-xs font-semibold transition-colors"
              :class="
                embedded
                  ? results[index] === false
                    ? 'bg-rose-400 text-black'
                    : 'bg-[#27272a] text-white'
                  : results[index] === false
                    ? 'bg-black text-white'
                    : 'bg-white text-black'
              "
              @click="setResult(index, false)"
            >
              <span aria-hidden="true">×</span>
            </button>
            <button
              type="button"
              :aria-label="`Neutraal: ${item}`"
              title="Neutraal"
              :aria-pressed="results[index] === null"
              :disabled="evaluationLoading || !!evaluationError"
              class="border-l px-3 py-2 text-xs font-semibold transition-colors"
              :class="[
                embedded ? 'border-white/25' : 'border-black',
                embedded
                  ? results[index] === null
                    ? 'bg-[#ae9a64] text-black'
                    : 'bg-[#27272a] text-white'
                  : results[index] === null
                    ? 'bg-black text-white'
                    : 'bg-white text-black',
              ]"
              @click="setResult(index, null)"
            >
              <span aria-hidden="true">/</span>
            </button>
            <button
              type="button"
              :aria-label="`Behaald: ${item}`"
              title="Behaald"
              :aria-pressed="results[index] === true"
              :disabled="evaluationLoading || !!evaluationError"
              class="border-l px-3 py-2 text-xs font-semibold transition-colors"
              :class="[
                embedded ? 'border-white/25' : 'border-black',
                embedded
                  ? results[index] === true
                    ? 'bg-emerald-400 text-black'
                    : 'bg-[#27272a] text-white'
                  : results[index] === true
                    ? 'bg-black text-white'
                    : 'bg-white text-black',
              ]"
              @click="setResult(index, true)"
            >
              <span aria-hidden="true">✓</span>
            </button>
          </div>
        </div>
        <p
          v-if="!feedbackItems.length"
          class="rounded-xl border px-4 py-4 text-sm"
          :class="embedded ? 'border-[#37373b] bg-[#19191c]' : 'border-[#e0dfdc] bg-white'"
        >
          Dit scenario bevat geen feedbackcriteria.
        </p>
      </section>

      <button
        v-if="!loading && !error && !editingFeedbackItems"
        type="button"
        aria-label="Feedbackitems aanpassen"
        class="mt-3 inline-flex w-fit items-center gap-2 rounded-lg border px-3 py-2 text-sm font-semibold"
        :class="
          embedded
            ? 'border-white/25 bg-[#1b1b1f] text-white hover:bg-white/10'
            : 'border-black bg-white text-black hover:bg-[#ece9e2]'
        "
        @click="editingFeedbackItems = true"
      >
        <svg viewBox="0 0 16 16" class="h-4 w-4" fill="none" aria-hidden="true">
          <path d="M10.8 2.2a1.4 1.4 0 0 1 2 2L5.5 11.5l-2.8.8.8-2.8 7.3-7.3Z" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" stroke-linejoin="round" />
          <path d="M2.5 13.5h11" stroke="currentColor" stroke-width="1.4" stroke-linecap="round" />
        </svg>
        Feedbackitems aanpassen
      </button>
      <form
        v-if="!loading && !error && editingFeedbackItems"
        class="mt-4 flex min-w-0 flex-wrap items-end gap-2"
        @submit.prevent="addFeedbackItem"
      >
        <label class="flex min-w-64 flex-1 flex-col gap-1 text-sm font-semibold">
          Nieuw feedbackitem
          <input
            v-model="newFeedbackItem"
            type="text"
            maxlength="500"
            placeholder="Voeg een feedbackitem toe aan het scenario"
            class="min-w-0 rounded-lg border px-3 py-2 text-sm font-normal outline-none focus:border-black"
            :class="
              embedded
                ? 'border-white/20 bg-[#1b1b1f] text-white placeholder:text-white/45'
                : 'border-[#d4d4d8] bg-white text-black'
            "
            aria-label="Nieuw feedbackitem"
          />
        </label>
        <button
          type="submit"
          :disabled="addingFeedbackItem || saving || !newFeedbackItem.trim()"
          class="rounded-lg border px-4 py-2.5 text-sm font-bold disabled:cursor-not-allowed disabled:opacity-50"
          :class="
            embedded
              ? 'border-white/25 bg-[#1b1b1f] text-white hover:bg-white/10'
              : 'border-black bg-white text-black hover:bg-[#ece9e2]'
          "
        >
          {{ addingFeedbackItem ? "Toevoegen…" : "Feedbackitem toevoegen" }}
        </button>
        <button
          type="button"
          :disabled="addingFeedbackItem"
          class="rounded-lg border px-4 py-2.5 text-sm font-bold disabled:opacity-50"
          :class="
            embedded
              ? 'border-white/25 bg-[#1b1b1f] text-white hover:bg-white/10'
              : 'border-black bg-white text-black hover:bg-[#ece9e2]'
          "
          @click="editingFeedbackItems = false"
        >
          Klaar
        </button>
      </form>
      <p
        v-if="feedbackItemError"
        role="alert"
        class="mt-2 text-sm"
        :class="embedded ? 'text-red-300' : 'text-red-800'"
      >
        {{ feedbackItemError }}
      </p>
      <p
        v-if="feedbackItemNotice"
        role="status"
        class="mt-2 text-sm"
        :class="embedded ? 'text-emerald-300' : 'text-green-800'"
      >
        {{ feedbackItemNotice }}
      </p>

      <div
        v-if="evaluationLoading"
        role="status"
        class="mt-3 text-sm"
        :class="embedded ? 'text-white/65' : 'text-black/65'"
      >
        Opgeslagen feedback laden…
      </div>
      <div
        v-if="evaluationError"
        role="alert"
        class="mt-3 flex flex-wrap items-center gap-2 text-sm text-red-500"
      >
        <span>{{ evaluationError }}</span>
        <button
          type="button"
          class="rounded-md border border-current px-2 py-1 font-semibold hover:bg-red-500/10"
          @click="retryLoadEvaluation"
        >
          Opnieuw proberen
        </button>
      </div>

      <p
        v-if="saveNotice"
        :role="saveNoticeType === 'success' ? 'status' : 'alert'"
        class="mt-3 text-sm"
        :class="
          embedded
            ? saveNoticeType === 'success'
              ? 'text-emerald-300'
              : 'text-red-300'
            : saveNoticeType === 'success'
              ? 'text-green-800'
              : 'text-red-800'
        "
      >
        {{ saveNotice }}
      </p>
    </div>
  </main>
</template>