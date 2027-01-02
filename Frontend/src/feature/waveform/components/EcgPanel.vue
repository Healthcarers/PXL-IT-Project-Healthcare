<script setup lang="ts">
import { computed } from "vue";
import { useSweepWaveform } from "../composable/useSweepWaveform.ts";
import SweepChart from "./SweepChart.vue";
import MonitorCard from "./MonitorCard.vue";
import { useChannelActive } from "../../../websocket/useChannelActive.ts";
import { useHeartbeatSound } from "../composable/useHeartbeatSound.ts";
import { useVitals } from "../../vitals/composable/useVitals";

const props = withDefaults(
  defineProps<{
    preview?: boolean;
    paused?: boolean;
  }>(),
  {
    preview: false,
    paused: false,
  },
);

const WINDOW_MS = 4000;
const SAMPLE_RATE = 250;

const { points, cursorX } = useSweepWaveform(
  "ecg",
  WINDOW_MS,
  SAMPLE_RATE,
  40,
  () => props.paused,
);
const { vitals } = useVitals();
const yMax = computed(() => Math.max(2, (vitals.value?.ampScale ?? 1) * 1.1));
const channel = useChannelActive("ecg");

const active = computed<boolean>({
  get: () => (props.preview ? true : channel.active.value),
  set: (value) => {
    if (!props.preview) {
      channel.active.value = value;
    }
  },
});

if (!props.preview) {
  useHeartbeatSound(() => props.paused);
}
</script>

<template>
  <MonitorCard label="ECG II" color="#22c55e" tone="green">
    <SweepChart
      v-model:active="active"
      :points="points"
      :cursor-x="cursorX"
      :window-ms="WINDOW_MS"
      :y-min="-1"
      :y-max="yMax"
      color="#22c55e"
      :show-cursor="true"
      :interactive="!preview"
    />
  </MonitorCard>
</template>
