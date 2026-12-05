import { type TransactionType } from './transactionsApi';

export interface TransactionFilters {
  from?: string;
  to?: string;
  categoryIds: number[];
  accountIds: number[];
  type?: TransactionType;
  minAmount?: string;
  maxAmount?: string;
  q?: string;
}

export interface TransactionFilterErrors {
  dateRange?: string;
  minAmount?: string;
  maxAmount?: string;
  amountRange?: string;
  q?: string;
}

export const EMPTY_TRANSACTION_FILTERS: TransactionFilters = {
  categoryIds: [],
  accountIds: [],
};

export const MAX_SEARCH_QUERY_LENGTH = 100;

const ISO_DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;
const STRICT_FILTER_AMOUNT_PATTERN = /^\d+(?:\.\d{1,2})?$/;
const MAX_EXCLUSIVE_CENTS = 1_000_000_000_000n * 100n;

function parseIdList(searchParams: URLSearchParams, key: string): number[] {
  const values = searchParams.getAll(key);
  const seen = new Set<number>();
  const result: number[] = [];

  for (const raw of values) {
    for (const part of raw.split(',')) {
      const trimmed = part.trim();
      if (!/^\d+$/.test(trimmed)) {
        continue;
      }
      const parsed = Number(trimmed);
      if (Number.isSafeInteger(parsed) && parsed > 0 && !seen.has(parsed)) {
        seen.add(parsed);
        result.push(parsed);
      }
    }
  }
  return result;
}

function parseOptionalString(searchParams: URLSearchParams, key: string): string | undefined {
  const raw = searchParams.get(key);
  if (raw == null) {
    return undefined;
  }
  const trimmed = raw.trim();
  return trimmed.length > 0 ? trimmed : undefined;
}

function parseOptionalType(searchParams: URLSearchParams): TransactionType | undefined {
  const raw = parseOptionalString(searchParams, 'type');
  if (raw === 'EXPENSE' || raw === 'INCOME' || raw === 'TRANSFER') {
    return raw;
  }
  return undefined;
}

export function parseFiltersFromSearchParams(
  searchParams: URLSearchParams,
): TransactionFilters {
  return {
    from: parseOptionalString(searchParams, 'from'),
    to: parseOptionalString(searchParams, 'to'),
    categoryIds: parseIdList(searchParams, 'categoryIds'),
    accountIds: parseIdList(searchParams, 'accountIds'),
    type: parseOptionalType(searchParams),
    minAmount: parseOptionalString(searchParams, 'minAmount'),
    maxAmount: parseOptionalString(searchParams, 'maxAmount'),
    q: parseOptionalString(searchParams, 'q'),
  };
}

export function serializeFiltersToSearchParams(
  filters: TransactionFilters,
): URLSearchParams {
  const params = new URLSearchParams();
  if (filters.from?.trim()) {
    params.set('from', filters.from.trim());
  }
  if (filters.to?.trim()) {
    params.set('to', filters.to.trim());
  }
  if (filters.type) {
    params.set('type', filters.type);
  }
  if (filters.categoryIds.length > 0) {
    const uniqueSorted = Array.from(new Set(filters.categoryIds)).sort((a, b) => a - b);
    params.set('categoryIds', uniqueSorted.join(','));
  }
  if (filters.accountIds.length > 0) {
    const uniqueSorted = Array.from(new Set(filters.accountIds)).sort((a, b) => a - b);
    params.set('accountIds', uniqueSorted.join(','));
  }
  if (filters.minAmount?.trim()) {
    params.set('minAmount', filters.minAmount.trim());
  }
  if (filters.maxAmount?.trim()) {
    params.set('maxAmount', filters.maxAmount.trim());
  }
  if (filters.q?.trim()) {
    params.set('q', filters.q.trim());
  }
  return params;
}

