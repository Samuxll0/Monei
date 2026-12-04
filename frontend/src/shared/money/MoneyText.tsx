import { type CurrencyCode } from '../../features/accounts/accountsApi';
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
      return 'text-red-700';
    case 'INCOME':
      return 'text-emerald-700';
    case 'TRANSFER':
      return 'text-slate-700';
    case 'BALANCE':
      return isNegative ? 'text-red-700' : 'text-slate-900';
    case 'NEUTRAL':
      return '';
  }
}

export function MoneyText({
  amount,
  currency = 'COP',
  locale = 'es-CO',
  type = 'NEUTRAL',
  as = 'span',
  className = '',
}: MoneyTextProps) {
  const numericValue = typeof amount === 'number' ? amount : Number(amount);
  const isNegative = Number.isFinite(numericValue) && numericValue < 0;
  const formatted = formatMoney(amount, currency, locale);
  const signedText =
    type === 'INCOME' ? `+${formatted}` : type === 'EXPENSE' ? `-${formatted}` : formatted;
  const toneClass = getToneClass(type, isNegative);
  const combinedClassName = `tabular-nums break-words ${toneClass} ${className}`.trim();

  if (as === 'p') {
    return <p className={combinedClassName}>{signedText}</p>;
  }
  return <span className={combinedClassName}>{signedText}</span>;
}
