import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { formatMoney } from '../../shared/money/formatMoney';
import { MoneyText } from '../../shared/money/MoneyText';
import {
  ACCOUNTS_ARCHIVED_QUERY_KEY,
  ACCOUNTS_QUERY_KEY,
  listAccounts,
} from '../accounts/accountsApi';
import { ProfileMenu } from '../auth/ProfileMenu';
import {
  CATEGORIES_QUERY_KEY,
  type CategoryItem,
  listCategories,
} from '../categories/categoriesApi';
import { CategoryIcon } from '../categories/CategoryIcon';
import { DeleteTransactionDialog } from './DeleteTransactionDialog';
import {
  deduplicateTransactionsById,
  formatShortTransactionDate,
  groupTransactionsByDate,
} from './transactionDateFormat';
import {
  countActiveFilters,
  getFirstFilterErrorMessage,
  hasActiveFilters,
  hasFilterValidationErrors,
  parseFiltersFromSearchParams,
  serializeFiltersToSearchParams,
  type TransactionFilters,
  validateTransactionFilters,
} from './transactionFilters';
import { TransactionFiltersPanel } from './TransactionFiltersPanel';
import {
  deleteTransaction,
  listTransactions,
  type TransactionItem,
  type TransactionType,
  TRANSACTIONS_QUERY_KEY,
} from './transactionsApi';

const PAGE_SIZE = 20;

interface LocationState {
  toastMessage?: string;
}

interface FilterChip {
  key: string;
  label: string;
  onRemove: () => void;
}

const TYPE_BADGE_MAP: Record<
  TransactionType,
  { label: string; className: string }
> = {
  EXPENSE: {
    label: 'Gasto',
    className: 'border-red-200 bg-red-50 text-red-700',
  },
  INCOME: {
    label: 'Ingreso',
    className: 'border-emerald-200 bg-emerald-50 text-emerald-700',
  },
  TRANSFER: {
    label: 'Transferencia',
    className: 'border-slate-200 bg-slate-100 text-slate-700',
  },
};

function getDeleteErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return error.apiError?.message ?? 'No pudimos eliminar el movimiento. Intenta de nuevo.';
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

function getTransactionTitle(tx: TransactionItem): string {
  if (tx.type === 'TRANSFER') {
    return `${tx.accountName ?? 'Cuenta'} → ${tx.toAccountName ?? 'Cuenta'}`;
  }
  return tx.categoryName ?? (tx.type === 'INCOME' ? 'Ingreso' : 'Gasto');
}

function flattenCategoryNames(categories: CategoryItem[]): Map<number, string> {
  const map = new Map<number, string>();
  for (const cat of categories) {
    map.set(cat.id, cat.name);
    for (const child of cat.children) {
      map.set(child.id, child.name);
    }
  }
  return map;
}

