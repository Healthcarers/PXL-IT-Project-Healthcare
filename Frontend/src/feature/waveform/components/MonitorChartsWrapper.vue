<script setup lang="ts">
import { computed } from 'vue'
import EcgPanel from './EcgPanel.vue'
import Etco2Panel from './Etco2Panel.vue'
import IbpPanel from './IbpPanel.vue'
import SpO2Panel from './SpO2Panel.vue'
import type { MonitorSettings } from '../../room/types/room'

const props = withDefaults(defineProps<{
  showDefibrillator?: boolean
  preview?: boolean
  settings: MonitorSettings
}>(), {
  showDefibrillator: false,
  preview: false,
})

const secondaryGraphCount = computed(() =>
  [props.settings.graphs.spo2, props.settings.graphs.etco2, props.settings.graphs.ibp]
    .filter(Boolean).length,
)
</script>

<template>
  <section class="flex min-h-0 flex-col gap-3.5">
    <EcgPanel
      v-show="props.settings.graphs.ecg"
      :preview="props.preview"
      :paused="!props.settings.graphs.ecg"
      class="flex-1"
      :style="{ flexGrow: 1 }"
    />

    <!-- Keep background waveforms mounted so switching back from defibrillator preserves their ring buffers. -->
    <div
      v-show="
        !props.showDefibrillator &&
        (props.settings.graphs.spo2 || props.settings.graphs.etco2 || props.settings.graphs.ibp)
      "
      data-testid="secondary-charts"
      class="flex min-h-0 flex-1 flex-col gap-3.5"
      :style="{ flexGrow: secondaryGraphCount }"
    >
      <SpO2Panel
        v-show="props.settings.graphs.spo2"
        :preview="props.preview"
        :paused="props.showDefibrillator || !props.settings.graphs.spo2"
        class="flex-1"
      />
      <Etco2Panel
        v-show="props.settings.graphs.etco2"
        :preview="props.preview"
        :paused="props.showDefibrillator || !props.settings.graphs.etco2"
        class="flex-1"
      />
      <IbpPanel
        v-show="props.settings.graphs.ibp"
        :preview="props.preview"
        :paused="props.showDefibrillator || !props.settings.graphs.ibp"
        class="flex-1"
      />
    </div>

    <div
      v-if="props.showDefibrillator"
      class="flex min-h-0 flex-[3] flex-col"
    >
      <slot name="defibrillator" />
    </div>
  </section>
</template>
