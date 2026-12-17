<script setup lang="ts">
import { computed } from "vue";
import { storeToRefs } from "pinia";
import { useDefibStore } from "../stores/defibStore.ts";
import EnergyDial from "./EnergyDial.vue";

const props = defineProps<{
  roomCode?: string;
}>();

const defibStore = useDefibStore();
const {
  selectedEnergy,
  chargeStatus,
  chargedEnergy,
  shockError,
  hasSelectedEnergy,
  isCharging,
  canCharge,
  canShock,
} = storeToRefs(defibStore);

async function handleShock() {
  await defibStore.deliverShock(props.roomCode);
}

const statusLabel = computed(() => {
  if (chargeStatus.value === "charging") {
    return "Status: aan het laden...";
  }
  if (chargeStatus.value === "charged") {
    return `Status: geladen (${chargedEnergy.value} J)`;
  }
  if (!hasSelectedEnergy.value) {
    return "Status: geen energie geselecteerd";
  }
  return "Status: niet geladen";
});
</script>

<template>
  <div
    class="flex min-h-0 flex-1 flex-col justify-between gap-4 rounded-xl border border-[#232327] bg-[#111113] px-5 py-4"
  >
    <div class="shrink-0">
      <h2 class="text-base font-bold tracking-[0.02em] text-white">
        Defibrillatie
      </h2>
    </div>

    <div class="flex min-h-0 flex-1 items-center py-2">
      <EnergyDial
        :model-value="selectedEnergy"
        @update:model-value="defibStore.setEnergy"
      />
    </div>

    <div class="shrink-0 space-y-3">
      <div class="space-y-1">
        <p
          data-testid="charge-status"
          class="text-sm font-medium"
          :class="
            chargeStatus === 'charged' ? 'text-[#facc15]' : 'text-[#d4d4d8]'
          "
        >
          {{ statusLabel }}
        </p>

        <p
          v-if="shockError"
          role="alert"
          data-testid="shock-error"
          class="text-xs font-medium text-[#fca5a5]"
        >
          {{ shockError }}
        </p>
      </div>

      <div class="grid grid-cols-2 gap-3">
        <button
          type="button"
          data-testid="charge-button"
          :disabled="!canCharge"
          class="min-h-12 touch-none select-none cursor-pointer rounded-xl bg-[#facc15] px-4 py-3 text-base font-extrabold tracking-wide text-[#111113] transition-colors hover:bg-[#fde047] disabled:cursor-not-allowed disabled:bg-[#facc15]/30 disabled:text-[#111113]/50"
          @click="defibStore.startCharge()"
        >
          {{ isCharging ? "LADEN..." : "LADEN" }}
        </button>

        <button
          type="button"
          data-testid="shock-button"
          :disabled="!canShock"
          class="min-h-12 touch-none select-none rounded-xl px-4 py-3 text-base font-extrabold tracking-wide transition-colors"
          :class="
            canShock
              ? 'cursor-pointer bg-[#ef4444] text-white shadow-[0_0_20px_rgba(239,68,68,0.75)] ring-2 ring-white hover:bg-[#dc2626]'
              : 'cursor-not-allowed bg-[#5c191b] text-white/45 opacity-75'
          "
          @click="handleShock"
        >
          SCHOK
        </button>
      </div>
    </div>
  </div>
</template>
