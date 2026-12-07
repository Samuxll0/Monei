import { type CurrencyCode } from '../../features/accounts/accountsApi';
import { useOptionalSettings } from '../../features/settings/useSettings';
import { formatMoney } from './formatMoney';

export type MoneyTextType = 'EXPENSE' | 'INCOME' | 'TRANSFER' | 'BALANCE' | 'NEUTRAL';

interface MoneyTextProps {
  amount: number | string;
  currency?: CurrencyCode;
  locale?: string;
  type?: MoneyTextType;
  as?: 'span' | 'p';
  className?: string;
}

function getToneClass(type: MoneyTextType, isNegative: boolean): string {
  switch (type) {
    case 'EXPENSE':
      return 'text-red-700 monei-tone-expense';
    case 'INCOME':
      return 'text-emerald-700 monei-tone-income';
    case 'TRANSFER':
      return 'text-slate-700 monei-tone-neutral';
    case 'BALANCE':
      return isNegative
        ? 'text-red-700 monei-tone-expense'
        : 'text-slate-900 monei-tone-balance';
    case 'NEUTRAL':
      return '';
  }
}

export function MoneyText({
  amount,
  currency,
  locale = 'es-CO',
  type = 'NEUTRAL',
  as = 'span',
  className = '',
}: MoneyTextProps) {
  const settings = useOptionalSettings();
  const resolvedCurrency = currency ?? settings?.mainCurrency ?? 'COP';
  const numericValue = typeof amount === 'number' ? amount : Number(amount);
  const isNegative = Number.isFinite(numericValue) && numericValue < 0;
  const formatted = formatMoney(amount, resolvedCurrency, locale);
  const signedText =
    type === 'INCOME' ? `+${formatted}` : type === 'EXPENSE' ? `-${formatted}` : formatted;
  const toneClass = getToneClass(type, isNegative);
  const combinedClassName = `tabular-nums break-words ${toneClass} ${className}`.trim();

  if (as === 'p') {
    return <p className={combinedClassName}>{signedText}</p>;
  }
  return <span className={combinedClassName}>{signedText}</span>;
}
