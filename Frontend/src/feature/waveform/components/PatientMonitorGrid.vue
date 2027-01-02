<script setup lang="ts">
import MonitorChartsWrapper from "./MonitorChartsWrapper.vue";
import HeartRateCard from "./HeartRateCard.vue";
import SpO2Card from "./SpO2Card.vue";
import Etco2Card from "./Etco2Card.vue";
import IbpCard from "./IbpCard.vue";
import TemperatureCard from "./TemperatureCard.vue";
import RespirationRateCard from "./RespirationRateCard.vue";
import type { MonitorSettings } from "../../room/types/room";

const props = defineProps<{
  preview?: boolean;
  showDefibrillator?: boolean;
  settings: MonitorSettings;
}>();
</script>

<template>
  <main
      class="grid min-h-0 flex-1 gap-3 overflow-hidden overscroll-contain p-3 box-border bg-[#050506] text-white sm:p-4 lg:gap-5 lg:p-5"
      :class="
        props.settings.showControlsPanel
          ? 'grid-cols-[minmax(0,1fr)_clamp(140px,20vw,220px)] lg:grid-cols-[minmax(0,1fr)_clamp(140px,16vw,220px)_clamp(220px,24vw,300px)]'
          : 'grid-cols-[minmax(0,1fr)_clamp(180px,22vw,300px)]'
      "
  >
    <MonitorChartsWrapper
        class="min-h-0"
        :preview="props.preview"
        :show-defibrillator="
          !props.preview &&
          props.showDefibrillator &&
          !props.settings.showControlsPanel
        "
        :settings="props.settings"
    >
      <template #defibrillator>
        <slot name="defibrillator" />
      </template>
    </MonitorChartsWrapper>

    <section class="flex min-h-0 flex-col gap-2.5 overflow-y-auto [&>*]:min-h-[88px] [&>*]:flex-1">
      <HeartRateCard
        v-if="props.settings.graphs.ecg && props.settings.numericValues.ecg"
        :preview="props.preview"
      />
      <SpO2Card
        v-if="props.settings.graphs.spo2 && props.settings.numericValues.spo2"
        :preview="props.preview"
      />
      <Etco2Card
        v-if="props.settings.graphs.etco2 && props.settings.numericValues.etco2"
        :preview="props.preview"
      />
      <IbpCard
        v-if="props.settings.graphs.ibp && props.settings.numericValues.ibp"
        :preview="props.preview"
      />
      <TemperatureCard :preview="props.preview" />
      <RespirationRateCard :preview="props.preview" />
    </section>
    <section
      v-if="props.settings.showControlsPanel"
      class="col-span-2 flex min-h-[min(45vh,360px)] min-w-0 flex-col lg:col-span-1"
      aria-label="Bedieningspaneel"
    >
      <slot name="defibrillator" />
    </section>
  </main>
</template>