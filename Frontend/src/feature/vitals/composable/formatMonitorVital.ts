export function formatWholeVital(value: number | null | undefined): string {
  if (value == null || !Number.isFinite(value)) return '--';
  return String(Math.round(value) || 0);
}

export function formatBloodPressure(
  sys: number | null | undefined,
  dias: number | null | undefined,
): string {
  if (
    sys == null ||
    dias == null ||
    !Number.isFinite(sys) ||
    !Number.isFinite(dias)
  ) {
    return '--';
  }
  return `${Math.round(sys) || 0}/${Math.round(dias) || 0}`;
}

export function formatTemperature(value: number | null | undefined): string {
  if (value == null || !Number.isFinite(value)) return '--';
  const snapped = Math.round(value * 2) / 2;
  return (snapped || 0).toFixed(1);
}
