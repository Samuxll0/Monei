import { useQuery } from '@tanstack/react-query';
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts';
import { ApiRequestError } from '../../shared/api/httpClient';
import { formatMoney } from '../../shared/money/formatMoney';
import { EmptyState } from '../../shared/ui/EmptyState';
import { type CurrencyCode } from '../accounts/accountsApi';
import {
  formatCompactAxisValue,
  formatMonthLabel,
  formatShortMonthLabel,
  getMonthlyTrend,
  type MonthlyTrendItem,
  STATS_QUERY_KEY,
} from './statsApi';

interface MonthlyTrendSectionProps {
  month: string;
  currency?: CurrencyCode;
  hasAccounts?: boolean;
}

interface MonthlyTrendChartRow extends MonthlyTrendItem {
  shortLabel: string;
}

interface TrendTooltipEntry {
  payload?: MonthlyTrendChartRow;
}

interface TrendChartTooltipProps {
  active?: boolean;
  payload?: ReadonlyArray<TrendTooltipEntry>;
  currency: CurrencyCode;
}

function getTrendErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return (
      error.apiError?.message ??
      'No pudimos cargar la tendencia mensual. Intenta de nuevo.'
    );
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

function TrendChartTooltip({ active, payload, currency }: TrendChartTooltipProps) {
  if (!active || !payload || payload.length === 0) {
    return null;
  }
  const item = payload[0]?.payload;
  if (!item) {
    return null;
  }

  return (
    <div className="rounded-2xl border border-monei-border-strong bg-monei-elevated px-3 py-2 text-xs shadow-lg">
      <p className="font-semibold text-monei-text">{formatMonthLabel(item.month)}</p>
      <div className="mt-1.5 space-y-1 tabular-nums">
        <div className="flex items-center justify-between gap-3">
          <span className="flex items-center gap-1.5 text-monei-muted">
            <span aria-hidden="true" className="h-2 w-2 rounded-full bg-monei-income" />
            Ingresos
          </span>
          <span className="font-bold text-monei-income">
            {formatMoney(item.income, currency)}
          </span>
        </div>
        <div className="flex items-center justify-between gap-3">
          <span className="flex items-center gap-1.5 text-monei-muted">
            <span aria-hidden="true" className="h-2 w-2 rounded-full bg-monei-expense" />
            Gastos
          </span>
          <span className="font-bold text-monei-expense">
            {formatMoney(item.expense, currency)}
          </span>
        </div>
      </div>
    </div>
  );
}

