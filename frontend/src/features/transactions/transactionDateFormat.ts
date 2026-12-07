import { formatIsoDate } from '../../shared/date/formatDate';
import type { DateFormatOption } from '../settings/settingsApi';
import { getTodayBogotaDate, type TransactionItem } from './transactionsApi';

export interface TransactionDayGroup {
  date: string;
  heading: string;
  items: TransactionItem[];
}

interface ParsedIsoDate {
  year: number;
  month: number;
  day: number;
}

function parseIsoDate(isoDate: string): ParsedIsoDate | null {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(isoDate.trim());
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

function shiftIsoDate(isoDate: string, days: number): string | null {
  const parsed = parseIsoDate(isoDate);
  if (!parsed) {
    return null;
  }
  const shifted = new Date(Date.UTC(parsed.year, parsed.month - 1, parsed.day + days));
  const y = shifted.getUTCFullYear();
  const m = String(shifted.getUTCMonth() + 1).padStart(2, '0');
  const d = String(shifted.getUTCDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

function capitalizeFirst(value: string): string {
  if (!value) {
    return value;
  }
  return value.charAt(0).toUpperCase() + value.slice(1);
}

export function formatShortTransactionDate(
  isoDate: string,
  dateFormat: DateFormatOption = 'DD/MM/YYYY',
): string {
  return formatIsoDate(isoDate, dateFormat);
}

export function formatDayHeading(
  isoDate: string,
  todayBogota: string = getTodayBogotaDate(),
): string {
  const parsed = parseIsoDate(isoDate);
  if (!parsed) {
    return isoDate;
  }
  const utcDate = new Date(Date.UTC(parsed.year, parsed.month - 1, parsed.day));
  const yesterdayBogota = shiftIsoDate(todayBogota, -1);

  if (isoDate === todayBogota) {
    const shortFormatted = new Intl.DateTimeFormat('es-CO', {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
      timeZone: 'UTC',
    }).format(utcDate);
    return `Hoy · ${shortFormatted}`;
  }

  if (yesterdayBogota !== null && isoDate === yesterdayBogota) {
    const shortFormatted = new Intl.DateTimeFormat('es-CO', {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
      timeZone: 'UTC',
    }).format(utcDate);
    return `Ayer · ${shortFormatted}`;
  }

  const fullFormatted = new Intl.DateTimeFormat('es-CO', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  }).format(utcDate);

  return capitalizeFirst(fullFormatted);
}

export function deduplicateTransactionsById(items: TransactionItem[]): TransactionItem[] {
  const seen = new Set<number>();
  const unique: TransactionItem[] = [];
  for (const item of items) {
    if (!seen.has(item.id)) {
      seen.add(item.id);
      unique.push(item);
    }
  }
  return unique;
}

export function groupTransactionsByDate(
  items: TransactionItem[],
  todayBogota: string = getTodayBogotaDate(),
): TransactionDayGroup[] {
  const groupsByDate = new Map<string, TransactionDayGroup>();
  for (const item of items) {
    const existing = groupsByDate.get(item.occurredOn);
    if (existing) {
      existing.items.push(item);
    } else {
      groupsByDate.set(item.occurredOn, {
        date: item.occurredOn,
        heading: formatDayHeading(item.occurredOn, todayBogota),
        items: [item],
      });
    }
  }
  return Array.from(groupsByDate.values());
}
