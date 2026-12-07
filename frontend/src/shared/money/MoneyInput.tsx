import { useEffect, useRef, useState } from 'react';
import { type CurrencyCode } from '../../features/accounts/accountsApi';
import { useOptionalSettings } from '../../features/settings/useSettings';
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
  currency,
  value,
  onChange,
  onBlur,
  error,
  disabled = false,
  autoFocus = false,
  placeholder = '0',
}: MoneyInputProps) {
  const settings = useOptionalSettings();
  const resolvedCurrency = currency ?? settings?.mainCurrency ?? 'COP';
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
      <label htmlFor={id} className="block text-sm font-medium text-monei-muted">
        {label}
      </label>
      <div
        className={`flex min-h-14 items-center gap-2.5 rounded-2xl border bg-monei-elevated px-3.5 transition focus-within:border-monei-lime focus-within:ring-2 focus-within:ring-monei-lime/20 ${
          error ? 'border-monei-expense/70' : 'border-monei-border-strong'
        }`}
      >
        <span className="shrink-0 rounded-xl border border-monei-border bg-monei-surface px-2.5 py-1 text-xs font-semibold text-monei-lime">
          {resolvedCurrency}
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
          className="min-h-12 min-w-0 w-full bg-transparent text-right text-2xl font-bold tracking-tight tabular-nums text-monei-text placeholder:text-monei-muted/60 focus:outline-none disabled:opacity-60"
        />
      </div>
      {error ? (
        <p id={errorId} className="text-xs font-medium text-monei-expense">
          {error}
        </p>
      ) : null}
    </div>
  );
}
