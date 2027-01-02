<script setup lang="ts">
import { onMounted, ref, watch } from "vue";
import type {
  EcgLeadKey,
  TwelveLeadEcgCapture,
} from "../../room/services/roomSimulationService.ts";

const props = defineProps<{
  capture: TwelveLeadEcgCapture;
}>();

const canvasRef = ref<HTMLCanvasElement | null>(null);

// Standard clinical ECG paper geometry (25 mm/s, 10 mm/mV)
const PX_PER_MM = 5;
const PAPER_SPEED_MM_PER_SEC = 25;
const GAIN_MM_PER_MV = 10;

const MARGIN_LEFT_MM = 5;
const CAL_PREFIX_MM = 10; // 1 mm flat + 5 mm (200 ms) 1 mV pulse + 4 mm flat
const STRIP_WIDTH_MM = 250; // 10.0 s * 25 mm/s
const MARGIN_RIGHT_MM = 5;
const TOTAL_WIDTH_MM =
  MARGIN_LEFT_MM + CAL_PREFIX_MM + STRIP_WIDTH_MM + MARGIN_RIGHT_MM; // 270 mm (54 major boxes)

const ROW_BASELINES_MM = [20, 45, 70, 95, 120] as const;
const TOTAL_HEIGHT_MM = 135; // 27 major boxes

const FOUR_BY_THREE_ROWS: readonly (readonly EcgLeadKey[])[] = [
  ["I", "aVR", "V1", "V4"],
  ["II", "aVL", "V2", "V5"],
  ["III", "aVF", "V3", "V6"],
];

const RHYTHM_STRIPS: readonly EcgLeadKey[] = ["V1", "II"];

function drawGrid(ctx: CanvasRenderingContext2D) {
  const widthPx = TOTAL_WIDTH_MM * PX_PER_MM;
  const heightPx = TOTAL_HEIGHT_MM * PX_PER_MM;

  ctx.fillStyle = "#fffaf9";
  ctx.fillRect(0, 0, widthPx, heightPx);

  // 1 mm minor grid lines
  ctx.beginPath();
  ctx.strokeStyle = "rgba(220, 76, 92, 0.18)";
  ctx.lineWidth = 0.6;
  for (let xMm = 0; xMm <= TOTAL_WIDTH_MM; xMm += 1) {
    if (xMm % 5 === 0) continue;
    const x = xMm * PX_PER_MM;
    ctx.moveTo(x, 0);
    ctx.lineTo(x, heightPx);
  }
  for (let yMm = 0; yMm <= TOTAL_HEIGHT_MM; yMm += 1) {
    if (yMm % 5 === 0) continue;
    const y = yMm * PX_PER_MM;
    ctx.moveTo(0, y);
    ctx.lineTo(widthPx, y);
  }
  ctx.stroke();

  // 5 mm major grid lines
  ctx.beginPath();
  ctx.strokeStyle = "rgba(208, 56, 74, 0.42)";
  ctx.lineWidth = 1.05;
  for (let xMm = 0; xMm <= TOTAL_WIDTH_MM; xMm += 5) {
    const x = xMm * PX_PER_MM;
    ctx.moveTo(x, 0);
    ctx.lineTo(x, heightPx);
  }
  for (let yMm = 0; yMm <= TOTAL_HEIGHT_MM; yMm += 5) {
    const y = yMm * PX_PER_MM;
    ctx.moveTo(0, y);
    ctx.lineTo(widthPx, y);
  }
  ctx.stroke();
}

function drawCalibrationPulse(ctx: CanvasRenderingContext2D, baselineMm: number) {
  const x0 = MARGIN_LEFT_MM * PX_PER_MM;
  const yBase = baselineMm * PX_PER_MM;
  const yTop = (baselineMm - GAIN_MM_PER_MV) * PX_PER_MM;

  ctx.beginPath();
  ctx.strokeStyle = "#111827";
  ctx.lineWidth = 1.35;
  ctx.lineJoin = "miter";
  ctx.moveTo(x0, yBase);
  ctx.lineTo(x0 + 1 * PX_PER_MM, yBase);
  ctx.lineTo(x0 + 1 * PX_PER_MM, yTop);
  ctx.lineTo(x0 + 6 * PX_PER_MM, yTop);
  ctx.lineTo(x0 + 6 * PX_PER_MM, yBase);
  ctx.lineTo((MARGIN_LEFT_MM + CAL_PREFIX_MM) * PX_PER_MM, yBase);
  ctx.stroke();
}

