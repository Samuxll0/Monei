import { apiFetch } from '../../shared/api/httpClient';
import { type CurrencyCode } from '../accounts/accountsApi';

export const STATS_QUERY_KEY = ['stats'] as const;

export interface MonthlySummaryResponse {
  periodStart: string;
  periodEnd: string;
  income: number;
  expense: number;
  balance: number;
  currency: CurrencyCode;
}

export interface ExpenseByCategoryItem {
  categoryId: number | null;
  categoryIds: number[];
  name: string;
  color: string;
  amount: number;
  percentage: number;
}

export interface MonthlyTrendItem {
  month: string;
  income: number;
  expense: number;
}

export interface CategoryComparisonItem {
  categoryId: number;
  name: string;
  color: string;
  current: number;
  previous: number;
  differenceAmount: number;
  differencePercentage: number | null;
}

export interface PeriodComparisonTotal {
  current: number;
  previous: number;
  differenceAmount: number;
  differencePercentage: number | null;
}

export interface PeriodComparisonResponse {
  currentMonth: string;
  previousMonth: string;
  categories: CategoryComparisonItem[];
  total: PeriodComparisonTotal;
}

export interface TopExpenseTransactionItem {
  id: number;
  amount: number;
  currency: CurrencyCode;
  occurredOn: string;
  note: string | null;
  categoryId: number;
  categoryName: string;
  categoryColor: string;
  categoryIcon: string;
  categoryParentName: string | null;
  accountId: number;
  accountName: string;
}

export interface TopExpenseCategoryItem {
  categoryId: number;
  name: string;
  color: string;
  icon: string;
  amount: number;
  transactionCount: number;
}

export interface TopExpensesResponse {
  topTransactions: TopExpenseTransactionItem[];
  topCategories: TopExpenseCategoryItem[];
}

const SHORT_MONTH_LABELS_ES = [
  'Ene',
  'Feb',
  'Mar',
  'Abr',
  'May',
  'Jun',
  'Jul',
  'Ago',
  'Sep',
  'Oct',
  'Nov',
  'Dic',
] as const;

function parseYearMonth(yearMonth: string): { year: number; month: number } {
  const match = /^(\d{4})-(\d{2})$/.exec(yearMonth.trim());
  if (!match) {
    return { year: 2026, month: 1 };
  }
  return {
    year: Number(match[1]),
    month: Number(match[2]),
  };
}

export function getCurrentBogotaMonth(referenceDate: Date = new Date()): string {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Bogota',
    year: 'numeric',
    month: '2-digit',
  }).formatToParts(referenceDate);

  const year = parts.find((part) => part.type === 'year')?.value ?? '2026';
  const month = parts.find((part) => part.type === 'month')?.value ?? '01';
  return `${year}-${month}`;
}

export function shiftYearMonth(yearMonth: string, deltaMonths: number): string {
  const { year, month } = parseYearMonth(yearMonth);
  const shifted = new Date(Date.UTC(year, month - 1 + deltaMonths, 1));
  const targetYear = shifted.getUTCFullYear();
  const targetMonth = String(shifted.getUTCMonth() + 1).padStart(2, '0');
  return `${targetYear}-${targetMonth}`;
}

export function compareYearMonths(first: string, second: string): number {
  if (first < second) {
    return -1;
  }
  if (first > second) {
    return 1;
  }
  return 0;
}

export function formatMonthLabel(yearMonth: string): string {
  const { year, month } = parseYearMonth(yearMonth);
  const utcMidMonth = new Date(Date.UTC(year, month - 1, 15));
  const formatted = new Intl.DateTimeFormat('es-CO', {
    month: 'long',
    year: 'numeric',
    timeZone: 'UTC',
  }).format(utcMidMonth);

  return formatted.charAt(0).toUpperCase() + formatted.slice(1);
}

function formatIsoToShort(isoDate: string): string {
  const match = /^(\d{4})-(\d{2})-(\d{2})$/.exec(isoDate.trim());
  if (!match) {
    return isoDate;
  }
  return `${match[3]}/${match[2]}/${match[1]}`;
}

export function formatPeriodRange(periodStart: string, periodEnd: string): string {
  return `${formatIsoToShort(periodStart)} – ${formatIsoToShort(periodEnd)}`;
}

