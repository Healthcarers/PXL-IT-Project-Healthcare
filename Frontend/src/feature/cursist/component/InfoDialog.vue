<script setup lang="ts">
import { onUnmounted, watch } from "vue";
import { useRoomStore } from "../../room/stores/roomStore";

const roomStore = useRoomStore();

const props = withDefaults(
  defineProps<{
    open: boolean;
  }>(),
  {
    open: false,
  },
);

const emit = defineEmits<{
  close: [];
}>();

function onKeydown(event: KeyboardEvent) {
  if (event.key === "Escape" && props.open) {
    emit("close");
  }
}

watch(
  () => props.open,
  (isOpen) => {
    if (isOpen) window.addEventListener("keydown", onKeydown);
    else window.removeEventListener("keydown", onKeydown);
  },
  { immediate: true },
);

onUnmounted(() => {
  window.removeEventListener("keydown", onKeydown);
});
</script>

<template>
  <div
    v-if="open"
    class="fixed inset-0 z-50 flex items-center justify-center bg-black/65 px-4"
    role="dialog"
    aria-modal="true"
    aria-labelledby="info-dialog-title"
    @click.self="emit('close')"
  >
    <div
      class="max-h-[85vh] w-full max-w-[440px] overflow-y-auto rounded-3xl bg-white p-7 text-[#0b0b0d] shadow-2xl sm:p-8"
    >
      <h2
        id="info-dialog-title"
        class="!m-0 text-2xl font-extrabold tracking-tight text-[#0b0b0d]"
      >
        Informatie
      </h2>
      <div class="mt-5 space-y-5">
        <section>
          <h3 class="text-sm font-bold text-[#0b0b0d]">Beschrijving</h3>
          <p
            class="mt-2 whitespace-pre-wrap break-words text-sm leading-relaxed text-[#52525b]"
          >
            {{
              roomStore.currentRoom?.description?.trim() ||
              "Geen beschrijving beschikbaar."
            }}
          </p>
        </section>
        <section>
          <h3 class="text-sm font-bold text-[#0b0b0d]">Voorgeschiedenis</h3>
          <p
            class="mt-2 whitespace-pre-wrap break-words text-sm leading-relaxed text-[#52525b]"
          >
            {{
              roomStore.currentRoom?.preHistory?.trim() ||
              "Geen voorgeschiedenis beschikbaar."
            }}
          </p>
        </section>
      </div>
      <div class="mt-7 flex justify-end">
        <button
          type="button"
          class="rounded-full bg-[#0b0b0d] px-6 py-2.5 text-sm font-semibold text-white transition hover:bg-[#232329]"
          @click="emit('close')"
        >
          Sluiten
        </button>
      </div>
    </div>
  </div>
</template>
