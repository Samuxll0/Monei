import { useQuery } from '@tanstack/react-query';
import { ApiRequestError } from '../../shared/api/httpClient';
import { formatMoney } from '../../shared/money/formatMoney';
import { EmptyState } from '../../shared/ui/EmptyState';
import { type CurrencyCode } from '../accounts/accountsApi';
import {
  formatMonthLabel,
  formatShortMonthLabel,
  formatSignedPercentage,
  getPeriodComparison,
  STATS_QUERY_KEY,
} from './statsApi';

interface PeriodComparisonSectionProps {
  month: string;
  currency?: CurrencyCode;
  hasAccounts?: boolean;
}

interface ComparisonBadge {
  label: string;
  accessibleLabel: string;
  badgeClassName: string;
  amountClassName: string;
}

function getComparisonErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return (
      error.apiError?.message ??
      'No pudimos cargar el comparativo mensual. Intenta de nuevo.'
    );
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

function getComparisonBadge(
  differenceAmount: number,
  differencePercentage: number | null,
  previous: number,
  current: number,
  isTotal = false,
): ComparisonBadge {
  if (differencePercentage === null && previous === 0 && current > 0) {
    return {
      label: isTotal ? '↑ Sin gastos previos' : '↑ Nueva',
      accessibleLabel: isTotal
        ? 'Aumento de gasto sin gastos en el mes anterior'
        : 'Categoría nueva sin gastos en el mes anterior',
      badgeClassName: 'border-monei-expense/35 bg-monei-expense/15 text-monei-expense',
      amountClassName: 'text-monei-expense',
    };
  }

  if (differenceAmount < 0) {
    const pctText =
      differencePercentage !== null ? formatSignedPercentage(differencePercentage) : '-100,0 %';
    return {
      label: `↓ ${pctText}`,
      accessibleLabel: `Mejora: disminuyó ${pctText}`,
      badgeClassName: 'border-monei-income/35 bg-monei-income/15 text-monei-income',
      amountClassName: 'text-monei-income',
    };
  }

  if (differenceAmount > 0) {
    const pctText =
      differencePercentage !== null ? formatSignedPercentage(differencePercentage) : '+0,0 %';
    return {
      label: `↑ ${pctText}`,
      accessibleLabel: `Aumento de gasto: subió ${pctText}`,
      badgeClassName: 'border-monei-expense/35 bg-monei-expense/15 text-monei-expense',
      amountClassName: 'text-monei-expense',
    };
  }

  return {
    label: '= 0,0 %',
    accessibleLabel: 'Sin cambio respecto al mes anterior',
    badgeClassName: 'border-monei-border-strong bg-monei-elevated text-monei-muted',
    amountClassName: 'text-monei-muted',
  };
}

function formatSignedDifferenceMoney(amount: number, currency: CurrencyCode): string {
  if (amount > 0) {
    return `+${formatMoney(amount, currency)}`;
  }
  if (amount < 0) {
    return `-${formatMoney(Math.abs(amount), currency)}`;
  }
  return formatMoney(0, currency);
}