function isValidIsoDate(value: string): boolean {
  if (!ISO_DATE_PATTERN.test(value)) {
    return false;
  }
  const [y = 0, m = 0, d = 0] = value.split('-').map(Number);
  const date = new Date(Date.UTC(y, m - 1, d));
  return (
    date.getUTCFullYear() === y &&
    date.getUTCMonth() === m - 1 &&
    date.getUTCDate() === d
  );
}

function parseAmountToCents(raw: string): bigint | null {
  const trimmed = raw.trim();
  if (!STRICT_FILTER_AMOUNT_PATTERN.test(trimmed)) {
    return null;
  }
  const [integerPart = '0', fractionPart = ''] = trimmed.split('.');
  const paddedFraction = fractionPart.padEnd(2, '0');
  const cents = BigInt(integerPart) * 100n + BigInt(paddedFraction);
  if (cents >= MAX_EXCLUSIVE_CENTS) {
    return null;
  }
  return cents;
}

export function validateTransactionFilters(
  filters: TransactionFilters,
): TransactionFilterErrors {
  const errors: TransactionFilterErrors = {};

  if (filters.from && !isValidIsoDate(filters.from)) {
    errors.dateRange = 'Ingresa una fecha inicial válida.';
  } else if (filters.to && !isValidIsoDate(filters.to)) {
    errors.dateRange = 'Ingresa una fecha final válida.';
  } else if (filters.from && filters.to && filters.from > filters.to) {
    errors.dateRange = 'La fecha inicial no puede ser mayor que la fecha final.';
  }

  let minCents: bigint | null = null;
  let maxCents: bigint | null = null;

  if (filters.minAmount?.trim()) {
    minCents = parseAmountToCents(filters.minAmount);
    if (minCents === null) {
      errors.minAmount =
        'Ingresa un monto mínimo válido (sin letras, negativos ni más de 2 decimales).';
    }
  }

  if (filters.maxAmount?.trim()) {
    maxCents = parseAmountToCents(filters.maxAmount);
    if (maxCents === null) {
      errors.maxAmount =
        'Ingresa un monto máximo válido (sin letras, negativos ni más de 2 decimales).';
    }
  }

  if (minCents !== null && maxCents !== null && minCents > maxCents) {
    errors.amountRange = 'El monto mínimo no puede ser mayor que el monto máximo.';
  }

  if (filters.q && filters.q.trim().length > MAX_SEARCH_QUERY_LENGTH) {
    errors.q = 'La búsqueda no puede superar los 100 caracteres.';
  }

  return errors;
}

export function hasFilterValidationErrors(errors: TransactionFilterErrors): boolean {
  return Boolean(
    errors.dateRange || errors.minAmount || errors.maxAmount || errors.amountRange || errors.q,
  );
}

export function getFirstFilterErrorMessage(errors: TransactionFilterErrors): string | null {
  return (
    errors.dateRange ??
    errors.minAmount ??
    errors.maxAmount ??
    errors.amountRange ??
    errors.q ??
    null
  );
}

export function hasActiveFilters(filters: TransactionFilters): boolean {
  return Boolean(
    filters.from ||
      filters.to ||
      filters.type ||
      filters.categoryIds.length > 0 ||
      filters.accountIds.length > 0 ||
      filters.minAmount ||
      filters.maxAmount,
  );
}

export function countActiveFilters(filters: TransactionFilters): number {
  let count = 0;
  if (filters.from) count += 1;
  if (filters.to) count += 1;
  if (filters.type) count += 1;
  count += filters.categoryIds.length;
  count += filters.accountIds.length;
  if (filters.minAmount) count += 1;
  if (filters.maxAmount) count += 1;
  return count;
}

export function buildTransactionsQueryParams(
  page: number,
  size: number,
  filters?: TransactionFilters,
): string {
  const params = new URLSearchParams();
  params.set('page', String(page));
  params.set('size', String(size));

  if (filters) {
    const filterParams = serializeFiltersToSearchParams(filters);
    filterParams.forEach((value, key) => {
      params.set(key, value);
    });
  }

  return params.toString();
}
