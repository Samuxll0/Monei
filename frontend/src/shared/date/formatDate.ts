import type { DateFormatOption } from '../../features/settings/settingsApi';

const ISO_DATE_PATTERN = /^(\d{4})-(\d{2})-(\d{2})$/;
const YEAR_MONTH_PATTERN = /^(\d{4})-(0[1-9]|1[0-2])$/;

function parseIsoDateParts(isoDate: string): { year: number; month: number; day: number } | null {
  const match = ISO_DATE_PATTERN.exec(isoDate.trim());
  if (!match) {
    return null;
  }
  const year = Number(match[1]);
  const month = Number(match[2]);
  const day = Number(match[3]);
  const utcDate = new Date(Date.UTC(year, month - 1, day));
  if (
    utcDate.getUTCFullYear() !== year ||
    utcDate.getUTCMonth() !== month - 1 ||
    utcDate.getUTCDate() !== day
  ) {
    return null;
  }
  return { year, month, day };
}

function parseYearMonthParts(yearMonth: string): { year: number; month: number } {
  const match = YEAR_MONTH_PATTERN.exec(yearMonth.trim());
  if (!match) {
    return { year: 2026, month: 1 };
  }
  return { year: Number(match[1]), month: Number(match[2]) };
}

export function formatIsoDate(
  isoDate: string,
  dateFormat: DateFormatOption = 'DD/MM/YYYY',
): string {
  const parsed = parseIsoDateParts(isoDate);
  if (!parsed) {
    return isoDate;
  }

  const utcDate = new Date(Date.UTC(parsed.year, parsed.month - 1, parsed.day));
  const parts = new Intl.DateTimeFormat('en-US', {
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    timeZone: 'UTC',
  }).formatToParts(utcDate);

  const day = parts.find((part) => part.type === 'day')?.value ?? String(parsed.day).padStart(2, '0');
  const month =
    parts.find((part) => part.type === 'month')?.value ?? String(parsed.month).padStart(2, '0');
  const year = parts.find((part) => part.type === 'year')?.value ?? String(parsed.year);

  switch (dateFormat) {
    case 'MM/DD/YYYY':
      return `${month}/${day}/${year}`;
    case 'YYYY-MM-DD':
      return `${year}-${month}-${day}`;
    case 'DD/MM/YYYY':
    default:
      return `${day}/${month}/${year}`;
  }
}

function formatShortDayMonthEs(isoDate: string): string {
  const parsed = parseIsoDateParts(isoDate);
  if (!parsed) {
    return isoDate;
  }
  const utcDate = new Date(Date.UTC(parsed.year, parsed.month - 1, parsed.day));
  const parts = new Intl.DateTimeFormat('es-CO', {
    day: 'numeric',
    month: 'short',
    timeZone: 'UTC',
  }).formatToParts(utcDate);

  const day = parts.find((part) => part.type === 'day')?.value ?? String(parsed.day);
  const rawMonth = parts.find((part) => part.type === 'month')?.value ?? '';
  const cleanMonth = rawMonth.replace(/\.$/, '').toLowerCase();
  return cleanMonth ? `${day} ${cleanMonth}` : day;
}

export function formatPeriodRangeShort(periodStart: string, periodEnd: string): string {
  return `${formatShortDayMonthEs(periodStart)} – ${formatShortDayMonthEs(periodEnd)}`;
}

export function normalizeMonthStartDay(monthStartDay?: number): number {
  if (
    typeof monthStartDay !== 'number' ||
    !Number.isInteger(monthStartDay) ||
    monthStartDay < 1 ||
    monthStartDay > 28
  ) {
    return 1;
  }
  return monthStartDay;
}

export function getPeriodForMonth(
  yearMonth: string,
  monthStartDay = 1,
): { periodStart: string; periodEnd: string } {
  const { year, month } = parseYearMonthParts(yearMonth);
  const startDay = normalizeMonthStartDay(monthStartDay);

  const startMm = String(month).padStart(2, '0');
  const startDd = String(startDay).padStart(2, '0');
  const periodStart = `${year}-${startMm}-${startDd}`;

  if (startDay === 1) {
    const lastDay = new Date(Date.UTC(year, month, 0)).getUTCDate();
    return {
      periodStart,
      periodEnd: `${year}-${startMm}-${String(lastDay).padStart(2, '0')}`,
    };
  }

  const nextMonthDate = new Date(Date.UTC(year, month, startDay - 1));
  const endYear = nextMonthDate.getUTCFullYear();
  const endMonth = String(nextMonthDate.getUTCMonth() + 1).padStart(2, '0');
  const endDay = String(nextMonthDate.getUTCDate()).padStart(2, '0');

  return {
    periodStart,
    periodEnd: `${endYear}-${endMonth}-${endDay}`,
  };
}

export function getCurrentFinancialBogotaMonth(
  monthStartDay = 1,
  referenceDate: Date = new Date(),
): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Bogota',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(referenceDate);

  const year = Number(parts.find((part) => part.type === 'year')?.value ?? '2026');
  const month = Number(parts.find((part) => part.type === 'month')?.value ?? '01');
  const day = Number(parts.find((part) => part.type === 'day')?.value ?? '01');
  const startDay = normalizeMonthStartDay(monthStartDay);

  const targetDate =
    day < startDay ? new Date(Date.UTC(year, month - 2, 1)) : new Date(Date.UTC(year, month - 1, 1));
  const targetYear = targetDate.getUTCFullYear();
  const targetMonth = String(targetDate.getUTCMonth() + 1).padStart(2, '0');
  return `${targetYear}-${targetMonth}`;
}
