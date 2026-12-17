<script setup lang="ts">
import { RouterLink, useRoute } from "vue-router";
import { ref, watch } from "vue";
import InfoDialog from "./InfoDialog.vue";

const route = useRoute();
const openInfo = ref(false);
const emit = defineEmits<{
  "request-logout": [];
}>();

watch(
  () => route.name,
  (name) => {
    if (name !== "monitor") openInfo.value = false;
  },
);

function changeDialogState() {
  openInfo.value = !openInfo.value;
}
</script>

<template>
  <header class="shrink-0 bg-pxl-black text-pxl-white">
    <div
      class="mx-auto grid max-w-7xl grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 px-4 sm:px-8 md:grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)]"
    >
      <RouterLink
        :to="{ name: 'home' }"
        class="flex items-center gap-3 justify-self-start py-4 text-xs lg:text-sm"
      >
        <img
          src="../../../assets/pxl_logo.png"
          alt="PXL"
          class="h-6 w-auto object-contain"
        />
        <span class="border-l border-pxl-gold pl-3"
          >Virtuele monitor-defibrillator</span
        >
      </RouterLink>
      <nav
        aria-label="Cursistnavigatie"
        class="order-last col-span-2 flex justify-center gap-1 md:order-none md:col-span-1"
      >
        <RouterLink :to="{ name: 'home' }" class="app-nav-link"
          >Room joinen</RouterLink
        >
      </nav>
      <div class="flex items-center gap-2.5 justify-self-end">
        <button
          v-if="route.name === 'monitor'"
          type="button"
          aria-label="Informatie"
          :aria-expanded="openInfo"
          class="inline-flex size-7 cursor-pointer items-center justify-center rounded-full border border-pxl-gold font-serif text-lg font-bold leading-none shadow-sm transition-colors hover:bg-pxl-gold hover:text-pxl-black focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-pxl-gold focus-visible:ring-offset-2 focus-visible:ring-offset-pxl-black"
          :class="
            openInfo
              ? 'bg-pxl-gold text-pxl-black'
              : 'bg-pxl-gold/10 text-pxl-gold'
          "
          @click="changeDialogState"
        >
          <span aria-hidden="true">i</span>
        </button>
        <span class="rounded-full border border-pxl-gold px-3 py-1 text-xs">
          Cursist
        </span>
        <button
          type="button"
          class="rounded-full border border-white/75 px-3 py-1 text-xs hover:bg-white/10"
          @click="emit('request-logout')"
        >
          Uitloggen
        </button>
      </div>
    </div>
    <InfoDialog :open="openInfo" @close="openInfo = false" />
  </header>
</template>
