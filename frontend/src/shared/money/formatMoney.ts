import { type CurrencyCode } from '../../features/accounts/accountsApi';

export const MAX_MONEY_EXCLUSIVE_INTEGER_DIGITS = 12;

const COLOMBIAN_INPUT_PATTERN = /^\d[\d.]*(?:,\d*)?$/;
const NORMALIZED_DECIMAL_PATTERN = /^\d+(?:\.\d*)?$/;
const CURRENCY_PREFIX_PATTERN = /^(?:\$|COP|USD|EUR)\s*/i;

function hasNonZeroCents(amount: number | string, safeNumericValue: number): boolean {
  if (typeof amount === 'string') {
    const [, fraction = ''] = amount.trim().split('.');
    return /[1-9]/.test(fraction);
  }
  const scaled = Math.round(Math.abs(safeNumericValue) * 100);
  return scaled % 100 !== 0;
}

export function formatMoney(
  amount: number | string,
  currency: CurrencyCode = 'COP',
  locale = 'es-CO',
): string {
  const numericValue = typeof amount === 'number' ? amount : Number(amount.trim());
  const safeValue = Number.isFinite(numericValue) ? numericValue : 0;
  const fractionDigits =
    currency === 'COP' ? (hasNonZeroCents(amount, safeValue) ? 2 : 0) : 2;

  return new Intl.NumberFormat(locale, {
    style: 'currency',
    currency,
    minimumFractionDigits: fractionDigits,
    maximumFractionDigits: fractionDigits,
  }).format(safeValue);
}

export function formatThousandsSpanish(integerDigits: string): string {
  return integerDigits.replace(/\B(?=(\d{3})+(?!\d))/g, '.');
}

export function formatNormalizedMoneyForInput(normalized: string): string {
  const trimmed = normalized.trim();
  if (trimmed === '') {
    return '';
  }
  if (!NORMALIZED_DECIMAL_PATTERN.test(trimmed)) {
    return trimmed;
  }
  const hasDot = trimmed.includes('.');
  const [integerPart = '0', fractionPart = ''] = trimmed.split('.');
  const formattedInteger = formatThousandsSpanish(integerPart);
  return hasDot ? `${formattedInteger},${fractionPart}` : formattedInteger;
}

export function parseMoneyInput(raw: string): { display: string; normalized: string } {
  const trimmed = raw.trim();
  if (trimmed === '') {
    return { display: '', normalized: '' };
  }

  const withoutCurrency = trimmed.replace(CURRENCY_PREFIX_PATTERN, '').trim();
  const candidate =
    withoutCurrency.length > 0 && /^\d/.test(withoutCurrency) ? withoutCurrency : trimmed;

  if (
    !COLOMBIAN_INPUT_PATTERN.test(candidate) ||
    candidate.includes('..') ||
    candidate.includes('.,') ||
    candidate.endsWith('.')
  ) {
    return { display: raw, normalized: trimmed };
  }

  const hasComma = candidate.includes(',');
  const [rawInteger = '', rawFraction = ''] = candidate.split(',');
  const cleanInteger = rawInteger.replace(/\./g, '');
  if (!/^\d+$/.test(cleanInteger)) {
    return { display: raw, normalized: trimmed };
  }

  const formattedInteger = formatThousandsSpanish(cleanInteger);
  const display = hasComma ? `${formattedInteger},${rawFraction}` : formattedInteger;
  const normalized = hasComma ? `${cleanInteger}.${rawFraction}` : cleanInteger;
  return { display, normalized };
}
