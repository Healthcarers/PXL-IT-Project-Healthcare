// @vitest-environment happy-dom

import { flushPromises, mount } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import FeedbackView from "./FeedbackView.vue";
import { roomService } from "../../services/roomService";
import { roomSimulationService } from "../../services/roomSimulationService";
import { scenarioService } from "../../services/scenarioService";
import { useAuthStore } from "../../stores/Authstore";
import { useRoom } from "../../composables/useRoom";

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

vi.mock("../../services/roomService", () => ({
  roomService: {
    getByCode: vi.fn(),
    getParticipants: vi.fn(),
    getScenario: vi.fn(),
  },
}));

vi.mock("../../services/roomSimulationService", () => ({
  roomSimulationService: {
    get: vi.fn(),
  },
}));

vi.mock("../../services/scenarioService", () => ({
  scenarioService: {
    get: vi.fn(),
    evaluate: vi.fn(),
    getEvaluation: vi.fn(),
    addFeedbackItem: vi.fn(),
  },
}));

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
    vi.mocked(scenarioService.get).mockResolvedValue({
      id: "scenario-1",
      name: "Ventikelfibrillatie na collaps",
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
      feedbackItems: ["Juiste ritme herkend", "Juiste energie gekozen"],
      status: "PUBLISHED",
    });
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
      async (_id, item) => ({
        id: "scenario-1",
        name: "Ventikelfibrillatie na collaps",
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
        feedbackItems: [
          "Juiste ritme herkend",
          "Juiste energie gekozen",
          item,
        ],
        status: "PUBLISHED",
      }),
    );
  });

  afterEach(() => {
    vi.restoreAllMocks();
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
    expect(
      wrapper.get<HTMLSelectElement>('[aria-label="Cursist"]').element.value,
    ).toBe("participant-2");
    expect(
      wrapper.get('[aria-label="Cursist"]').findAll("option").map((option) => option.text()),
    ).toEqual(["Levi Willems", "Noor Janssens"]);
    expect(roomService.getParticipants).not.toHaveBeenCalled();

    const improveButton = wrapper.findAll("button")
      .find((button) => button.attributes("aria-label") === "Niet behaald: Juiste ritme herkend")!;
    await improveButton.trigger("click");
    expect(improveButton.attributes("aria-pressed")).toBe("true");

    const neutralButton = wrapper.find('[aria-label="Neutraal: Juiste energie gekozen"]');
    await neutralButton.trigger("click");
    expect(neutralButton.attributes("aria-pressed")).toBe("true");

    const learnerSelect = wrapper.get<HTMLSelectElement>('[aria-label="Cursist"]');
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

    wrapper.unmount();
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
      wrapper.get('[aria-label="Niet behaald: Juiste ritme herkend"]').attributes("aria-pressed"),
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

    await wrapper.get('[aria-label="Feedbackitems aanpassen"]').trigger("click");
    await wrapper.get('[aria-label="Nieuw feedbackitem"]').setValue("Cursist controleert omgeving");
    await wrapper.get("form").trigger("submit");
    await flushPromises();

    expect(scenarioService.addFeedbackItem).toHaveBeenCalledWith(
      "scenario-1",
      "Cursist controleert omgeving",
    );
    expect(wrapper.text()).toContain("Cursist controleert omgeving");
    expect(wrapper.text()).toContain("Feedbackitem toegevoegd aan het scenario.");

    wrapper.unmount();
  });

});
