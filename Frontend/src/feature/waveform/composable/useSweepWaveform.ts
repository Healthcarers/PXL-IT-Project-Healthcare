import { shallowRef, toValue, watch, type MaybeRefOrGetter } from "vue";
import { subscribeTopic } from "../../../websocket/stompClient.ts";
import type { WaveformChunk } from "../type/waveform.ts";
import { monitorTopic, useMonitorRoom } from "../../room/composable/useMonitorRoom";
import { createSweepBuffer } from "./sweepBuffer";

export interface SweepPoint {
  x: number;
  y: number | null;
}

export function useSweepWaveform(
  channel: string,
  windowMs: number,
  sampleRate: number,
  gapMs = 40,
  paused: MaybeRefOrGetter<boolean> = false,
) {
  const capacity = Math.round((windowMs * sampleRate) / 1000);
  const gapSamples = Math.round((gapMs * sampleRate) / 1000);

  const buffer = createSweepBuffer(capacity, sampleRate, gapSamples);
  const points = shallowRef<SweepPoint[]>([]);
  const cursorX = shallowRef(0);
  const room = useMonitorRoom();

  function syncOutput() {
    if (!buffer.hasSamples()) return;
    points.value = buffer.points();
    cursorX.value = buffer.cursorX();
  }

  watch(
    () => toValue(paused),
    (isPaused, wasPaused) => {
      if (!isPaused && wasPaused) {
        syncOutput();
      }
    },
  );

  watch(
    room,
    (code, _, onCleanup) => {
      buffer.reset();
      points.value = [];
      cursorX.value = 0;
      const unsubscribe = subscribeTopic<WaveformChunk>(
        monitorTopic(code, `waveform/${channel}`),
        (chunk) => {
          buffer.add(chunk.startIndex, chunk.samples);
          if (toValue(paused)) return;
          syncOutput();
        },
      );
      onCleanup(unsubscribe);
    },
    { immediate: true },
  );

  return { points, cursorX };
}
