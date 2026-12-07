import { describe, expect, it } from 'vitest';
import {
  formatIsoDate,
  formatPeriodRangeShort,
  getCurrentFinancialBogotaMonth,
  getPeriodForMonth,
} from './formatDate';

describe('formatDate (HU-8.2)', () => {
  it('formatea fechas ISO en DD/MM/YYYY, MM/DD/YYYY y YYYY-MM-DD', () => {
    expect(formatIsoDate('2026-12-05', 'DD/MM/YYYY')).toBe('05/12/2026');
    expect(formatIsoDate('2026-12-05', 'MM/DD/YYYY')).toBe('12/05/2026');
    expect(formatIsoDate('2026-12-05', 'YYYY-MM-DD')).toBe('2026-12-05');
    expect(formatIsoDate('invalida', 'DD/MM/YYYY')).toBe('invalida');
  });

  it('formatea el rango corto del período incluyendo cruce de año', () => {
    expect(formatPeriodRangeShort('2026-12-15', '2027-01-14')).toBe('15 dic – 14 ene');
    expect(formatPeriodRangeShort('2026-12-01', '2026-12-31')).toBe('1 dic – 31 dic');
  });

  it('calcula rangos para días de inicio 1, 15 y 28 incluyendo años bisiestos', () => {
    expect(getPeriodForMonth('2026-12', 1)).toEqual({
      periodStart: '2026-12-01',
      periodEnd: '2026-12-31',
    });
    expect(getPeriodForMonth('2026-12', 15)).toEqual({
      periodStart: '2026-12-15',
      periodEnd: '2027-01-14',
    });
    expect(getPeriodForMonth('2026-12', 28)).toEqual({
      periodStart: '2026-12-28',
      periodEnd: '2027-01-27',
    });
    expect(getPeriodForMonth('2024-02', 1)).toEqual({
      periodStart: '2024-02-01',
      periodEnd: '2024-02-29',
    });
    expect(getPeriodForMonth('2026-02', 1)).toEqual({
      periodStart: '2026-02-01',
      periodEnd: '2026-02-28',
    });
  });

  it('calcula el mes financiero vigente en America/Bogota según el día de inicio', () => {
    const dec10Bogota = new Date('2026-12-10T15:00:00Z');
    expect(getCurrentFinancialBogotaMonth(1, dec10Bogota)).toBe('2026-12');
    expect(getCurrentFinancialBogotaMonth(15, dec10Bogota)).toBe('2026-11');

    const dec15Bogota = new Date('2026-12-15T05:00:00Z');
    expect(getCurrentFinancialBogotaMonth(15, dec15Bogota)).toBe('2026-12');
  });
});
