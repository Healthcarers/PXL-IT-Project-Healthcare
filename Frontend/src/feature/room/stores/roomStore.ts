import { defineStore } from "pinia";
import { ref } from "vue";
import type { Room, RoomParticipant } from "../types/room";

export const useRoomStore = defineStore("room", () => {
  const currentRoom = ref<Room | null>(null);
  const participants = ref<RoomParticipant[]>([]);

  function setRoom(room: Room) {
    if (currentRoom.value?.id !== room.id) participants.value = [];
    currentRoom.value = room;
  }

  function clearRoom() {
    currentRoom.value = null;
    participants.value = [];
  }

  return {
    currentRoom,
    participants,
    setRoom,
    clearRoom,
  };
});