export function MonthlyTrendSection({
  month,
  currency = 'COP',
  hasAccounts = true,
}: MonthlyTrendSectionProps) {
  const trendQuery = useQuery({
    queryKey: [...STATS_QUERY_KEY, 'monthly-trend', month],
    queryFn: () => getMonthlyTrend(month),
  });

  const items = trendQuery.data ?? [];
  const chartData: MonthlyTrendChartRow[] = items.map((item) => ({
    ...item,
    shortLabel: formatShortMonthLabel(item.month),
  }));
  const hasAnyMovement = chartData.some((item) => item.income > 0 || item.expense > 0);

  return (
    <section aria-label="Ingresos vs. gastos por mes" className="monei-card space-y-4 p-5">
      <div className="space-y-1">
        <h2 className="text-base font-bold tracking-tight text-monei-text">
          Ingresos vs. gastos
        </h2>
        <p className="text-xs text-monei-muted">
          Últimos 6 meses (sin incluir transferencias).
        </p>
      </div>

      {trendQuery.isLoading ? (
        <div role="status" aria-live="polite" className="space-y-4">
          <div className="flex items-center gap-2.5">
            <span
              aria-hidden="true"
              className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
            />
            <p className="text-sm font-semibold text-monei-text">
              Cargando tendencia de los últimos 6 meses…
            </p>
          </div>
          <div className="grid h-44 grid-cols-6 items-end gap-2 rounded-2xl border border-monei-border bg-monei-elevated/40 p-4">
            <div aria-hidden="true" className="h-20 animate-pulse rounded-t-lg bg-monei-elevated" />
            <div aria-hidden="true" className="h-28 animate-pulse rounded-t-lg bg-monei-elevated" />
            <div aria-hidden="true" className="h-16 animate-pulse rounded-t-lg bg-monei-elevated" />
            <div aria-hidden="true" className="h-32 animate-pulse rounded-t-lg bg-monei-elevated" />
            <div aria-hidden="true" className="h-24 animate-pulse rounded-t-lg bg-monei-elevated" />
            <div aria-hidden="true" className="h-28 animate-pulse rounded-t-lg bg-monei-elevated" />
          </div>
        </div>
      ) : trendQuery.isError ? (
        <div
          role="alert"
          className="space-y-3 rounded-2xl border border-monei-expense/30 bg-monei-expense/10 p-4"
        >
          <p className="text-sm font-semibold text-monei-expense">
            No pudimos cargar ingresos vs. gastos
          </p>
          <p className="text-xs text-monei-muted">
            {getTrendErrorMessage(trendQuery.error)}
          </p>
          <button
            type="button"
            onClick={() => void trendQuery.refetch()}
            disabled={trendQuery.isFetching}
            className="monei-btn-primary w-full px-4 py-2.5 text-sm"
          >
            {trendQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
          </button>
        </div>
      ) : !hasAnyMovement ? (
        <EmptyState
          compact
          icon="stats"
          title="Aún no tienes ingresos ni gastos en estos 6 meses."
          description="Cuando registres movimientos, verás aquí cómo evolucionan tus ingresos y gastos mes a mes."
          action={
            hasAccounts
              ? { label: 'Registrar mi primer movimiento', to: '/movimientos/nuevo' }
              : { label: 'Crear mi primera cuenta', to: '/cuentas' }
          }
        />
      ) : (
        <div className="space-y-3">
          <div className="flex flex-wrap items-center gap-4 text-xs font-semibold">
            <span className="inline-flex items-center gap-1.5 text-monei-text">
              <span aria-hidden="true" className="h-2.5 w-2.5 rounded-sm bg-monei-income" />
              Ingresos
            </span>
            <span className="inline-flex items-center gap-1.5 text-monei-text">
              <span aria-hidden="true" className="h-2.5 w-2.5 rounded-sm bg-monei-expense" />
              Gastos
            </span>
          </div>

          <div aria-hidden="true" className="h-56 w-full overflow-hidden">
            <ResponsiveContainer width="100%" height={220} minWidth={200} minHeight={200}>
              <BarChart
                data={chartData}
                margin={{ top: 8, right: 4, left: -12, bottom: 0 }}
                barGap={2}
                barCategoryGap="24%"
              >
                <CartesianGrid
                  vertical={false}
                  stroke="var(--monei-border)"
                  strokeDasharray="3 3"
                />
                <XAxis
                  dataKey="shortLabel"
                  interval={0}
                  tickLine={false}
                  axisLine={false}
                  tick={{ fill: 'var(--monei-text-muted)', fontSize: 11 }}
                />
                <YAxis
                  width={52}
                  tickLine={false}
                  axisLine={false}
                  tick={{ fill: 'var(--monei-text-muted)', fontSize: 11 }}
                  tickFormatter={(value) => formatCompactAxisValue(Number(value))}
                  domain={[0, 'auto']}
                />
                <Tooltip
                  cursor={{ fill: 'var(--monei-border)' }}
                  content={(props) => (
                    <TrendChartTooltip
                      active={props.active}
                      payload={props.payload as ReadonlyArray<TrendTooltipEntry> | undefined}
                      currency={currency}
                    />
                  )}
                />
                <Bar
                  dataKey="income"
                  name="Ingresos"
                  fill="var(--monei-income)"
                  radius={[4, 4, 0, 0]}
                  maxBarSize={14}
                  isAnimationActive={false}
                />
                <Bar
                  dataKey="expense"
                  name="Gastos"
                  fill="var(--monei-expense)"
                  radius={[4, 4, 0, 0]}
                  maxBarSize={14}
                  isAnimationActive={false}
                />
              </BarChart>
            </ResponsiveContainer>
          </div>

          <ul className="sr-only" aria-label="Resumen mensual de los últimos 6 meses">
            {chartData.map((item) => (
              <li key={item.month}>
                {item.shortLabel} ({formatMonthLabel(item.month)}): Ingresos{' '}
                {formatMoney(item.income, currency)}, Gastos{' '}
                {formatMoney(item.expense, currency)}
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  );
}
