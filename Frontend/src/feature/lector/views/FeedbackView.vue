<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref, watch } from "vue";
import { useRouter } from "vue-router";
import { roomService } from "../../room/services/roomService.ts";
import { roomSimulationService } from "../../room/services/roomSimulationService.ts";
import { scenarioService } from "../../scenario/services/scenarioService.ts";
import { useAuthStore } from "../../login/store/Authstore.ts";
import { useRoom } from "../../room/composable/useRoom.ts";
import type { RoomParticipant } from "../../room/types/room.ts";

const props = withDefaults(defineProps<{
  code: string;
  embedded?: boolean;
  activeScenarioId?: string | null;
}>(), {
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
const addingFeedbackItem = ref(false);
const evaluationLoading = ref(false);
const error = ref("");
const scenarioRefreshError = ref("");
const evaluationError = ref("");
const feedbackItemError = ref("");
const feedbackItemNotice = ref("");
interface LearnerDraft {
  results: (boolean | null)[];
  roomCode: string;
  dirty: boolean;
  revision: number;
  saving: boolean;
  saveError: string;
  loaded: boolean;
}

const learnerDrafts = ref(new Map<string, LearnerDraft>());
const saveJobs = new Map<string, Promise<void>>();
let requestVersion = 0;
let evaluationRequestVersion = 0;
let autoSaveTimer: ReturnType<typeof setTimeout> | undefined;

const displayRoomCode = computed(() => props.code.toUpperCase());
const currentDate = new Intl.DateTimeFormat("nl-BE").format(new Date());
const currentDraft = computed(() =>
  learnerDrafts.value.get(selectedLearnerId.value),
);
const saving = computed(() => currentDraft.value?.saving ?? false);
const saveNotice = computed(() => currentDraft.value?.saveError ?? "");

function resizeResults(values: (boolean | null)[], length: number) {
  return Array.from({ length }, (_, index) => values[index] ?? null);
}

function getDraft(learnerId: string): LearnerDraft {
  let draft = learnerDrafts.value.get(learnerId);
  if (!draft) {
    draft = {
      results: feedbackItems.value.map(() => null),
      roomCode: displayRoomCode.value,
      dirty: false,
      revision: 0,
      saving: false,
      saveError: "",
      loaded: false,
    };
    learnerDrafts.value.set(learnerId, draft);
  }
  return draft;
}

async function loadFeedbackPage(scenarioOverride?: string | null) {
  const request = ++requestVersion;
  evaluationRequestVersion++;
  loading.value = true;
  error.value = "";
  scenarioRefreshError.value = "";
  evaluationError.value = "";
  evaluationLoading.value = false;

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
      scenarioOverride === undefined
        ? simulation.scenario ?? (await roomService.getScenario(props.code))
        : scenarioOverride
          ? { id: scenarioOverride }
          : null;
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
    learnerDrafts.value = new Map();
    scenarioId.value = scenario.id;
    scenarioName.value = scenario.name;
    feedbackItems.value = [...scenario.feedbackItems];
    results.value = scenario.feedbackItems.map(() => null);
    newFeedbackItem.value = "";
    editingFeedbackItems.value = false;
    feedbackItemError.value = "";
    feedbackItemNotice.value = "";
    selectedLearnerId.value = learners.value[0]?.id ?? "";
    if (selectedLearnerId.value) {
      const evaluationRequest = ++evaluationRequestVersion;
      void loadLearnerEvaluation(selectedLearnerId.value, evaluationRequest);
    }
  } catch {
    if (request === requestVersion) {
      error.value = "De gegevens voor feedback konden niet worden opgehaald.";
    }
  } finally {
    if (request === requestVersion) loading.value = false;
  }
}

function persistDraft(learnerId: string, targetScenarioId = scenarioId.value): Promise<void> {
  const learner = learners.value.find((candidate) => candidate.id === learnerId);
  const draft = learnerDrafts.value.get(learnerId);
  if (!learner || !draft?.dirty || !targetScenarioId) return Promise.resolve();

  const jobKey = `${targetScenarioId}:${learnerId}`;
  const existingJob = saveJobs.get(jobKey);
  if (existingJob) {
    return existingJob.then(async () => {
      if (draft.dirty && !draft.saveError) {
        await persistDraft(learnerId, targetScenarioId);
      }
    });
  }

  let job: Promise<void>;
  job = (async () => {
    while (draft.dirty) {
      const revision = draft.revision;
      const values = [...draft.results];
      draft.dirty = false;
      draft.saving = true;
      draft.saveError = "";
      try {
        await scenarioService.evaluate(targetScenarioId, {
          roomCode: draft.roomCode,
          participantId: learner.id,
          results: values,
        });
      } catch {
        draft.dirty = true;
        draft.saveError = "Feedback kon niet worden opgeslagen. Probeer het opnieuw.";
        return;
      } finally {
        draft.saving = false;
      }
      if (draft.revision !== revision) draft.dirty = true;
    }
  })().finally(() => {
    if (saveJobs.get(jobKey) === job) saveJobs.delete(jobKey);
  });
  saveJobs.set(jobKey, job);
  return job;
}

async function flushDirtyDrafts() {
  if (autoSaveTimer) clearTimeout(autoSaveTimer);
  autoSaveTimer = undefined;
  await Promise.all(
    [...learnerDrafts.value.entries()]
      .filter(([, draft]) => draft.dirty)
      .map(([learnerId]) => persistDraft(learnerId)),
  );
  return [...learnerDrafts.value.values()].every((draft) => !draft.dirty);
}

function scheduleAutoSave(learnerId: string) {
  if (autoSaveTimer) clearTimeout(autoSaveTimer);
  autoSaveTimer = setTimeout(() => {
    autoSaveTimer = undefined;
    void persistDraft(learnerId);
  }, 300);
}

function selectLearner(learnerId: string) {
  if (learnerId === selectedLearnerId.value) return;

  const previousLearnerId = selectedLearnerId.value;
  if (autoSaveTimer) {
    clearTimeout(autoSaveTimer);
    autoSaveTimer = undefined;
  }
  if (previousLearnerId) void persistDraft(previousLearnerId);

  selectedLearnerId.value = learnerId;
  evaluationError.value = "";
  const request = ++evaluationRequestVersion;
  const draft = getDraft(learnerId);
  results.value = [...draft.results];
  if (!draft.loaded && learnerId) {
    void loadLearnerEvaluation(learnerId, request);
  } else {
    evaluationLoading.value = false;
  }
}

function handleLearnerSelect(event: Event) {
  if (event.target instanceof HTMLSelectElement) {
    selectLearner(event.target.value);
  }
}

function setResult(index: number, value: boolean | null) {
  const learnerId = selectedLearnerId.value;
  if (!learnerId) return;
  const draft = getDraft(learnerId);
  results.value[index] = value;
  draft.results = [...results.value];
  draft.dirty = true;
  draft.revision++;
  draft.saveError = "";
  scheduleAutoSave(learnerId);
}

async function addFeedbackItem() {
  const item = newFeedbackItem.value.trim();
  if (!item || addingFeedbackItem.value || !scenarioId.value) return;

  addingFeedbackItem.value = true;
  feedbackItemError.value = "";
  feedbackItemNotice.value = "";
  try {
    if (!(await flushDirtyDrafts())) {
      feedbackItemError.value =
        "Sla eerst de gewijzigde feedback op voordat je een feedbackitem toevoegt.";
      return;
    }
    const scenario = await scenarioService.addFeedbackItem(scenarioId.value, item);
    feedbackItems.value = [...scenario.feedbackItems];
    results.value = resizeResults(results.value, scenario.feedbackItems.length);
    for (const draft of learnerDrafts.value.values()) {
      draft.results = resizeResults(draft.results, scenario.feedbackItems.length);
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
  for (const [learnerId, draft] of learnerDrafts.value) {
    if (draft.dirty) void persistDraft(learnerId);
  }
  requestVersion++;
  evaluationRequestVersion++;
});

watch(
  () => props.code,
  async () => {
    if (!(await flushDirtyDrafts())) {
      scenarioRefreshError.value =
        "Feedback kon niet worden opgeslagen. De nieuwe room is nog niet geladen.";
      return;
    }
    void loadFeedbackPage();
  },
);

watch(
  () => props.activeScenarioId,
  async (activeScenarioId) => {
    if (activeScenarioId === undefined) return;
    scenarioRefreshError.value = "";
    if (!(await flushDirtyDrafts())) {
      scenarioRefreshError.value =
        "Feedback kon niet worden opgeslagen. Het nieuwe scenario wordt pas geladen nadat opslaan lukt.";
      return;
    }
    if (activeScenarioId === props.activeScenarioId) {
      void loadFeedbackPage(activeScenarioId);
    }
  },
);

async function retryScenarioRefresh() {
  if (!(await flushDirtyDrafts())) return;
  scenarioRefreshError.value = "";
  void loadFeedbackPage(props.activeScenarioId);
}

async function loadLearnerEvaluation(learnerId: string, request: number) {
  if (!learnerId || !scenarioId.value) return;

  const targetScenarioId = scenarioId.value;
  if (learnerId === selectedLearnerId.value) evaluationLoading.value = true;
  evaluationError.value = "";
  try {
    const evaluation = await scenarioService.getEvaluation(
      targetScenarioId,
      displayRoomCode.value,
      learnerId,
    );
    if (
      request !== evaluationRequestVersion ||
      targetScenarioId !== scenarioId.value ||
      learnerId !== selectedLearnerId.value
    ) return;
    const draft = getDraft(learnerId);
    draft.results = resizeResults(
      evaluation?.results ?? [],
      feedbackItems.value.length,
    );
    draft.dirty = false;
    draft.loaded = true;
    results.value = [...draft.results];
  } catch {
    if (
      request === evaluationRequestVersion &&
      targetScenarioId === scenarioId.value &&
      learnerId === selectedLearnerId.value
    ) {
      evaluationError.value = "Opgeslagen feedback kon niet worden opgehaald.";
    }
  } finally {
    if (
      request === evaluationRequestVersion &&
      learnerId === selectedLearnerId.value
    ) evaluationLoading.value = false;
  }
}

function retryLoadEvaluation() {
  const request = ++evaluationRequestVersion;
  void loadLearnerEvaluation(selectedLearnerId.value, request);
}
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
              :value="selectedLearnerId"
              class="min-w-0 max-w-48 bg-transparent outline-none"
              :class="embedded ? 'text-white' : 'text-black'"
              aria-label="Cursist"
              @change="handleLearnerSelect"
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
      <p
        v-if="scenarioRefreshError"
        role="alert"
        class="mb-4 flex flex-wrap items-center gap-2 rounded-lg bg-red-50 px-4 py-3 text-sm text-red-800"
      >
        <span>{{ scenarioRefreshError }}</span>
        <button
          type="button"
          class="rounded-md border border-current px-2 py-1 font-semibold"
          @click="retryScenarioRefresh"
        >
          Opnieuw proberen
        </button>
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
              :aria-label="`Behaald: ${item}`"
              title="Behaald"
              :aria-pressed="results[index] === true"
              :disabled="evaluationLoading || !!evaluationError || addingFeedbackItem"
              class="px-3 py-2 text-xs font-semibold transition-colors"
              :class="
                embedded
                  ? results[index] === true
                    ? 'bg-emerald-400 text-black'
                    : 'bg-[#27272a] text-white'
                  : results[index] === true
                    ? 'bg-black text-white'
                    : 'bg-white text-black'
              "
              @click="setResult(index, true)"
            >
              <span aria-hidden="true">✓</span>
            </button>
            <button
              type="button"
              :aria-label="`Neutraal: ${item}`"
              title="Neutraal"
              :aria-pressed="results[index] === null"
              :disabled="evaluationLoading || !!evaluationError || addingFeedbackItem"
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
              <span aria-hidden="true">-</span>
            </button>
            <button
              type="button"
              :aria-label="`Niet behaald: ${item}`"
              title="Niet behaald"
              :aria-pressed="results[index] === false"
              :disabled="evaluationLoading || !!evaluationError || addingFeedbackItem"
              class="border-l px-3 py-2 text-xs font-semibold transition-colors"
              :class="[
                embedded ? 'border-white/25' : 'border-black',
                embedded
                  ? results[index] === false
                    ? 'bg-rose-400 text-black'
                    : 'bg-[#27272a] text-white'
                  : results[index] === false
                    ? 'bg-black text-white'
                    : 'bg-white text-black',
              ]"
              @click="setResult(index, false)"
            >
              <span aria-hidden="true">×</span>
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
        role="alert"
        class="mt-3 text-sm"
        :class="embedded ? 'text-red-300' : 'text-red-800'"
      >
        {{ saveNotice }}
      </p>
    </div>
  </main>
</template>