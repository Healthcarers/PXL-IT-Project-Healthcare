// @vitest-environment happy-dom

import { flushPromises, mount } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import FeedbackView from "./FeedbackView.vue";
import { roomService } from "../../room/services/roomService.ts";
import { roomSimulationService } from "../../room/services/roomSimulationService.ts";
import { scenarioService } from "../../scenario/services/scenarioService.ts";
import { useAuthStore } from "../../login/store/Authstore.ts";
import { useRoom } from "../../room/composable/useRoom.ts";

const { pushMock, replaceMock } = vi.hoisted(() => ({
  pushMock: vi.fn(),
  replaceMock: vi.fn(),
}));

vi.mock("vue-router", async (importOriginal) => {
  const actual = await importOriginal<typeof import("vue-router")>();
  return {
    ...actual,
    useRouter: () => ({ push: pushMock, replace: replaceMock }),
  };
});

vi.mock("../../room/services/roomService.ts", () => ({
  roomService: {
    getByCode: vi.fn(),
    getParticipants: vi.fn(),
    getScenario: vi.fn(),
  },
}));

vi.mock("../../room/services/roomSimulationService.ts", () => ({
  roomSimulationService: {
    get: vi.fn(),
  },
}));

vi.mock("../../scenario/services/scenarioService.ts", () => ({
  scenarioService: {
    get: vi.fn(),
    evaluate: vi.fn(),
    getEvaluation: vi.fn(),
    addFeedbackItem: vi.fn(),
  },
}));

const defaultFeedbackItems = ["Juiste ritme herkend", "Juiste energie gekozen"];

function makeScenario(id = "scenario-1", feedbackItems = defaultFeedbackItems) {
  return {
    id,
    name:
      id === "scenario-2" ? "Nieuw scenario" : "Ventikelfibrillatie na collaps",
    description: "",
    initialVitals: {
      heartRate: 75,
      spo2: 98,
      respRate: 16,
      etco2: 38,
      ampScale: 1,
      sysIbp: 120,
      diasIbp: 80,
      temperature: 36.8,
    },
    feedbackItems,
    status: "PUBLISHED" as const,
  };
}

