import { useQuery } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { MoneyText } from '../../shared/money/MoneyText';
import { EmptyState } from '../../shared/ui/EmptyState';
import { ACCOUNTS_QUERY_KEY, listAccounts } from '../accounts/accountsApi';
import { ProfileMenu } from '../auth/ProfileMenu';
import { useOptionalSettings } from '../settings/useSettings';
import { ExpensesByCategorySection } from './ExpensesByCategorySection';
import { MonthSelector } from './MonthSelector';
import { MonthlyTrendSection } from './MonthlyTrendSection';
import { PeriodComparisonSection } from './PeriodComparisonSection';
import { TopExpensesSection } from './TopExpensesSection';
import {
  compareYearMonths,
  formatPeriodRange,
  getCurrentFinancialBogotaMonth,
  getMonthlySummary,
  getPeriodForMonth,
  shiftYearMonth,
  STATS_QUERY_KEY,
} from './statsApi';

function getSummaryErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return error.apiError?.message ?? 'No pudimos cargar el resumen del mes. Intenta de nuevo.';
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

export function HomeSummaryPage() {
  const settings = useOptionalSettings();
  const monthStartDay = settings?.monthStartDay ?? 1;
  const currentMonth = getCurrentFinancialBogotaMonth(monthStartDay);
  const [selectedMonth, setSelectedMonth] = useState<string>(() => currentMonth);
  const prevStartDayRef = useRef(monthStartDay);

  useEffect(() => {
    if (prevStartDayRef.current !== monthStartDay) {
      prevStartDayRef.current = monthStartDay;
      setSelectedMonth(getCurrentFinancialBogotaMonth(monthStartDay));
    }
  }, [monthStartDay]);

  const canGoNext = compareYearMonths(selectedMonth, currentMonth) < 0;

  const summaryQuery = useQuery({
    queryKey: [...STATS_QUERY_KEY, 'summary', selectedMonth],
    queryFn: () => getMonthlySummary(selectedMonth),
  });

  const handlePreviousMonth = () => {
    setSelectedMonth((prev) => shiftYearMonth(prev, -1));
  };

  const handleNextMonth = () => {
    setSelectedMonth((prev) => {
      if (compareYearMonths(prev, getCurrentFinancialBogotaMonth(monthStartDay)) >= 0) {
        return prev;
      }
      return shiftYearMonth(prev, 1);
    });
  };

  const accountsQuery = useQuery({
    queryKey: ACCOUNTS_QUERY_KEY,
    queryFn: () => listAccounts(false),
    retry: false,
  });

  const hasAccounts = !(
    accountsQuery.isSuccess && (accountsQuery.data?.accounts.length ?? 0) === 0
  );
  const emptyMovementAction = hasAccounts
    ? { label: 'Registrar mi primer movimiento', to: '/movimientos/nuevo' }
    : { label: 'Crear mi primera cuenta', to: '/cuentas' };

  const summary = summaryQuery.data;
  const fallbackPeriod = getPeriodForMonth(selectedMonth, monthStartDay);
  const periodStart = summary?.periodStart ?? fallbackPeriod.periodStart;
  const periodEnd = summary?.periodEnd ?? fallbackPeriod.periodEnd;
  const currency = settings?.mainCurrency ?? summary?.currency ?? 'COP';
  const isNegativeBalance = summary ? summary.balance < 0 : false;
  const isEmptyMonth = summary ? summary.income === 0 && summary.expense === 0 : false;

  const balanceBadge = summary
    ? summary.balance < 0
      ? {
          label: 'Balance negativo',
          className: 'border-monei-expense/35 bg-monei-expense/15 text-monei-expense',
        }
      : summary.balance > 0
        ? {
            label: 'Balance positivo',
            className: 'border-monei-income/35 bg-monei-income/15 text-monei-income',
          }
        : {
            label: 'Sin diferencia',
            className: 'border-monei-border-strong bg-monei-elevated text-monei-text',
          }
    : null;

  return (
    <main className="min-h-dvh bg-monei-bg text-monei-text">
      <div className="mx-auto flex w-full max-w-md flex-col gap-5 px-4 pt-6 pb-28 sm:max-w-lg sm:pt-8 md:max-w-2xl">
        <header className="flex items-start justify-between gap-3">
          <div className="min-w-0 space-y-1">
            <p className="text-xs font-semibold uppercase tracking-[0.18em] text-monei-lime">
              Monei
            </p>
            <h1 className="text-2xl font-bold tracking-tight text-monei-text">
              Resumen del mes
            </h1>
            <p className="text-sm text-monei-muted">
              Cómo van tus ingresos, gastos y balance en el período.
            </p>
          </div>
          <ProfileMenu />
        </header>

        <MonthSelector
          month={selectedMonth}
          canGoNext={canGoNext}
          periodRangeText={
            summary ? formatPeriodRange(summary.periodStart, summary.periodEnd) : undefined
          }
          onPrevious={handlePreviousMonth}
          onNext={handleNextMonth}
        />

        {summaryQuery.isLoading ? (
          <section role="status" aria-live="polite" className="space-y-3">
            <div className="monei-card p-5">
              <div className="flex items-center gap-2.5">
                <span
                  aria-hidden="true"
                  className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
                />
                <p className="text-sm font-semibold text-monei-text">Cargando resumen del mes…</p>
              </div>
              <div
                aria-hidden="true"
                className="mt-4 h-9 w-48 animate-pulse rounded-2xl bg-monei-elevated"
              />
            </div>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div aria-hidden="true" className="monei-card h-28 animate-pulse p-5" />
              <div aria-hidden="true" className="monei-card h-28 animate-pulse p-5" />
            </div>
          </section>
        ) : summaryQuery.isError ? (
          <section
            role="alert"
            className="monei-card space-y-4 border-monei-expense/35 p-5"
          >
            <div className="space-y-1.5">
              <span className="inline-flex items-center rounded-full border border-monei-expense/35 bg-monei-expense/15 px-3 py-1 text-xs font-semibold text-monei-expense">
                No pudimos cargar tu resumen
              </span>
              <p className="text-sm text-monei-muted">
                {getSummaryErrorMessage(summaryQuery.error)}
              </p>
            </div>
            <button
              type="button"
              onClick={() => void summaryQuery.refetch()}
              disabled={summaryQuery.isFetching}
              className="monei-btn-primary w-full px-4 py-3 text-sm"
            >
              {summaryQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
            </button>
          </section>
        ) : summary ? (
          <div className="space-y-4">
            <section
              aria-label="Balance del mes"
              className={
                isNegativeBalance
                  ? 'monei-card border-monei-expense/40 bg-gradient-to-br from-[#2a1719] via-monei-surface to-monei-surface p-5'
                  : 'monei-card-forest p-5'
              }
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <h2 className="text-xs font-semibold uppercase tracking-[0.14em] text-monei-text/80">
                  Balance del mes
                </h2>
                {balanceBadge ? (
                  <span
                    className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold ${balanceBadge.className}`}
                  >
                    {balanceBadge.label}
                  </span>
                ) : null}
              </div>

              <MoneyText
                as="p"
                amount={summary.balance}
                currency={summary.currency}
                type="BALANCE"
                className="mt-2.5 text-3xl font-bold tracking-tight"
              />

              <p className="mt-2 text-xs text-monei-text/75">
                Ingresos menos gastos del período (sin incluir transferencias).
              </p>
            </section>

            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <section aria-label="Ingresos del mes" className="monei-card p-5">
                <div className="flex items-center justify-between gap-2">
                  <h2 className="text-xs font-semibold uppercase tracking-[0.14em] text-monei-muted">
                    Ingresos
                  </h2>
                  <span
                    aria-hidden="true"
                    className="inline-flex h-8 w-8 items-center justify-center rounded-xl border border-monei-income/30 bg-monei-income/12 text-monei-income"
                  >
                    <svg
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth={2.2}
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      className="h-4 w-4"
                    >
                      <path d="M12 19V5" />
                      <path d="m5 12 7-7 7 7" />
                    </svg>
                  </span>
                </div>
                <MoneyText
                  as="p"
                  amount={summary.income}
                  currency={summary.currency}
                  type="INCOME"
                  className="mt-2.5 text-2xl font-bold tracking-tight"
                />
              </section>

              <section aria-label="Gastos del mes" className="monei-card p-5">
                <div className="flex items-center justify-between gap-2">
                  <h2 className="text-xs font-semibold uppercase tracking-[0.14em] text-monei-muted">
                    Gastos
                  </h2>
                  <span
                    aria-hidden="true"
                    className="inline-flex h-8 w-8 items-center justify-center rounded-xl border border-monei-expense/30 bg-monei-expense/12 text-monei-expense"
                  >
                    <svg
                      viewBox="0 0 24 24"
                      fill="none"
                      stroke="currentColor"
                      strokeWidth={2.2}
                      strokeLinecap="round"
                      strokeLinejoin="round"
                      className="h-4 w-4"
                    >
                      <path d="M12 5v14" />
                      <path d="m19 12-7 7-7-7" />
                    </svg>
                  </span>
                </div>
                <MoneyText
                  as="p"
                  amount={summary.expense}
                  currency={summary.currency}
                  type="EXPENSE"
                  className="mt-2.5 text-2xl font-bold tracking-tight"
                />
              </section>
            </div>

            {isEmptyMonth ? (
              <EmptyState
                icon="stats"
                title="Aún no tienes ingresos ni gastos en este mes."
                description={
                  hasAccounts
                    ? 'Registra un movimiento para empezar a ver cómo evoluciona tu balance del período.'
                    : 'Crea tu primera cuenta para empezar a registrar movimientos y ver tu balance.'
                }
                action={emptyMovementAction}
              />
            ) : (
              <div className="flex flex-col gap-2.5 sm:flex-row">
                <Link
                  to={`/movimientos?from=${summary.periodStart}&to=${summary.periodEnd}`}
                  className="monei-btn-secondary w-full px-4 py-3 text-sm"
                >
                  Ver movimientos de este mes
                </Link>
              </div>
            )}
          </div>
        ) : null}

        <ExpensesByCategorySection
          month={selectedMonth}
          periodStart={periodStart}
          periodEnd={periodEnd}
          currency={currency}
          hasAccounts={hasAccounts}
        />

        <MonthlyTrendSection
          month={selectedMonth}
          currency={currency}
          hasAccounts={hasAccounts}
        />

        <PeriodComparisonSection
          month={selectedMonth}
          currency={currency}
          hasAccounts={hasAccounts}
        />

        <TopExpensesSection
          month={selectedMonth}
          periodStart={periodStart}
          periodEnd={periodEnd}
          currency={currency}
          hasAccounts={hasAccounts}
        />
      </div>
    </main>
  );
}
