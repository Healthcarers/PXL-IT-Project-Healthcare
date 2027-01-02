<script setup lang="ts">
import EcgPanel from './EcgPanel.vue'
import Etco2Panel from './Etco2Panel.vue'
import IbpPanel from './IbpPanel.vue'
import SpO2Panel from './SpO2Panel.vue'
import type { MonitorSettings } from '../../room/types/room'

withDefaults(defineProps<{
  showDefibrillator?: boolean
  preview?: boolean
  settings: MonitorSettings
}>(), {
  showDefibrillator: false,
  preview: false,
})
</script>

<template>
  <section class="flex min-h-0 flex-col gap-3.5">
    <EcgPanel
      v-show="settings.graphs.ecg"
      :preview="preview"
      :paused="!settings.graphs.ecg"
      class="flex-1"
    />

    <!-- Keep background waveforms mounted so switching back from defibrillator preserves their ring buffers. -->
    <div
      v-show="
        !showDefibrillator &&
        (settings.graphs.spo2 || settings.graphs.etco2 || settings.graphs.ibp)
      "
      data-testid="secondary-charts"
      class="flex min-h-0 flex-[3] flex-col gap-3.5"
    >
      <SpO2Panel
        v-show="settings.graphs.spo2"
        :preview="preview"
        :paused="showDefibrillator || !settings.graphs.spo2"
        class="flex-1"
      />
      <Etco2Panel
        v-show="settings.graphs.etco2"
        :preview="preview"
        :paused="showDefibrillator || !settings.graphs.etco2"
        class="flex-1"
      />
      <IbpPanel
        v-show="settings.graphs.ibp"
        :preview="preview"
        :paused="showDefibrillator || !settings.graphs.ibp"
        class="flex-1"
      />
    </div>

    <div
      v-if="showDefibrillator"
      class="flex min-h-0 flex-[3] flex-col"
    >
      <slot name="defibrillator" />
    </div>
  </section>
</template>
