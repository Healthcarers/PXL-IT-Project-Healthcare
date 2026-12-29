<script setup lang="ts">
import MonitorChartsWrapper from "./MonitorChartsWrapper.vue";
import HeartRateCard from "./HeartRateCard.vue";
import SpO2Card from "./SpO2Card.vue";
import Etco2Card from "./Etco2Card.vue";
import IbpCard from "./IbpCard.vue";
import TemperatureCard from "./TemperatureCard.vue";
import RespirationRateCard from "./RespirationRateCard.vue";
import type { MonitorLayout } from "../../room/types/room";

withDefaults(defineProps<{
  preview?: boolean;
  showDefibrillator?: boolean;
  layout?: MonitorLayout;
}>(), {
  preview: false,
  showDefibrillator: false,
  layout: "STANDARD_4_GRAPHS",
});
</script>

<template>
  <main
      class="grid min-h-0 flex-1 gap-3 overflow-hidden overscroll-contain p-3 box-border bg-[#050506] text-white sm:p-4 lg:gap-5 lg:p-5"
      :class="
        layout === 'MONITOR_WITH_CONTROLS'
          ? 'grid-cols-[minmax(0,1fr)_clamp(140px,20vw,220px)] lg:grid-cols-[minmax(0,1fr)_clamp(140px,16vw,220px)_clamp(220px,24vw,300px)]'
          : 'grid-cols-[minmax(0,1fr)_clamp(180px,22vw,300px)]'
      "
  >
    <MonitorChartsWrapper
        class="min-h-0"
        :preview="preview"
        :show-defibrillator="!preview && showDefibrillator"
        :graph-count="layout === 'THREE_GRAPHS' ? 3 : 4"
    >
      <template #defibrillator>
        <slot name="defibrillator" />
      </template>
    </MonitorChartsWrapper>

    <section class="flex min-h-0 flex-col gap-2.5 overflow-y-auto [&>*]:min-h-[88px] [&>*]:flex-1">
      <HeartRateCard :preview="preview" />
      <SpO2Card :preview="preview" />
      <Etco2Card :preview="preview" />
      <IbpCard :preview="preview" />
      <TemperatureCard :preview="preview" />
      <RespirationRateCard :preview="preview" />
    </section>
    <section
      v-if="layout === 'MONITOR_WITH_CONTROLS'"
      class="col-span-2 flex min-h-[min(45vh,360px)] min-w-0 flex-col lg:col-span-1"
      aria-label="Bedieningspaneel"
    >
      <slot name="defibrillator" />
    </section>
  </main>
</template>