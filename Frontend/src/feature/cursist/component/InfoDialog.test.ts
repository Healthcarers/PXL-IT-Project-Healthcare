import { beforeEach, describe, expect, it } from "vitest";
import { mount } from "@vue/test-utils";
import { createPinia, setActivePinia } from "pinia";
import InfoDialog from "./InfoDialog.vue";
import { useRoomStore } from "../../room/stores/roomStore";
import type { Room } from "../../room/types/room";

const room: Room = {
  id: "room-1",
  code: "ABC123",
  name: "Testroom",
  description: "Een beschrijving van de room.",
  preHistory: "De patiënt heeft klachten sinds gisteren.",
  createdAt: "2026-12-17T10:00:00",
  status: "STARTED",
  ownerId: "host-1",
  participantCount: 2,
};

describe("InfoDialog", () => {
  beforeEach(() => {
    setActivePinia(createPinia());
  });

  it("toont de beschrijving en voorgeschiedenis van de huidige room", () => {
    useRoomStore().setRoom(room);

    const wrapper = mount(InfoDialog, { props: { open: true } });

    expect(wrapper.text()).toContain("Een beschrijving van de room.");
    expect(wrapper.text()).toContain(
      "De patiënt heeft klachten sinds gisteren.",
    );
    wrapper.unmount();
  });

  it("toont een melding wanneer roominformatie ontbreekt", () => {
    useRoomStore().setRoom({
      ...room,
      description: null,
      preHistory: null,
    });

    const wrapper = mount(InfoDialog, { props: { open: true } });

    expect(wrapper.text()).toContain("Geen beschrijving beschikbaar.");
    expect(wrapper.text()).toContain("Geen voorgeschiedenis beschikbaar.");
    wrapper.unmount();
  });
});
