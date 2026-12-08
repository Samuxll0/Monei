import { useQuery } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router-dom';
import { Cell, Pie, PieChart, ResponsiveContainer, Tooltip } from 'recharts';
import { ApiRequestError } from '../../shared/api/httpClient';
import { formatMoney } from '../../shared/money/formatMoney';
import { MoneyText } from '../../shared/money/MoneyText';
import { EmptyState } from '../../shared/ui/EmptyState';
import { type CurrencyCode } from '../accounts/accountsApi';
import {
  buildCategoryTransactionsUrl,
  type ExpenseByCategoryItem,
  formatPercentage,
  getExpensesByCategory,
  STATS_QUERY_KEY,
} from './statsApi';

interface ExpensesByCategorySectionProps {
  month: string;
  periodStart: string;
  periodEnd: string;
  currency?: CurrencyCode;
  hasAccounts?: boolean;
}

interface CategoryTooltipEntry {
  payload?: ExpenseByCategoryItem;
}

interface CategoryChartTooltipProps {
  active?: boolean;
  payload?: ReadonlyArray<CategoryTooltipEntry>;
  currency: CurrencyCode;
}

function getExpensesErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return (
      error.apiError?.message ??
      'No pudimos cargar los gastos por categoría. Intenta de nuevo.'
    );
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

function CategoryChartTooltip({ active, payload, currency }: CategoryChartTooltipProps) {
  if (!active || !payload || payload.length === 0) {
    return null;
  }
  const item = payload[0]?.payload;
  if (!item) {
    return null;
  }

  return (
    <div className="rounded-2xl border border-monei-border-strong bg-monei-elevated px-3 py-2 text-xs shadow-lg">
      <div className="flex items-center gap-2">
        <span
          aria-hidden="true"
          className="h-2.5 w-2.5 shrink-0 rounded-full"
          style={{ backgroundColor: item.color }}
        />
        <span className="font-semibold text-monei-text">{item.name}</span>
      </div>
      <p className="mt-1 font-bold tabular-nums text-monei-text">
        {formatMoney(item.amount, currency)} · {formatPercentage(item.percentage)}
      </p>
    </div>
  );
}

export function ExpensesByCategorySection({
  month,
  periodStart,
  periodEnd,
  currency = 'COP',
  hasAccounts = true,
}: ExpensesByCategorySectionProps) {
  const navigate = useNavigate();

  const expensesQuery = useQuery({
    queryKey: [...STATS_QUERY_KEY, 'expenses-by-category', month],
    queryFn: () => getExpensesByCategory(month),
  });

  const items = expensesQuery.data ?? [];

  return (
    <section aria-label="Gastos por categoría" className="monei-card space-y-4 p-5">
      <div className="space-y-1">
        <h2 className="text-base font-bold tracking-tight text-monei-text">
          Gastos por categoría
        </h2>
        {items.length > 0 ? (
          <p className="text-xs text-monei-muted">
            Toca una categoría para ver sus movimientos del período.
          </p>
        ) : null}
      </div>

      {expensesQuery.isLoading ? (
        <div role="status" aria-live="polite" className="space-y-4">
          <div className="flex items-center gap-2.5">
            <span
              aria-hidden="true"
              className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
            />
            <p className="text-sm font-semibold text-monei-text">
              Cargando gastos por categoría…
            </p>
          </div>
          <div className="flex justify-center py-2">
            <div
              aria-hidden="true"
              className="h-40 w-40 animate-pulse rounded-full border-[18px] border-monei-elevated bg-transparent"
            />
          </div>
          <div className="space-y-2">
            <div aria-hidden="true" className="h-12 animate-pulse rounded-2xl bg-monei-elevated" />
            <div aria-hidden="true" className="h-12 animate-pulse rounded-2xl bg-monei-elevated" />
          </div>
        </div>
      ) : expensesQuery.isError ? (
        <div role="alert" className="space-y-3 rounded-2xl border border-monei-expense/30 bg-monei-expense/10 p-4">
          <p className="text-sm font-semibold text-monei-expense">
            No pudimos cargar los gastos por categoría
          </p>
          <p className="text-xs text-monei-muted">
            {getExpensesErrorMessage(expensesQuery.error)}
          </p>
          <button
            type="button"
            onClick={() => void expensesQuery.refetch()}
            disabled={expensesQuery.isFetching}
            className="monei-btn-primary w-full px-4 py-2.5 text-sm"
          >
            {expensesQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
          </button>
        </div>
      ) : items.length === 0 ? (
        <EmptyState
          compact
          icon="stats"
          title="No hay gastos registrados en este período."
          description="Cuando registres gastos, verás aquí cómo se reparten por categoría."
          action={
            hasAccounts
              ? { label: 'Registrar mi primer movimiento', to: '/movimientos/nuevo' }
              : { label: 'Crear mi primera cuenta', to: '/cuentas' }
          }
        />
      ) : (
        <div className="space-y-4">
          <div aria-hidden="true" className="h-56 w-full">
            <ResponsiveContainer width="100%" height={224} minWidth={200} minHeight={200}>
              <PieChart>
                <Pie
                  data={items}
                  dataKey="amount"
                  nameKey="name"
                  cx="50%"
                  cy="50%"
                  innerRadius={58}
                  outerRadius={88}
                  paddingAngle={items.length > 1 ? 2 : 0}
                  stroke="none"
                  isAnimationActive={false}
                  onClick={(_, index) => {
                    const selected = items[index];
                    if (selected) {
                      navigate(buildCategoryTransactionsUrl(selected, periodStart, periodEnd));
                    }
                  }}
                >
                  {items.map((item) => (
                    <Cell
                      key={item.categoryId ?? 'resto'}
                      fill={item.color}
                      className="cursor-pointer outline-none"
                    />
                  ))}
                </Pie>
                <Tooltip
                  content={(props) => (
                    <CategoryChartTooltip
                      active={props.active}
                      payload={props.payload as ReadonlyArray<CategoryTooltipEntry> | undefined}
                      currency={currency}
                    />
                  )}
                />
              </PieChart>
            </ResponsiveContainer>
          </div>

          <ul className="space-y-2">
            {items.map((item) => {
              const targetUrl = buildCategoryTransactionsUrl(item, periodStart, periodEnd);
              return (
                <li key={item.categoryId ?? 'resto'}>
                  <Link
                    to={targetUrl}
                    className="flex min-h-11 items-center justify-between gap-3 rounded-2xl border border-monei-border bg-monei-elevated/60 px-3.5 py-2.5 transition hover:border-monei-border-strong hover:bg-monei-elevated focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                  >
                    <div className="flex min-w-0 items-center gap-3">
                      <span
                        aria-hidden="true"
                        className="h-3.5 w-3.5 shrink-0 rounded-full"
                        style={{ backgroundColor: item.color }}
                      />
                      <span className="truncate text-sm font-semibold text-monei-text">
                        {item.name}
                      </span>
                    </div>

                    <div className="flex shrink-0 items-center gap-2.5 text-right">
                      <div>
                        <MoneyText
                          as="span"
                          amount={item.amount}
                          currency={currency}
                          type="NEUTRAL"
                          className="block text-sm font-bold text-monei-text"
                        />
                        <span className="block text-xs font-medium tabular-nums text-monei-muted">
                          {formatPercentage(item.percentage)}
                        </span>
                      </div>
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
          </ul>
        </div>
      )}
    </section>
  );
}
