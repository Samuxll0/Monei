import { formatMonthLabel } from './statsApi';

interface MonthSelectorProps {
  month: string;
  canGoNext: boolean;
  periodRangeText?: string;
  onPrevious: () => void;
  onNext: () => void;
}

export function MonthSelector({
  month,
  canGoNext,
  periodRangeText,
  onPrevious,
  onNext,
}: MonthSelectorProps) {
  return (
    <section
      aria-label="Selector de mes"
      className="monei-card flex items-center justify-between gap-2 px-2.5 py-2"
    >
      <button
        type="button"
        onClick={onPrevious}
        aria-label="Mes anterior"
        className="inline-flex min-h-11 min-w-11 shrink-0 items-center justify-center rounded-2xl border border-monei-border-strong bg-monei-elevated text-monei-text transition hover:border-monei-border-strong hover:bg-monei-border focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
      >
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={2.2}
          strokeLinecap="round"
          strokeLinejoin="round"
          className="h-5 w-5"
        >
          <path d="m15 18-6-6 6-6" />
        </svg>
      </button>

      <div className="min-w-0 flex-1 text-center">
        <p className="truncate text-base font-bold tracking-tight text-monei-text">
          {formatMonthLabel(month)}
        </p>
        {periodRangeText ? (
          <p className="truncate text-xs text-monei-muted">{periodRangeText}</p>
        ) : null}
      </div>

      <button
        type="button"
        onClick={onNext}
        disabled={!canGoNext}
        aria-label="Mes siguiente"
        className="inline-flex min-h-11 min-w-11 shrink-0 items-center justify-center rounded-2xl border border-monei-border-strong bg-monei-elevated text-monei-text transition hover:border-monei-border-strong hover:bg-monei-border focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime disabled:cursor-not-allowed disabled:opacity-35"
      >
        <svg
          aria-hidden="true"
          viewBox="0 0 24 24"
          fill="none"
          stroke="currentColor"
          strokeWidth={2.2}
          strokeLinecap="round"
          strokeLinejoin="round"
          className="h-5 w-5"
        >
          <path d="m9 18 6-6-6-6" />
        </svg>
      </button>
    </section>
  );
}
