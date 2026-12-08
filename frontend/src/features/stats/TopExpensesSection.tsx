import { useQuery } from '@tanstack/react-query';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { MoneyText } from '../../shared/money/MoneyText';
import { EmptyState } from '../../shared/ui/EmptyState';
import { type CurrencyCode } from '../accounts/accountsApi';
import { CategoryIcon } from '../categories/CategoryIcon';
import { useOptionalSettings } from '../settings/useSettings';
import { formatShortTransactionDate } from '../transactions/transactionDateFormat';
import {
  buildSingleCategoryTransactionsUrl,
  getTopExpenses,
  STATS_QUERY_KEY,
} from './statsApi';

interface TopExpensesSectionProps {
  month: string;
  periodStart: string;
  periodEnd: string;
  currency?: CurrencyCode;
  hasAccounts?: boolean;
}

function getTopExpensesErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return (
      error.apiError?.message ??
      'No pudimos cargar los mayores gastos del período. Intenta de nuevo.'
    );
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

export function TopExpensesSection({
  month,
  periodStart,
  periodEnd,
  currency,
  hasAccounts = true,
}: TopExpensesSectionProps) {
  const settings = useOptionalSettings();
  const resolvedCurrency = currency ?? settings?.mainCurrency ?? 'COP';
  const dateFormat = settings?.dateFormat ?? 'DD/MM/YYYY';
  const topExpensesQuery = useQuery({
    queryKey: [...STATS_QUERY_KEY, 'top-expenses', month],
    queryFn: () => getTopExpenses(month),
  });

  const data = topExpensesQuery.data;
  const topTransactions = data?.topTransactions ?? [];
  const topCategories = data?.topCategories ?? [];
  const isEmpty = topTransactions.length === 0 && topCategories.length === 0;

  return (
    <section aria-label="Mayores gastos" className="monei-card space-y-4 p-5">
      <div className="space-y-1">
        <h2 className="text-base font-bold tracking-tight text-monei-text">
          Mayores gastos
        </h2>
        <p className="text-xs text-monei-muted">
          Tus 5 gastos individuales y 5 categorías más altas del período (sin transferencias).
        </p>
      </div>

      {topExpensesQuery.isLoading ? (
        <div role="status" aria-live="polite" className="space-y-3">
          <div className="flex items-center gap-2.5">
            <span
              aria-hidden="true"
              className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
            />
            <p className="text-sm font-semibold text-monei-text">
              Cargando mayores gastos…
            </p>
          </div>
          <div className="space-y-2">
            <div aria-hidden="true" className="h-14 animate-pulse rounded-2xl bg-monei-elevated" />
            <div aria-hidden="true" className="h-14 animate-pulse rounded-2xl bg-monei-elevated" />
            <div aria-hidden="true" className="h-14 animate-pulse rounded-2xl bg-monei-elevated" />
          </div>
        </div>
      ) : topExpensesQuery.isError ? (
        <div
          role="alert"
          className="space-y-3 rounded-2xl border border-monei-expense/30 bg-monei-expense/10 p-4"
        >
          <p className="text-sm font-semibold text-monei-expense">
            No pudimos cargar los mayores gastos
          </p>
          <p className="text-xs text-monei-muted">
            {getTopExpensesErrorMessage(topExpensesQuery.error)}
          </p>
          <button
            type="button"
            onClick={() => void topExpensesQuery.refetch()}
            disabled={topExpensesQuery.isFetching}
            className="monei-btn-primary w-full px-4 py-2.5 text-sm"
          >
            {topExpensesQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
          </button>
        </div>
      ) : isEmpty ? (
        <EmptyState
          compact
          icon="stats"
          title="No hay gastos registrados en este período."
          description="Cuando registres gastos, verás aquí tus movimientos y categorías más altas."
          action={
            hasAccounts
              ? { label: 'Registrar mi primer movimiento', to: '/movimientos/nuevo' }
              : { label: 'Crear mi primera cuenta', to: '/cuentas' }
          }
        />
      ) : (
        <div className="space-y-5">
          <div className="space-y-2.5">
            <h3 className="text-xs font-semibold uppercase tracking-[0.14em] text-monei-muted">
              Mayores gastos individuales
            </h3>
            <ol aria-label="Mayores gastos individuales" className="space-y-2">
              {topTransactions.map((item, index) => {
                const categoryDisplay = item.categoryParentName
                  ? `${item.categoryParentName} › ${item.categoryName}`
                  : item.categoryName;
                const trimmedNote = item.note?.trim() ?? '';
                const primaryLabel = trimmedNote.length > 0 ? trimmedNote : categoryDisplay;
                const formattedDate = formatShortTransactionDate(item.occurredOn, dateFormat);
                const secondaryLabel =
                  trimmedNote.length > 0
                    ? `${categoryDisplay} · ${item.accountName} · ${formattedDate}`
                    : `${item.accountName} · ${formattedDate}`;

                return (
                  <li key={item.id}>
                    <Link
                      to={`/movimientos/${item.id}`}
                      className="flex min-h-11 items-center justify-between gap-3 rounded-2xl border border-monei-border bg-monei-elevated/60 px-3.5 py-2.5 transition hover:border-monei-border-strong hover:bg-monei-elevated focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                    >
                      <div className="flex min-w-0 items-center gap-3">
                        <span className="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-monei-border text-xs font-bold tabular-nums text-monei-muted">
                          {index + 1}
                        </span>
                        <span
                          aria-hidden="true"
                          className="inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-monei-border"
                          style={{
                            backgroundColor: `${item.categoryColor}22`,
                            color: item.categoryColor,
                          }}
                        >
                          <CategoryIcon icon={item.categoryIcon} className="h-4 w-4" />
                        </span>
                        <div className="min-w-0">
                          <p className="truncate text-sm font-semibold text-monei-text">
                            {primaryLabel}
                          </p>
                          <p className="truncate text-xs text-monei-muted">{secondaryLabel}</p>
                        </div>
                      </div>

                      <div className="flex shrink-0 items-center gap-2 text-right">
                        <MoneyText
                          as="span"
                          amount={item.amount}
                          currency={settings?.mainCurrency ?? item.currency}
                          type="EXPENSE"
                          className="text-sm font-bold"
                        />
                        <svg
                          aria-hidden="true"
                          viewBox="0 0 24 24"
                          fill="none"
                          stroke="currentColor"
                          strokeWidth={2}
                          strokeLinecap="round"
                          strokeLinejoin="round"
                          className="h-4 w-4 text-monei-muted"
                        >
                          <path d="m9 18 6-6-6-6" />
                        </svg>
                      </div>
                    </Link>
                  </li>
                );
              })}
            </ol>
          </div>

          <div className="space-y-2.5">
            <h3 className="text-xs font-semibold uppercase tracking-[0.14em] text-monei-muted">
              Categorías con más gasto
            </h3>
            <ol aria-label="Categorías con más gasto" className="space-y-2">
              {topCategories.map((item, index) => {
                const countLabel =
                  item.transactionCount === 1
                    ? '1 gasto'
                    : `${item.transactionCount} gastos`;

                return (
                  <li key={item.categoryId}>
                    <Link
                      to={buildSingleCategoryTransactionsUrl(
                        item.categoryId,
                        periodStart,
                        periodEnd,
                      )}
                      className="flex min-h-11 items-center justify-between gap-3 rounded-2xl border border-monei-border bg-monei-elevated/60 px-3.5 py-2.5 transition hover:border-monei-border-strong hover:bg-monei-elevated focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                    >
                      <div className="flex min-w-0 items-center gap-3">
                        <span className="inline-flex h-6 w-6 shrink-0 items-center justify-center rounded-full bg-monei-border text-xs font-bold tabular-nums text-monei-muted">
                          {index + 1}
                        </span>
                        <span
                          aria-hidden="true"
                          className="h-3.5 w-3.5 shrink-0 rounded-full"
                          style={{ backgroundColor: item.color }}
                        />
                        <div className="min-w-0">
                          <p className="truncate text-sm font-semibold text-monei-text">
                            {item.name}
                          </p>
                          <p className="truncate text-xs text-monei-muted">{countLabel}</p>
                        </div>
                      </div>

                      <div className="flex shrink-0 items-center gap-2 text-right">
                        <MoneyText
                          as="span"
                          amount={item.amount}
                          currency={resolvedCurrency}
                          type="NEUTRAL"
                          className="text-sm font-bold text-monei-text"
                        />
                        <svg
                          aria-hidden="true"
                          viewBox="0 0 24 24"
                          fill="none"
                          stroke="currentColor"
                          strokeWidth={2}
                          strokeLinecap="round"
                          strokeLinejoin="round"
                          className="h-4 w-4 text-monei-muted"
                        >
                          <path d="m9 18 6-6-6-6" />
                        </svg>
                      </div>
                    </Link>
                  </li>
                );
              })}
            </ol>
          </div>
        </div>
      )}
    </section>
  );
}