export async function getMonthlySummary(month?: string): Promise<MonthlySummaryResponse> {
  const path = month
    ? `/api/v1/stats/summary?month=${encodeURIComponent(month)}`
    : '/api/v1/stats/summary';
  return apiFetch<MonthlySummaryResponse>(path);
}

export async function getExpensesByCategory(month?: string): Promise<ExpenseByCategoryItem[]> {
  const path = month
    ? `/api/v1/stats/expenses-by-category?month=${encodeURIComponent(month)}`
    : '/api/v1/stats/expenses-by-category';
  return apiFetch<ExpenseByCategoryItem[]>(path);
}

export async function getMonthlyTrend(month?: string): Promise<MonthlyTrendItem[]> {
  const path = month
    ? `/api/v1/stats/monthly-trend?month=${encodeURIComponent(month)}`
    : '/api/v1/stats/monthly-trend';
  return apiFetch<MonthlyTrendItem[]>(path);
}

export async function getPeriodComparison(month?: string): Promise<PeriodComparisonResponse> {
  const path = month
    ? `/api/v1/stats/comparison?month=${encodeURIComponent(month)}`
    : '/api/v1/stats/comparison';
  return apiFetch<PeriodComparisonResponse>(path);
}

export async function getTopExpenses(month?: string): Promise<TopExpensesResponse> {
  const path = month
    ? `/api/v1/stats/top-expenses?month=${encodeURIComponent(month)}`
    : '/api/v1/stats/top-expenses';
  return apiFetch<TopExpensesResponse>(path);
}

export function formatSignedPercentage(percentage: number, locale = 'es-CO'): string {
  const safe = Number.isFinite(percentage) ? percentage : 0;
  const formatted = new Intl.NumberFormat(locale, {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  }).format(Math.abs(safe));
  if (safe > 0) {
    return `+${formatted} %`;
  }
  if (safe < 0) {
    return `-${formatted} %`;
  }
  return `${formatted} %`;
}

export function formatShortMonthLabel(yearMonth: string): string {
  const { month } = parseYearMonth(yearMonth);
  return SHORT_MONTH_LABELS_ES[month - 1] ?? yearMonth;
}

export function formatCompactAxisValue(value: number, locale = 'es-CO'): string {
  if (!Number.isFinite(value) || value === 0) {
    return '0';
  }
  return new Intl.NumberFormat(locale, {
    notation: 'compact',
    maximumFractionDigits: 1,
  }).format(value);
}

export function formatPercentage(percentage: number, locale = 'es-CO'): string {
  const safe = Number.isFinite(percentage) ? percentage : 0;
  const formatted = new Intl.NumberFormat(locale, {
    minimumFractionDigits: 1,
    maximumFractionDigits: 1,
  }).format(safe);
  return `${formatted} %`;
}

export function buildCategoryTransactionsUrl(
  item: ExpenseByCategoryItem,
  periodStart: string,
  periodEnd: string,
): string {
  const params = new URLSearchParams();
  const ids =
    item.categoryIds.length > 0
      ? item.categoryIds
      : item.categoryId !== null
        ? [item.categoryId]
        : [];
  if (ids.length > 0) {
    params.set('categoryIds', ids.join(','));
  }
  params.set('from', periodStart);
  params.set('to', periodEnd);
  return `/movimientos?${params.toString()}`;
}

export function buildSingleCategoryTransactionsUrl(
  categoryId: number,
  periodStart: string,
  periodEnd: string,
): string {
  const params = new URLSearchParams();
  params.set('categoryIds', String(categoryId));
  params.set('from', periodStart);
  params.set('to', periodEnd);
  return `/movimientos?${params.toString()}`;
}

export function getCalendarPeriodForMonth(yearMonth: string): {
  periodStart: string;
  periodEnd: string;
} {
  const { year, month } = parseYearMonth(yearMonth);
  const lastDay = new Date(Date.UTC(year, month, 0)).getUTCDate();
  const mm = String(month).padStart(2, '0');
  const dd = String(lastDay).padStart(2, '0');
  return {
    periodStart: `${year}-${mm}-01`,
    periodEnd: `${year}-${mm}-${dd}`,
  };
}