function drawLeadSegment(
  ctx: CanvasRenderingContext2D,
  samples: number[],
  sampleRate: number,
  startSec: number,
  endSec: number,
  baselineMm: number,
) {
  if (!samples || samples.length === 0) return;

  const startIdx = Math.max(0, Math.floor(startSec * sampleRate));
  const endIdx = Math.min(samples.length - 1, Math.floor(endSec * sampleRate));
  if (endIdx <= startIdx) return;

  const traceOriginXMm = MARGIN_LEFT_MM + CAL_PREFIX_MM;

  ctx.beginPath();
  ctx.strokeStyle = "#111827";
  ctx.lineWidth = 1.35;
  ctx.lineJoin = "round";
  ctx.lineCap = "round";

  for (let i = startIdx; i <= endIdx; i++) {
    const tSec = i / sampleRate;
    const xPx = (traceOriginXMm + tSec * PAPER_SPEED_MM_PER_SEC) * PX_PER_MM;
    const mV = samples[i] ?? 0;
    const yPx = (baselineMm - mV * GAIN_MM_PER_MV) * PX_PER_MM;
    if (i === startIdx) {
      ctx.moveTo(xPx, yPx);
    } else {
      ctx.lineTo(xPx, yPx);
    }
  }
  ctx.stroke();
}

function drawLeadLabel(
  ctx: CanvasRenderingContext2D,
  label: string,
  startSec: number,
  baselineMm: number,
) {
  const xPx =
    (MARGIN_LEFT_MM + CAL_PREFIX_MM + startSec * PAPER_SPEED_MM_PER_SEC + 1.5) *
    PX_PER_MM;
  const yPx = (baselineMm + 6.5) * PX_PER_MM;

  ctx.font = "700 13px ui-serif, Georgia, Cambria, serif";
  ctx.fillStyle = "#111827";
  ctx.textBaseline = "middle";
  ctx.fillText(label, xPx, yPx);
}

function drawColumnTick(
  ctx: CanvasRenderingContext2D,
  sec: number,
  baselineMm: number,
) {
  const xPx =
    (MARGIN_LEFT_MM + CAL_PREFIX_MM + sec * PAPER_SPEED_MM_PER_SEC) * PX_PER_MM;
  ctx.beginPath();
  ctx.strokeStyle = "#111827";
  ctx.lineWidth = 1.1;
  ctx.moveTo(xPx, (baselineMm - 2.5) * PX_PER_MM);
  ctx.lineTo(xPx, (baselineMm + 2.5) * PX_PER_MM);
  ctx.stroke();
}

function render() {
  const canvas = canvasRef.value;
  if (!canvas) return;
  const ctx = canvas.getContext("2d");
  if (!ctx) return;

  const dpr = typeof window !== "undefined" ? window.devicePixelRatio || 1 : 1;
  const logicalWidth = TOTAL_WIDTH_MM * PX_PER_MM;
  const logicalHeight = TOTAL_HEIGHT_MM * PX_PER_MM;

  canvas.width = Math.round(logicalWidth * dpr);
  canvas.height = Math.round(logicalHeight * dpr);
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

  drawGrid(ctx);

  const { leads, sampleRate, durationSeconds } = props.capture;
  const segmentSec = durationSeconds / 4;

  // Rows 0..2: standard 4x3 clinical lead columns
  FOUR_BY_THREE_ROWS.forEach((rowLeads, rowIndex) => {
    const baselineMm = ROW_BASELINES_MM[rowIndex]!;
    drawCalibrationPulse(ctx, baselineMm);

    rowLeads.forEach((leadKey, colIndex) => {
      const startSec = colIndex * segmentSec;
      const endSec = (colIndex + 1) * segmentSec;
      if (colIndex > 0) {
        drawColumnTick(ctx, startSec, baselineMm);
      }
      drawLeadSegment(
        ctx,
        leads[leadKey],
        sampleRate,
        startSec,
        endSec,
        baselineMm,
      );
      drawLeadLabel(ctx, leadKey, startSec, baselineMm);
    });
  });

  // Rows 3..4: full 10-second rhythm strips (V1, II)
  RHYTHM_STRIPS.forEach((leadKey, stripIndex) => {
    const baselineMm = ROW_BASELINES_MM[3 + stripIndex]!;
    drawCalibrationPulse(ctx, baselineMm);
    drawLeadSegment(
      ctx,
      leads[leadKey],
      sampleRate,
      0,
      durationSeconds,
      baselineMm,
    );
    drawLeadLabel(ctx, leadKey, 0, baselineMm);
  });
}

function toPngDataUrl(): string | null {
  return canvasRef.value ? canvasRef.value.toDataURL("image/png") : null;
}

defineExpose({ toPngDataUrl });

onMounted(render);
watch(() => props.capture, render, { deep: false });
</script>

<template>
  <div class="overflow-x-auto rounded-lg border border-[#2a2a32] bg-[#fffaf9]">
    <canvas
      ref="canvasRef"
      data-testid="twelve-lead-canvas"
      aria-label="12-lead ECG uitdraai"
      class="block h-auto w-full min-w-[820px]"
    />
  </div>
</template>