describe("FeedbackView.vue", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
    vi.clearAllMocks();
    useAuthStore().person = {
      id: "lector-1",
      firstname: "Inge",
      lastname: "Maes",
      role: "LECTOR",
    };
    vi.mocked(roomService.getByCode).mockResolvedValue({
      id: "room-1",
      code: "48K7QX",
      name: "Reanimatie",
      description: null,
      preHistory: null,
      createdAt: "2026-12-10T09:00:00Z",
      status: "STARTED",
      ownerId: "lector-1",
      participantCount: 3,
    });
    vi.mocked(roomService.getParticipants).mockResolvedValue([
      {
        id: "participant-1",
        userId: "lector-1",
        firstname: "Inge",
        lastname: "Maes",
        joinedAt: "2026-12-10T09:00:00Z",
      },
      {
        id: "participant-2",
        userId: "cursist-1",
        firstname: "Levi",
        lastname: "Willems",
        joinedAt: "2026-12-10T09:01:00Z",
      },
      {
        id: "participant-3",
        userId: "cursist-2",
        firstname: "Noor",
        lastname: "Janssens",
        joinedAt: "2026-12-10T09:02:00Z",
      },
    ]);
    vi.mocked(roomService.getScenario).mockResolvedValue(undefined);
    vi.mocked(roomSimulationService.get).mockResolvedValue({
      scenario: {
        id: "scenario-1",
        name: "Ventikelfibrillatie na collaps",
        initialVitals: {
          heartRate: 75,
          spo2: 98,
          respRate: 16,
          etco2: 38,
          ampScale: 1,
          sysIbp: 120,
          diasIbp: 80,
          temperature: 36.8,
        },
      },
      status: "RUNNING",
      elapsedMillis: 0,
      vitals: {
        heartRate: 75,
        spo2: 98,
        respRate: 16,
        etco2: 38,
        ampScale: 1,
        sysIbp: 120,
        diasIbp: 80,
        temperature: 36.8,
      },
    });
    vi.mocked(scenarioService.get).mockResolvedValue(makeScenario());
    vi.mocked(scenarioService.evaluate).mockResolvedValue({
      id: "evaluation-1",
      scenarioId: "scenario-1",
      evaluatorId: "lector-1",
      participantId: "participant-2",
      evaluatedAt: "2026-12-10T09:05:00Z",
      results: [false, true],
    });
    vi.mocked(scenarioService.getEvaluation).mockResolvedValue(null);
    vi.mocked(scenarioService.addFeedbackItem).mockImplementation(
      async (_id, item) =>
        makeScenario("scenario-1", [...defaultFeedbackItems, item]),
    );
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.useRealTimers();
  });

  it("toont de feedback van het actieve scenario en laat een cursist kiezen", async () => {
    const { loadRoom, loadParticipants } = useRoom();
    await loadRoom("48K7QX");
    await loadParticipants("48K7QX");
    vi.mocked(roomService.getParticipants).mockClear();

    const wrapper = mount(FeedbackView, { props: { code: "48K7QX" } });
    await flushPromises();

    expect(wrapper.text()).toContain("Feedback geven");
    expect(wrapper.text()).toContain("Ventikelfibrillatie na collaps");
    expect(wrapper.text()).toContain("Juiste ritme herkend");
    const feedbackChoices = wrapper
      .findAll("button")
      .filter((button) =>
        button.attributes("aria-label")?.includes("Juiste ritme herkend"),
      );
    expect(
      feedbackChoices.map((button) => button.attributes("aria-label")),
    ).toEqual([
      "Behaald: Juiste ritme herkend",
      "Neutraal: Juiste ritme herkend",
      "Niet behaald: Juiste ritme herkend",
    ]);
    expect(feedbackChoices.map((button) => button.text())).toEqual([
      "✓",
      "-",
      "×",
    ]);
    expect(
      wrapper.get<HTMLSelectElement>('[aria-label="Cursist"]').element.value,
    ).toBe("participant-2");
    expect(
      wrapper
        .get('[aria-label="Cursist"]')
        .findAll("option")
        .map((option) => option.text()),
    ).toEqual(["Levi Willems", "Noor Janssens"]);
    expect(roomService.getParticipants).not.toHaveBeenCalled();

    const improveButton = wrapper
      .findAll("button")
      .find(
        (button) =>
          button.attributes("aria-label") ===
          "Niet behaald: Juiste ritme herkend",
      )!;
    await improveButton.trigger("click");
    expect(improveButton.attributes("aria-pressed")).toBe("true");

    const neutralButton = wrapper.find(
      '[aria-label="Neutraal: Juiste energie gekozen"]',
    );
    await neutralButton.trigger("click");
    expect(neutralButton.attributes("aria-pressed")).toBe("true");

    const learnerSelect = wrapper.get<HTMLSelectElement>(
      '[aria-label="Cursist"]',
    );
    await learnerSelect.setValue("participant-3");
    await flushPromises();
    await learnerSelect.setValue("participant-2");
    await flushPromises();
    expect(improveButton.attributes("aria-pressed")).toBe("true");

    await vi.waitFor(() => {
      expect(scenarioService.evaluate).toHaveBeenCalledWith("scenario-1", {
        roomCode: "48K7QX",
        participantId: "participant-2",
        results: [false, null],
      });
    });
    expect(scenarioService.evaluate).not.toHaveBeenCalledWith(
      "scenario-1",
      expect.objectContaining({ participantId: "participant-3" }),
    );

    wrapper.unmount();
  });

  it("flushes a pending autosave when the panel unmounts", async () => {
    const wrapper = mount(FeedbackView, { props: { code: "48K7QX" } });
    await flushPromises();

    await wrapper
      .get('[aria-label="Behaald: Juiste ritme herkend"]')
      .trigger("click");
    wrapper.unmount();

    expect(scenarioService.evaluate).toHaveBeenCalledWith("scenario-1", {
      roomCode: "48K7QX",
      participantId: "participant-2",
      results: [true, null],
    });
  });

  it("serializes saves and persists the latest choice during an in-flight request", async () => {
    vi.useFakeTimers();
    let resolveFirstSave!: (
      result: Awaited<ReturnType<typeof scenarioService.evaluate>>,
    ) => void;
    vi.mocked(scenarioService.evaluate).mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveFirstSave = resolve;
        }),
    );

    const wrapper = mount(FeedbackView, { props: { code: "48K7QX" } });
    await flushPromises();
    await wrapper
      .get('[aria-label="Behaald: Juiste ritme herkend"]')
      .trigger("click");
    await vi.advanceTimersByTimeAsync(300);
    await flushPromises();

    await wrapper
      .get('[aria-label="Niet behaald: Juiste energie gekozen"]')
      .trigger("click");
    await vi.advanceTimersByTimeAsync(300);
    resolveFirstSave({
      id: "evaluation-1",
      scenarioId: "scenario-1",
      evaluatorId: "lector-1",
      participantId: "participant-2",
      evaluatedAt: "2026-12-10T09:05:00Z",
      results: [true, null],
    });
    await flushPromises();

    expect(scenarioService.evaluate).toHaveBeenNthCalledWith(1, "scenario-1", {
      roomCode: "48K7QX",
      participantId: "participant-2",
      results: [true, null],
    });
    expect(scenarioService.evaluate).toHaveBeenNthCalledWith(2, "scenario-1", {
      roomCode: "48K7QX",
      participantId: "participant-2",
      results: [true, false],
    });

    wrapper.unmount();
    vi.useRealTimers();
  });

  it("verbergt de cursistkeuze wanneer er geen cursisten zijn", async () => {
    vi.mocked(roomService.getParticipants).mockResolvedValue([
      {
        id: "participant-1",
        userId: "lector-1",
        firstname: "Inge",
        lastname: "Maes",
        joinedAt: "2026-12-10T09:00:00Z",
      },
    ]);

    const wrapper = mount(FeedbackView, { props: { code: "48K7QX" } });
    await flushPromises();

    expect(wrapper.find('[aria-label="Cursist"]').exists()).toBe(false);
    expect(wrapper.text()).not.toContain("Geen cursisten");

    wrapper.unmount();
  });

  it("laadt eerder opgeslagen beoordelingen opnieuw per cursist", async () => {
    vi.mocked(scenarioService.getEvaluation).mockResolvedValue({
      id: "evaluation-1",
      scenarioId: "scenario-1",
      evaluatorId: "lector-1",
      participantId: "participant-2",
      evaluatedAt: "2026-12-10T09:05:00Z",
      results: [false, true],
    });

    const wrapper = mount(FeedbackView, { props: { code: "48K7QX" } });
    await flushPromises();

    expect(scenarioService.getEvaluation).toHaveBeenCalledWith(
      "scenario-1",
      "48K7QX",
      "participant-2",
    );
    expect(
      wrapper
        .get('[aria-label="Niet behaald: Juiste ritme herkend"]')
        .attributes("aria-pressed"),
    ).toBe("true");

    wrapper.unmount();
  });

  it("gebruikt het roomscenario wanneer de simulatiestatus geen scenario bevat", async () => {
    vi.mocked(roomSimulationService.get).mockResolvedValue({
      scenario: null,
      status: "READY",
      elapsedMillis: 0,
      vitals: {
        heartRate: 75,
        spo2: 98,
        respRate: 16,
        etco2: 38,
        ampScale: 1,
        sysIbp: 120,
        diasIbp: 80,
        temperature: 36.8,
      },
    });
    vi.mocked(roomService.getScenario).mockResolvedValue({
      id: "scenario-1",
      name: "Ventikelfibrillatie na collaps",
      initialVitals: {
        heartRate: 75,
        spo2: 98,
        respRate: 16,
        etco2: 38,
        ampScale: 1,
        sysIbp: 120,
        diasIbp: 80,
        temperature: 36.8,
      },
    });

    const wrapper = mount(FeedbackView, { props: { code: "48K7QX" } });
    await flushPromises();

    expect(roomService.getScenario).toHaveBeenCalledWith("48K7QX");
    expect(wrapper.text()).toContain("Juiste ritme herkend");
    expect(wrapper.find('[role="alert"]').exists()).toBe(false);

    wrapper.unmount();
  });

  it("voegt een nieuw feedbackitem blijvend toe aan het scenario", async () => {
    const wrapper = mount(FeedbackView, { props: { code: "48K7QX" } });
    await flushPromises();

    await wrapper
      .get('[aria-label="Behaald: Juiste ritme herkend"]')
      .trigger("click");
    await wrapper
      .get('[aria-label="Feedbackitems aanpassen"]')
      .trigger("click");
    await wrapper
      .get('[aria-label="Nieuw feedbackitem"]')
      .setValue("Cursist controleert omgeving");
    await wrapper.get("form").trigger("submit");
    await flushPromises();

    expect(scenarioService.addFeedbackItem).toHaveBeenCalledWith(
      "scenario-1",
      "Cursist controleert omgeving",
    );
    expect(scenarioService.evaluate).toHaveBeenCalledWith("scenario-1", {
      roomCode: "48K7QX",
      participantId: "participant-2",
      results: [true, null],
    });
    expect(wrapper.text()).toContain("Cursist controleert omgeving");
    expect(wrapper.text()).toContain(
      "Feedbackitem toegevoegd aan het scenario.",
    );

    wrapper.unmount();
  });

  it("synchronizes all result positions returned when multiple feedback items are added", async () => {
    vi.mocked(scenarioService.addFeedbackItem).mockResolvedValue(
      makeScenario("scenario-1", [
        "Juiste ritme herkend",
        "Juiste energie gekozen",
        "Item van een andere lector",
        "Cursist controleert omgeving",
      ]),
    );

    const wrapper = mount(FeedbackView, { props: { code: "48K7QX" } });
    await flushPromises();
    await wrapper
      .get('[aria-label="Feedbackitems aanpassen"]')
      .trigger("click");
    await wrapper
      .get('[aria-label="Nieuw feedbackitem"]')
      .setValue("Eigen feedbackitem");
    await wrapper.get("form").trigger("submit");
    await flushPromises();

    await wrapper
      .get('[aria-label="Behaald: Cursist controleert omgeving"]')
      .trigger("click");
    wrapper.unmount();

    expect(scenarioService.evaluate).toHaveBeenLastCalledWith("scenario-1", {
      roomCode: "48K7QX",
      participantId: "participant-2",
      results: [null, null, null, true],
    });
  });

  it("reloads feedback when the active scenario changes", async () => {
    vi.mocked(scenarioService.get).mockImplementation(async (id) =>
      makeScenario(
        id,
        id === "scenario-2" ? ["Nieuw criterium"] : defaultFeedbackItems,
      ),
    );

    const wrapper = mount(FeedbackView, {
      props: { code: "48K7QX", activeScenarioId: "scenario-1" },
    });
    await flushPromises();

    await wrapper.setProps({ activeScenarioId: "scenario-2" });
    await flushPromises();

    expect(wrapper.text()).toContain("Nieuw scenario");
    expect(wrapper.text()).toContain("Nieuw criterium");
    expect(scenarioService.get).toHaveBeenLastCalledWith("scenario-2");
    wrapper.unmount();
  });
});
