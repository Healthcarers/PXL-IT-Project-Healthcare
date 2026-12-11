import { describe, expect, it } from 'vitest';
import {
  formatBloodPressure,
  formatTemperature,
  formatWholeVital,
} from './formatMonitorVital';

describe('formatMonitorVital', () => {
  describe('formatWholeVital', () => {
    it('returns placeholder for missing or non-finite values', () => {
      expect(formatWholeVital(null)).toBe('--');
      expect(formatWholeVital(undefined)).toBe('--');
      expect(formatWholeVital(Number.NaN)).toBe('--');
      expect(formatWholeVital(Number.POSITIVE_INFINITY)).toBe('--');
    });

    it('rounds ramping decimals to nearest whole number', () => {
      expect(formatWholeVital(75)).toBe('75');
      expect(formatWholeVital(75.5)).toBe('76');
      expect(formatWholeVital(97.8)).toBe('98');
      expect(formatWholeVital(97.2)).toBe('97');
      expect(formatWholeVital(38.4)).toBe('38');
      expect(formatWholeVital(38.6)).toBe('39');
    });

    it('preserves zero and avoids negative zero', () => {
      expect(formatWholeVital(0)).toBe('0');
      expect(formatWholeVital(-0)).toBe('0');
      expect(formatWholeVital(0.5)).toBe('1');
      expect(formatWholeVital(0.4)).toBe('0');
    });
  });

  describe('formatBloodPressure', () => {
    it('returns placeholder when either value is missing or non-finite', () => {
      expect(formatBloodPressure(null, 80)).toBe('--');
      expect(formatBloodPressure(120, undefined)).toBe('--');
      expect(formatBloodPressure(Number.NaN, 80)).toBe('--');
      expect(formatBloodPressure(120, Number.POSITIVE_INFINITY)).toBe('--');
    });

    it('formats systolic and diastolic as whole numbers', () => {
      expect(formatBloodPressure(120, 80)).toBe('120/80');
      expect(formatBloodPressure(120.4, 79.6)).toBe('120/80');
      expect(formatBloodPressure(119.5, 80.5)).toBe('120/81');
      expect(formatBloodPressure(0, 0)).toBe('0/0');
    });
  });

  describe('formatTemperature', () => {
    it('returns placeholder for missing or non-finite values', () => {
      expect(formatTemperature(null)).toBe('--');
      expect(formatTemperature(undefined)).toBe('--');
      expect(formatTemperature(Number.NaN)).toBe('--');
      expect(formatTemperature(Number.POSITIVE_INFINITY)).toBe('--');
    });

    it('snaps temperatures to 0.5 steps and always keeps one decimal place (.0 or .5)', () => {
      expect(formatTemperature(36)).toBe('36.0');
      expect(formatTemperature(36.5)).toBe('36.5');
      expect(formatTemperature(36.52)).toBe('36.5');
      expect(formatTemperature(36.74)).toBe('36.5');
      expect(formatTemperature(36.75)).toBe('37.0');
      expect(formatTemperature(36.76)).toBe('37.0');
      expect(formatTemperature(37.24)).toBe('37.0');
      expect(formatTemperature(37.25)).toBe('37.5');
      expect(formatTemperature(38.2)).toBe('38.0');
      expect(formatTemperature(38.3)).toBe('38.5');
      expect(formatTemperature(0)).toBe('0.0');
    });
  });
});