export function TransactionsPage() {
  const location = useLocation();
  const [searchParams, setSearchParams] = useSearchParams();
  const queryClient = useQueryClient();
  const [dismissedToast, setDismissedToast] = useState(false);
  const [localToast, setLocalToast] = useState<string | null>(null);
  const [deletingTransaction, setDeletingTransaction] = useState<TransactionItem | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const [isFiltersOpen, setIsFiltersOpen] = useState(false);
  const loadMoreSentinelRef = useRef<HTMLDivElement | null>(null);

  const locationState = (location.state as LocationState | null) ?? null;
  const toastMessage = localToast ?? (!dismissedToast ? locationState?.toastMessage : undefined);

  const filters = useMemo(
    () => parseFiltersFromSearchParams(searchParams),
    [searchParams],
  );
  const serializedFilterKey = useMemo(
    () => serializeFiltersToSearchParams(filters).toString(),
    [filters],
  );
  const urlValidationErrors = useMemo(
    () => validateTransactionFilters(filters),
    [filters],
  );
  const hasUrlValidationError = hasFilterValidationErrors(urlValidationErrors);
  const urlErrorMessage = getFirstFilterErrorMessage(urlValidationErrors);
  const filtersActive = hasActiveFilters(filters);
  const activeFilterCount = countActiveFilters(filters);

  const shouldLoadAccounts = isFiltersOpen || filters.accountIds.length > 0;
  const shouldLoadCategories = isFiltersOpen || filters.categoryIds.length > 0;

  const accountsQuery = useQuery({
    queryKey: ACCOUNTS_ARCHIVED_QUERY_KEY,
    queryFn: () => listAccounts(true),
    enabled: shouldLoadAccounts,
  });

  const expenseCategoriesQuery = useQuery({
    queryKey: [...CATEGORIES_QUERY_KEY, 'EXPENSE'],
    queryFn: () => listCategories('EXPENSE'),
    enabled: shouldLoadCategories,
  });

  const incomeCategoriesQuery = useQuery({
    queryKey: [...CATEGORIES_QUERY_KEY, 'INCOME'],
    queryFn: () => listCategories('INCOME'),
    enabled: shouldLoadCategories,
  });

  const transactionsQuery = useInfiniteQuery({
    queryKey: [...TRANSACTIONS_QUERY_KEY, 'infinite', PAGE_SIZE, serializedFilterKey],
    initialPageParam: 0,
    queryFn: ({ pageParam }) => listTransactions(pageParam, PAGE_SIZE, filters),
    getNextPageParam: (lastPage) => (lastPage.hasNext ? lastPage.page + 1 : undefined),
    enabled: !hasUrlValidationError,
  });

  const transactions = useMemo(() => {
    const flattened = transactionsQuery.data?.pages.flatMap((page) => page.content) ?? [];
    return deduplicateTransactionsById(flattened);
  }, [transactionsQuery.data]);

  const dayGroups = useMemo(() => groupTransactionsByDate(transactions), [transactions]);
  const totalElements = transactionsQuery.data?.pages[0]?.totalElements ?? 0;
  const totals = transactionsQuery.data?.pages[0]?.totals;

  const {
    hasNextPage,
    isFetchingNextPage,
    isFetchNextPageError,
    fetchNextPage,
  } = transactionsQuery;

  useEffect(() => {
    const sentinel = loadMoreSentinelRef.current;
    if (!sentinel || typeof IntersectionObserver === 'undefined') {
      return;
    }
    if (!hasNextPage || isFetchingNextPage || isFetchNextPageError || hasUrlValidationError) {
      return;
    }

    const observer = new IntersectionObserver(
      (entries) => {
        if (entries.some((entry) => entry.isIntersecting)) {
          void fetchNextPage();
        }
      },
      { rootMargin: '160px' },
    );

    observer.observe(sentinel);
    return () => {
      observer.disconnect();
    };
  }, [hasNextPage, isFetchingNextPage, isFetchNextPageError, hasUrlValidationError, fetchNextPage]);

  const deleteMutation = useMutation({
    mutationFn: deleteTransaction,
    onSuccess: async () => {
      setDeleteError(null);
      setDeletingTransaction(null);
      setLocalToast('Movimiento eliminado correctamente.');
      setDismissedToast(false);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: TRANSACTIONS_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: ACCOUNTS_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: ACCOUNTS_ARCHIVED_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: CATEGORIES_QUERY_KEY }),
      ]);
    },
    onError: (error) => {
      setDeleteError(getDeleteErrorMessage(error));
    },
  });

  const updateFiltersInUrl = (nextFilters: TransactionFilters) => {
    const nextParams = serializeFiltersToSearchParams(nextFilters);
    setSearchParams(nextParams);
  };

  const clearAllFilters = () => {
    setSearchParams(new URLSearchParams());
    setIsFiltersOpen(false);
  };

  const accounts = useMemo(
    () => accountsQuery.data?.accounts ?? [],
    [accountsQuery.data?.accounts],
  );
  const expenseCategories = useMemo(
    () => expenseCategoriesQuery.data ?? [],
    [expenseCategoriesQuery.data],
  );
  const incomeCategories = useMemo(
    () => incomeCategoriesQuery.data ?? [],
    [incomeCategoriesQuery.data],
  );

  const categoryNamesById = useMemo(() => {
    const expenseMap = flattenCategoryNames(expenseCategories);
    const incomeMap = flattenCategoryNames(incomeCategories);
    incomeMap.forEach((name, id) => expenseMap.set(id, name));
    return expenseMap;
  }, [expenseCategories, incomeCategories]);

  const accountNamesById = useMemo(() => {
    const map = new Map<number, string>();
    for (const acc of accounts) {
      map.set(acc.id, acc.name);
    }
    return map;
  }, [accounts]);

  const activeChips = useMemo<FilterChip[]>(() => {
    const chips: FilterChip[] = [];

    if (filters.from) {
      chips.push({
        key: 'from',
        label: `Desde: ${formatShortTransactionDate(filters.from)}`,
        onRemove: () => updateFiltersInUrl({ ...filters, from: undefined }),
      });
    }
    if (filters.to) {
      chips.push({
        key: 'to',
        label: `Hasta: ${formatShortTransactionDate(filters.to)}`,
        onRemove: () => updateFiltersInUrl({ ...filters, to: undefined }),
      });
    }
    if (filters.type) {
      chips.push({
        key: 'type',
        label: `Tipo: ${TYPE_BADGE_MAP[filters.type].label}`,
        onRemove: () => updateFiltersInUrl({ ...filters, type: undefined }),
      });
    }
    for (const categoryId of filters.categoryIds) {
      const name = categoryNamesById.get(categoryId) ?? `#${categoryId}`;
      chips.push({
        key: `cat-${categoryId}`,
        label: `Categoría: ${name}`,
        onRemove: () =>
          updateFiltersInUrl({
            ...filters,
            categoryIds: filters.categoryIds.filter((id) => id !== categoryId),
          }),
      });
    }
    for (const accountId of filters.accountIds) {
      const name = accountNamesById.get(accountId) ?? `#${accountId}`;
      chips.push({
        key: `acc-${accountId}`,
        label: `Cuenta: ${name}`,
        onRemove: () =>
          updateFiltersInUrl({
            ...filters,
            accountIds: filters.accountIds.filter((id) => id !== accountId),
          }),
      });
    }
    if (filters.minAmount) {
      chips.push({
        key: 'minAmount',
        label: `Mín: ${formatMoney(filters.minAmount)}`,
        onRemove: () => updateFiltersInUrl({ ...filters, minAmount: undefined }),
      });
    }
    if (filters.maxAmount) {
      chips.push({
        key: 'maxAmount',
        label: `Máx: ${formatMoney(filters.maxAmount)}`,
        onRemove: () => updateFiltersInUrl({ ...filters, maxAmount: undefined }),
      });
    }

    return chips;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [filters, categoryNamesById, accountNamesById]);

  const handleCloseToast = () => {
    setLocalToast(null);
    setDismissedToast(true);
  };

  const backendInitialErrorMessage =
    transactionsQuery.error instanceof ApiRequestError && transactionsQuery.error.status === 400
      ? transactionsQuery.error.apiError?.message ?? 'Revisa los filtros aplicados.'
      : null;

  return (
    <main className="min-h-dvh bg-slate-50 pb-24 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 py-6 sm:max-w-lg sm:py-10 md:max-w-2xl">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="min-w-0 space-y-1">
            <Link
              to="/"
              className="inline-flex min-h-11 items-center text-sm font-semibold text-teal-700 hover:underline"
            >
              ← Volver al inicio
            </Link>
            <h1 className="text-2xl font-bold text-slate-900">Movimientos</h1>
            <p className="text-sm text-slate-600">
              Consulta tus movimientos ordenados del más reciente al más antiguo.
            </p>
          </div>
          <ProfileMenu />
        </header>

        {toastMessage ? (
          <div
            role="status"
            className="mb-4 flex items-center justify-between gap-3 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm font-medium text-emerald-900"
          >
            <span>{toastMessage}</span>
            <button
              type="button"
              onClick={handleCloseToast}
              aria-label="Cerrar notificación"
              className="min-h-11 rounded-lg px-3 text-xs font-semibold text-emerald-800 hover:bg-emerald-100"
            >
              Cerrar
            </button>
          </div>
        ) : null}

        <div className="mb-4 grid grid-cols-2 gap-2 sm:grid-cols-3">
          <Link
            to="/movimientos/nuevo"
            className="col-span-2 inline-flex min-h-11 items-center justify-center rounded-xl bg-teal-700 px-4 py-2.5 text-center text-sm font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 sm:col-span-1"
          >
            + Nuevo movimiento
          </Link>
          <button
            type="button"
            onClick={() => setIsFiltersOpen(true)}
            className={`inline-flex min-h-11 items-center justify-center rounded-xl border px-4 py-2.5 text-center text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 ${
              filtersActive
                ? 'border-teal-700 bg-teal-50 text-teal-800 hover:bg-teal-100'
                : 'border-slate-300 bg-white text-slate-800 hover:bg-slate-100'
            }`}
          >
            {activeFilterCount > 0 ? `Filtros (${activeFilterCount})` : 'Filtros'}
          </button>
          <Link
            to="/cuentas"
            className="inline-flex min-h-11 items-center justify-center rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-center text-sm font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
          >
            Ver cuentas
          </Link>
        </div>

        {activeChips.length > 0 ? (
          <section aria-label="Filtros activos" className="mb-4 flex flex-wrap items-center gap-2">
            {activeChips.map((chip) => (
              <span
                key={chip.key}
                className="inline-flex items-center gap-1 rounded-full border border-teal-200 bg-teal-50 py-1 pl-3 pr-1.5 text-xs font-semibold text-teal-900"
              >
                <span>{chip.label}</span>
                <button
                  type="button"
                  onClick={chip.onRemove}
                  aria-label={`Quitar filtro ${chip.label}`}
                  className="inline-flex h-7 w-7 items-center justify-center rounded-full text-teal-800 hover:bg-teal-200/70 focus-visible:outline-2 focus-visible:outline-teal-700"
                >
                  ×
                </button>
              </span>
            ))}
            <button
              type="button"
              onClick={clearAllFilters}
              className="min-h-11 rounded-xl px-3 text-xs font-semibold text-teal-700 underline-offset-2 hover:underline focus-visible:outline-2 focus-visible:outline-teal-700"
            >
              Limpiar filtros
            </button>
          </section>
        ) : null}

        {hasUrlValidationError ? (
          <section
            role="alert"
            className="space-y-4 rounded-2xl border border-red-200 bg-white p-5 shadow-sm"
          >
            <div className="space-y-1">
              <p className="text-base font-semibold text-slate-900">
                Los filtros ingresados no son válidos
              </p>
              <p className="text-sm text-red-700">{urlErrorMessage}</p>
            </div>
            <button
              type="button"
              onClick={clearAllFilters}
              className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
            >
              Limpiar filtros
            </button>
          </section>
        ) : transactionsQuery.isLoading ? (
          <section
            role="status"
            aria-live="polite"
            className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            <p className="text-base font-medium text-slate-800">Cargando tus movimientos…</p>
            <p className="mt-1 text-sm text-slate-500">
              Estamos consultando tu historial reciente.
            </p>
          </section>
        ) : transactionsQuery.isError && !transactionsQuery.data ? (
          <section
            role="alert"
            className="space-y-4 rounded-2xl border border-red-200 bg-white p-5 shadow-sm"
          >
            <div className="space-y-1">
              <p className="text-base font-semibold text-slate-900">
                {backendInitialErrorMessage
                  ? 'Los filtros ingresados no son válidos'
                  : 'No pudimos cargar tus movimientos'}
              </p>
              <p className="text-sm text-slate-600">
                {backendInitialErrorMessage ?? 'Revisa tu conexión e intenta de nuevo.'}
              </p>
            </div>
            <div className="flex flex-col gap-2 sm:flex-row">
              {filtersActive ? (
                <button
                  type="button"
                  onClick={clearAllFilters}
                  className="min-h-11 flex-1 rounded-xl border border-slate-300 bg-white px-4 py-3 text-base font-semibold text-slate-800 transition hover:bg-slate-100"
                >
                  Limpiar filtros
                </button>
              ) : null}
              <button
                type="button"
                onClick={() => void transactionsQuery.refetch()}
                disabled={transactionsQuery.isFetching}
                className="min-h-11 flex-1 rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
              >
                {transactionsQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
              </button>
            </div>
          </section>
        ) : (
          <div className="space-y-5">
            {totals ? (
              <section
                aria-label="Totales del período filtrado"
                className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs"
              >
                <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
                  <div>
                    <span className="block text-xs font-medium text-slate-500">Ingresos</span>
                    <MoneyText
                      as="span"
                      amount={totals.income}
                      type="INCOME"
                      className="text-base font-bold"
                    />
                  </div>
                  <div>
                    <span className="block text-xs font-medium text-slate-500">Gastos</span>
                    <MoneyText
                      as="span"
                      amount={totals.expense}
                      type="EXPENSE"
                      className="text-base font-bold"
                    />
                  </div>
                  <div>
                    <span className="block text-xs font-medium text-slate-500">Neto</span>
                    <MoneyText
                      as="span"
                      amount={totals.net}
                      type="BALANCE"
                      className="text-base font-bold"
                    />
                  </div>
                </div>
                <p className="mt-2 text-[11px] text-slate-500">
                  Totales del conjunto filtrado (sin incluir transferencias).
                </p>
              </section>
            ) : null}

            {transactions.length === 0 ? (
              filtersActive ? (
                <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-6 text-center shadow-sm">
                  <h2 className="text-lg font-semibold text-slate-900">
                    No encontramos movimientos con estos filtros
                  </h2>
                  <p className="text-sm text-slate-600">
                    Prueba ajustando el rango de fechas, categorías o cuentas seleccionadas.
                  </p>
                  <button
                    type="button"
                    onClick={clearAllFilters}
                    className="inline-flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                  >
                    Limpiar filtros
                  </button>
                </section>
              ) : (
                <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-6 text-center shadow-sm">
                  <h2 className="text-lg font-semibold text-slate-900">
                    Aún no tienes movimientos registrados
                  </h2>
                  <p className="text-sm text-slate-600">
                    Registra tu primer gasto o ingreso para comenzar a seguir el estado de tus cuentas.
                  </p>
                  <Link
                    to="/movimientos/nuevo"
                    className="inline-flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                  >
                    Registrar mi primer movimiento
                  </Link>
                </section>
              )
            ) : (
              <>
                <p className="text-xs font-medium text-slate-500">
                  {totalElements === 1
                    ? '1 movimiento encontrado'
                    : `${totalElements} movimientos registrados`}
                </p>

                <div className="space-y-5">
                  {dayGroups.map((group) => (
                    <section
                      key={group.date}
                      aria-labelledby={`day-${group.date}`}
                      className="space-y-2.5"
                    >
                      <h2
                        id={`day-${group.date}`}
                        className="px-1 text-xs font-semibold uppercase tracking-wide text-slate-600"
                      >
                        <time dateTime={group.date}>{group.heading}</time>
                      </h2>

                      <ul className="space-y-2.5">
                        {group.items.map((tx) => {
                          const title = getTransactionTitle(tx);
                          const typeBadge = TYPE_BADGE_MAP[tx.type];
                          const shortDate = formatShortTransactionDate(tx.occurredOn);

                          return (
                            <li
                              key={tx.id}
                              className="rounded-2xl border border-slate-200 bg-white p-3.5 shadow-xs sm:p-4"
                            >
                              <div className="flex items-start justify-between gap-2.5 sm:gap-3">
                                <div className="flex min-w-0 flex-1 items-start gap-3">
                                  {tx.type === 'TRANSFER' ? (
                                    <span
                                      aria-hidden="true"
                                      className="mt-0.5 inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-slate-600 text-white"
                                    >
                                      <svg
                                        viewBox="0 0 24 24"
                                        fill="none"
                                        stroke="currentColor"
                                        strokeWidth={2}
                                        strokeLinecap="round"
                                        strokeLinejoin="round"
                                        className="h-5 w-5"
                                      >
                                        <path d="m17 2 4 4-4 4" />
                                        <path d="M3 11v-1a4 4 0 0 1 4-4h14" />
                                        <path d="m7 22-4-4 4-4" />
                                        <path d="M21 13v1a4 4 0 0 1-4 4H3" />
                                      </svg>
                                    </span>
                                  ) : (
                                    <span
                                      aria-hidden="true"
                                      className="mt-0.5 inline-flex h-10 w-10 shrink-0 items-center justify-center rounded-xl text-white"
                                      style={{ backgroundColor: tx.categoryColor ?? '#0F766E' }}
                                    >
                                      <CategoryIcon
                                        icon={tx.categoryIcon ?? 'ellipsis'}
                                        className="h-5 w-5"
                                      />
                                    </span>
                                  )}

                                  <div className="min-w-0 flex-1 space-y-1">
                                    <div className="flex flex-wrap items-center gap-1.5">
                                      <p className="truncate text-base font-semibold text-slate-900">
                                        {title}
                                      </p>
                                      <span
                                        className={`inline-flex items-center rounded-full border px-2 py-0.5 text-[11px] font-semibold ${typeBadge.className}`}
                                      >
                                        {typeBadge.label}
                                      </span>
                                    </div>

                                    <p className="text-xs text-slate-600">
                                      {tx.type === 'TRANSFER'
                                        ? `Entre cuentas · ${shortDate}`
                                        : `${tx.accountName ?? 'Cuenta'} · ${shortDate}`}
                                    </p>

                                    {tx.note ? (
                                      <p className="break-words text-sm text-slate-700">{tx.note}</p>
                                    ) : null}

                                    {tx.tags.length > 0 ? (
                                      <div className="flex flex-wrap gap-1.5 pt-0.5">
                                        {tx.tags.map((tag) => (
                                          <span
                                            key={tag.id}
                                            className="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-medium text-slate-700"
                                          >
                                            #{tag.name}
                                          </span>
                                        ))}
                                      </div>
                                    ) : null}
                                  </div>
                                </div>

                                <div className="flex shrink-0 flex-col items-end gap-1">
                                  <MoneyText
                                    as="p"
                                    amount={tx.amount}
                                    currency={tx.currency}
                                    type={tx.type}
                                    className="text-right text-sm font-bold sm:text-base"
                                  />
                                  <div className="flex items-center gap-0.5">
                                    <Link
                                      to={`/movimientos/${tx.id}/editar`}
                                      aria-label={`Editar movimiento ${title}`}
                                      className="inline-flex min-h-11 items-center rounded-lg px-2.5 text-xs font-semibold text-teal-700 transition hover:bg-teal-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                                    >
                                      Editar
                                    </Link>
                                    <button
                                      type="button"
                                      onClick={() => {
                                        setDeleteError(null);
                                        setDeletingTransaction(tx);
                                      }}
                                      aria-label={`Eliminar movimiento ${title}`}
                                      className="inline-flex min-h-11 items-center rounded-lg px-2.5 text-xs font-semibold text-red-700 transition hover:bg-red-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-red-700"
                                    >
                                      Eliminar
                                    </button>
                                  </div>
                                </div>
                              </div>
                            </li>
                          );
                        })}
                      </ul>
                    </section>
                  ))}
                </div>

                {isFetchNextPageError ? (
                  <div
                    role="alert"
                    className="space-y-3 rounded-2xl border border-red-200 bg-white p-4 shadow-xs"
                  >
                    <p className="text-sm font-medium text-red-800">
                      No pudimos cargar más movimientos. Revisa tu conexión e intenta de nuevo.
                    </p>
                    <button
                      type="button"
                      onClick={() => void fetchNextPage()}
                      disabled={isFetchingNextPage}
                      className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
                    >
                      Reintentar
                    </button>
                  </div>
                ) : null}

                {hasNextPage ? (
                  <div className="pt-1">
                    <div ref={loadMoreSentinelRef} aria-hidden="true" className="h-1 w-full" />
                    <button
                      type="button"
                      onClick={() => void fetchNextPage()}
                      disabled={isFetchingNextPage}
                      className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
                    >
                      {isFetchingNextPage ? 'Cargando más…' : 'Cargar más'}
                    </button>
                  </div>
                ) : null}
              </>
            )}
          </div>
        )}
      </div>

      {isFiltersOpen ? (
        <TransactionFiltersPanel
          initialFilters={filters}
          accounts={accounts}
          expenseCategories={expenseCategories}
          incomeCategories={incomeCategories}
          isLoadingCatalogs={
            accountsQuery.isLoading ||
            expenseCategoriesQuery.isLoading ||
            incomeCategoriesQuery.isLoading
          }
          onApply={(nextFilters) => {
            updateFiltersInUrl(nextFilters);
            setIsFiltersOpen(false);
          }}
          onClear={clearAllFilters}
          onClose={() => setIsFiltersOpen(false)}
        />
      ) : null}

      {deletingTransaction ? (
        <DeleteTransactionDialog
          transaction={deletingTransaction}
          isSubmitting={deleteMutation.isPending}
          error={deleteError}
          onCancel={() => {
            setDeleteError(null);
            setDeletingTransaction(null);
          }}
          onConfirm={() => deleteMutation.mutate(deletingTransaction.id)}
        />
      ) : null}
    </main>
  );
}
