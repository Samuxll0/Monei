import { useEffect, useRef, useState } from 'react';
import { type CurrencyCode } from '../../features/accounts/accountsApi';
import { formatNormalizedMoneyForInput, parseMoneyInput } from './formatMoney';

interface MoneyInputProps {
  id: string;
  label: string;
  currency?: CurrencyCode;
  value: string;
  onChange: (normalizedValue: string) => void;
  onBlur?: () => void;
  error?: string;
  disabled?: boolean;
  autoFocus?: boolean;
  placeholder?: string;
}

export function MoneyInput({
  id,
  label,
  currency = 'COP',
  value,
  onChange,
  onBlur,
  error,
  disabled = false,
  autoFocus = false,
  placeholder = '0',
}: MoneyInputProps) {
  const [displayValue, setDisplayValue] = useState(() => formatNormalizedMoneyForInput(value));
  const lastEmittedRef = useRef<string>(value);

  useEffect(() => {
    if (value !== lastEmittedRef.current) {
      lastEmittedRef.current = value;
      setDisplayValue(formatNormalizedMoneyForInput(value));
    }
  }, [value]);

  const errorId = `${id}-error`;

  return (
    <div className="space-y-1.5">
      <label htmlFor={id} className="block text-sm font-medium text-slate-800">
        {label}
      </label>
      <div className="flex min-h-14 items-center gap-2 rounded-xl border border-slate-300 bg-white px-3.5 focus-within:border-teal-700 focus-within:ring-2 focus-within:ring-teal-700/20">
        <span className="shrink-0 rounded-md bg-slate-100 px-2 py-1 text-xs font-semibold text-slate-700">
          {currency}
        </span>
        <input
          id={id}
          type="text"
          inputMode="decimal"
          autoComplete="off"
          autoFocus={autoFocus}
          placeholder={placeholder}
          disabled={disabled}
          value={displayValue}
          onBlur={onBlur}
          aria-invalid={Boolean(error)}
          aria-describedby={error ? errorId : undefined}
          onChange={(event) => {
            const parsed = parseMoneyInput(event.target.value);
            lastEmittedRef.current = parsed.normalized;
            setDisplayValue(parsed.display);
            onChange(parsed.normalized);
          }}
          className="min-h-12 min-w-0 w-full bg-transparent text-right text-2xl font-bold tracking-tight tabular-nums text-slate-900 placeholder:text-slate-400 focus:outline-none disabled:opacity-60"
        />
      </div>
      {error ? (
        <p id={errorId} className="text-xs font-medium text-red-700">
          {error}
        </p>
      ) : null}
    </div>
  );
}