export function PeriodComparisonSection({
  month,
  currency = 'COP',
  hasAccounts = true,
}: PeriodComparisonSectionProps) {
  const comparisonQuery = useQuery({
    queryKey: [...STATS_QUERY_KEY, 'comparison', month],
    queryFn: () => getPeriodComparison(month),
  });

  const comparison = comparisonQuery.data;

  return (
    <section aria-label="Comparativo entre períodos" className="monei-card space-y-4 p-5">
      <div className="space-y-1">
        <h2 className="text-base font-bold tracking-tight text-monei-text">
          Comparativo mensual
        </h2>
        <p className="text-xs text-monei-muted">
          {comparison
            ? `${formatMonthLabel(comparison.currentMonth)} vs. ${formatMonthLabel(comparison.previousMonth).toLowerCase()} (solo gastos).`
            : 'Gasto por categoría frente al mes anterior (sin incluir transferencias).'}
        </p>
      </div>

      {comparisonQuery.isLoading ? (
        <div role="status" aria-live="polite" className="space-y-3">
          <div className="flex items-center gap-2.5">
            <span
              aria-hidden="true"
              className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
            />
            <p className="text-sm font-semibold text-monei-text">
              Cargando comparativo mensual…
            </p>
          </div>
          <div className="space-y-2">
            <div aria-hidden="true" className="h-16 animate-pulse rounded-2xl bg-monei-elevated" />
            <div aria-hidden="true" className="h-16 animate-pulse rounded-2xl bg-monei-elevated" />
            <div aria-hidden="true" className="h-16 animate-pulse rounded-2xl bg-monei-elevated" />
          </div>
        </div>
      ) : comparisonQuery.isError ? (
        <div
          role="alert"
          className="space-y-3 rounded-2xl border border-monei-expense/30 bg-monei-expense/10 p-4"
        >
          <p className="text-sm font-semibold text-monei-expense">
            No pudimos cargar el comparativo mensual
          </p>
          <p className="text-xs text-monei-muted">
            {getComparisonErrorMessage(comparisonQuery.error)}
          </p>
          <button
            type="button"
            onClick={() => void comparisonQuery.refetch()}
            disabled={comparisonQuery.isFetching}
            className="monei-btn-primary w-full px-4 py-2.5 text-sm"
          >
            {comparisonQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
          </button>
        </div>
      ) : !comparison || comparison.categories.length === 0 ? (
        <EmptyState
          compact
          icon="stats"
          title="No hay gastos registrados en ninguno de los dos meses para comparar."
          description="Cuando registres gastos en alguno de los dos períodos, verás aquí la variación por categoría."
          action={
            hasAccounts
              ? { label: 'Registrar mi primer movimiento', to: '/movimientos/nuevo' }
              : { label: 'Crear mi primera cuenta', to: '/cuentas' }
          }
        />
      ) : (
        (() => {
          const currentShort = formatShortMonthLabel(comparison.currentMonth);
          const previousShort = formatShortMonthLabel(comparison.previousMonth);
          const totalBadge = getComparisonBadge(
            comparison.total.differenceAmount,
            comparison.total.differencePercentage,
            comparison.total.previous,
            comparison.total.current,
            true,
          );

          return (
            <div className="space-y-3">
              <ul className="space-y-2" aria-label="Comparativo por categoría">
                {comparison.categories.map((item) => {
                  const badge = getComparisonBadge(
                    item.differenceAmount,
                    item.differencePercentage,
                    item.previous,
                    item.current,
                  );

                  return (
                    <li
                      key={item.categoryId}
                      className="rounded-2xl border border-monei-border bg-monei-elevated/60 px-3.5 py-3"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <div className="flex min-w-0 items-center gap-2.5">
                          <span
                            aria-hidden="true"
                            className="h-3 w-3 shrink-0 rounded-full"
                            style={{ backgroundColor: item.color }}
                          />
                          <span className="truncate text-sm font-semibold text-monei-text">
                            {item.name}
                          </span>
                        </div>
                        <span
                          aria-label={badge.accessibleLabel}
                          className={`inline-flex shrink-0 items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold tabular-nums ${badge.badgeClassName}`}
                        >
                          {badge.label}
                        </span>
                      </div>

                      <div className="mt-2 flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1 text-xs tabular-nums">
                        <span className="text-monei-muted">
                          {currentShort}:{' '}
                          <strong className="font-semibold text-monei-text">
                            {formatMoney(item.current, currency)}
                          </strong>{' '}
                          · {previousShort}: {formatMoney(item.previous, currency)}
                        </span>
                        <span className={`font-bold ${badge.amountClassName}`}>
                          {formatSignedDifferenceMoney(item.differenceAmount, currency)}
                        </span>
                      </div>
                    </li>
                  );
                })}
              </ul>

              <div
                aria-label="Total del comparativo"
                className="rounded-2xl border border-monei-border-strong bg-monei-elevated px-3.5 py-3"
              >
                <div className="flex items-center justify-between gap-2">
                  <span className="text-sm font-bold text-monei-text">Total del mes</span>
                  <span
                    aria-label={totalBadge.accessibleLabel}
                    className={`inline-flex shrink-0 items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold tabular-nums ${totalBadge.badgeClassName}`}
                  >
                    {totalBadge.label}
                  </span>
                </div>

                <div className="mt-2 flex flex-wrap items-baseline justify-between gap-x-3 gap-y-1 text-xs tabular-nums">
                  <span className="text-monei-muted">
                    {currentShort}:{' '}
                    <strong className="font-semibold text-monei-text">
                      {formatMoney(comparison.total.current, currency)}
                    </strong>{' '}
                    · {previousShort}: {formatMoney(comparison.total.previous, currency)}
                  </span>
                  <span className={`text-sm font-bold ${totalBadge.amountClassName}`}>
                    {formatSignedDifferenceMoney(comparison.total.differenceAmount, currency)}
                  </span>
                </div>
              </div>
            </div>
          );
        })()
      )}
    </section>
  );
}
