<script setup lang="ts">
import { computed } from "vue";
import { useChannelActive } from "../../../websocket/useChannelActive.ts";
import { useVitals } from "../../vitals/composable/useVitals";
import MonitorCard from "./MonitorCard.vue";

const props = withDefaults(defineProps<{ preview?: boolean }>(), {
  preview: false,
});

const { vitals } = useVitals();
const { active, toggle } = useChannelActive("respRate");
const isActive = computed(() => props.preview || active.value);

function handleToggle() {
  if (!props.preview) toggle();
}
</script>

<template>
  <MonitorCard label="AF" unit="/min" tone="white">
    <div
      :role="preview ? undefined : 'button'"
      :tabindex="preview ? undefined : 0"
      :aria-pressed="preview ? undefined : isActive"
      :aria-label="
        preview
          ? undefined
          : isActive
            ? 'Stop ademhalingsfrequentie'
            : 'Start ademhalingsfrequentie'
      "
      class="flex h-full items-center rounded-md outline-none transition-opacity focus-visible:ring-1 focus-visible:ring-inset focus-visible:ring-white/30"
      :class="{ 'cursor-pointer': !preview }"
      @click="handleToggle"
      @keydown.enter.prevent="handleToggle"
      @keydown.space.prevent="handleToggle"
    >
      <span
        class="font-extrabold leading-none tabular-nums text-white transition-opacity"
        :class="[
          preview ? 'text-[48px]' : 'text-[clamp(24px,4.5vh,64px)]',
          { 'opacity-[0.35]': !isActive },
        ]"
      >
        {{
          isActive && vitals?.respRate != null
            ? Math.round(vitals.respRate)
            : "--"
        }}
      </span>
    </div>
  </MonitorCard>
</template>
