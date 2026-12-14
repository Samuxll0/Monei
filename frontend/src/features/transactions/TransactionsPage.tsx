import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useLocation, useSearchParams } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { formatMoney } from '../../shared/money/formatMoney';
import { MoneyText } from '../../shared/money/MoneyText';
import { EmptyState } from '../../shared/ui/EmptyState';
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
import { useOptionalSettings } from '../settings/useSettings';
import { STATS_QUERY_KEY } from '../stats/statsApi';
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
  MAX_SEARCH_QUERY_LENGTH,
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
const savedScrollByListUrl = new Map<string, number>();

interface LocationState {
  toastMessage?: string;
  restoreScroll?: boolean;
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
    className: 'border-monei-expense/30 bg-monei-expense/12 text-monei-expense',
  },
  INCOME: {
    label: 'Ingreso',
    className: 'border-monei-income/30 bg-monei-income/12 text-monei-income',
  },
  TRANSFER: {
    label: 'Transferencia',
    className: 'border-monei-border-strong bg-monei-elevated text-monei-muted',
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
  const settings = useOptionalSettings();
  const mainCurrency = settings?.mainCurrency ?? 'COP';
  const dateFormat = settings?.dateFormat ?? 'DD/MM/YYYY';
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
  const currentListUrl = `${location.pathname}${location.search}`;

  const filters = useMemo(
    () => parseFiltersFromSearchParams(searchParams),
    [searchParams],
  );
  const [searchInput, setSearchInput] = useState(filters.q ?? '');

  useEffect(() => {
    setSearchInput(filters.q ?? '');
  }, [filters.q]);

  useEffect(() => {
    const trimmed = searchInput.trim();
    const currentQ = (searchParams.get('q') ?? '').trim();
    if (trimmed === currentQ) {
      return;
    }
    const timer = window.setTimeout(() => {
      setSearchParams((prev) => {
        const parsed = parseFiltersFromSearchParams(prev);
        return serializeFiltersToSearchParams({
          ...parsed,
          q: trimmed.length > 0 ? trimmed : undefined,
        });
      });
    }, 300);
    return () => window.clearTimeout(timer);
  }, [searchInput, searchParams, setSearchParams]);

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

  const shouldCheckActiveAccounts =
    !hasUrlValidationError &&
    !transactionsQuery.isLoading &&
    !transactionsQuery.isError &&
    transactions.length === 0 &&
    !filtersActive &&
    !filters.q;

  const activeAccountsQuery = useQuery({
    queryKey: ACCOUNTS_QUERY_KEY,
    queryFn: () => listAccounts(false),
    enabled: shouldCheckActiveAccounts,
    retry: false,
  });

  const hasNoActiveAccounts =
    activeAccountsQuery.isSuccess && (activeAccountsQuery.data?.accounts.length ?? 0) === 0;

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

  useEffect(() => {
    if (!locationState?.restoreScroll || transactionsQuery.isLoading) {
      return;
    }
    const targetY = savedScrollByListUrl.get(currentListUrl);
    if (targetY !== undefined) {
      savedScrollByListUrl.delete(currentListUrl);
      try {
        window.scrollTo?.(0, targetY);
      } catch {
        // Sin soporte de scroll en entorno de pruebas
      }
    }
  }, [currentListUrl, locationState?.restoreScroll, transactionsQuery.isLoading]);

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
        queryClient.invalidateQueries({ queryKey: STATS_QUERY_KEY }),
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

  const handleClearSearch = () => {
    setSearchInput('');
    setSearchParams((prev) => {
      const parsed = parseFiltersFromSearchParams(prev);
      return serializeFiltersToSearchParams({
        ...parsed,
        q: undefined,
      });
    });
  };

  const clearAllFilters = () => {
    setSearchInput('');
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
        label: `Desde: ${formatShortTransactionDate(filters.from, dateFormat)}`,
        onRemove: () => updateFiltersInUrl({ ...filters, from: undefined }),
      });
    }
    if (filters.to) {
      chips.push({
        key: 'to',
        label: `Hasta: ${formatShortTransactionDate(filters.to, dateFormat)}`,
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
        label: `Mín: ${formatMoney(filters.minAmount, mainCurrency)}`,
        onRemove: () => updateFiltersInUrl({ ...filters, minAmount: undefined }),
      });
    }
    if (filters.maxAmount) {
      chips.push({
        key: 'maxAmount',
        label: `Máx: ${formatMoney(filters.maxAmount, mainCurrency)}`,
        onRemove: () => updateFiltersInUrl({ ...filters, maxAmount: undefined }),
      });
    }

    return chips;
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [filters, categoryNamesById, accountNamesById, mainCurrency, dateFormat]);

  const handleCloseToast = () => {
    setLocalToast(null);
    setDismissedToast(true);
  };

  const backendInitialErrorMessage =
    transactionsQuery.error instanceof ApiRequestError && transactionsQuery.error.status === 400
      ? transactionsQuery.error.apiError?.message ?? 'Revisa los filtros aplicados.'
      : null;

  return (
    <main className="min-h-dvh bg-monei-bg pb-28 text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 pt-6 sm:max-w-lg sm:pt-10 md:max-w-2xl">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="min-w-0 space-y-1">
            <Link
              to="/"
              className="inline-flex min-h-11 items-center text-xs font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
            >
              ← Volver al inicio
            </Link>
            <h1 className="text-2xl font-bold tracking-tight text-monei-text">Movimientos</h1>
            <p className="text-sm text-monei-muted">
              Consulta tus movimientos ordenados del más reciente al más antiguo.
            </p>
          </div>
          <ProfileMenu />
        </header>

        {toastMessage ? (
          <div
            role="status"
            className="mb-4 flex items-center justify-between gap-3 rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm font-medium text-monei-income"
          >
            <span>{toastMessage}</span>
            <button
              type="button"
              onClick={handleCloseToast}
              aria-label="Cerrar notificación"
              className="min-h-11 rounded-xl px-3 text-xs font-semibold text-monei-income transition hover:bg-monei-income/15"
            >
              Cerrar
            </button>
          </div>
        ) : null}

        <div className="mb-3">
          <div className="relative flex items-center">
            <svg
              aria-hidden="true"
              viewBox="0 0 24 24"
              fill="none"
              stroke="currentColor"
              strokeWidth={2}
              strokeLinecap="round"
              strokeLinejoin="round"
              className="pointer-events-none absolute left-3.5 h-4 w-4 text-monei-muted"
            >
              <circle cx="11" cy="11" r="8" />
              <path d="m21 21-4.3-4.3" />
            </svg>
            <input
              id="transactions-search"
              type="search"
              maxLength={MAX_SEARCH_QUERY_LENGTH}
              value={searchInput}
              onChange={(event) => setSearchInput(event.target.value)}
              aria-label="Buscar movimientos por nota o etiquetas"
              placeholder="Buscar por nota o etiqueta…"
              className="monei-input py-2.5 pl-10 pr-12 text-sm sm:text-base"
            />
            {searchInput.length > 0 ? (
              <button
                type="button"
                onClick={handleClearSearch}
                aria-label="Borrar búsqueda"
                className="absolute right-1 inline-flex min-h-11 min-w-11 items-center justify-center rounded-xl text-lg text-monei-muted transition hover:bg-white/5 hover:text-monei-text focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
              >
                ×
              </button>
            ) : null}
          </div>
        </div>

        <div className="mb-4 grid grid-cols-2 gap-2.5 sm:grid-cols-3">
          <Link
            to="/movimientos/nuevo"
            className="monei-btn-primary col-span-2 px-4 py-2.5 text-center text-sm sm:col-span-1"
          >
            + Nuevo movimiento
          </Link>
          <button
            type="button"
            onClick={() => setIsFiltersOpen(true)}
            className={
              filtersActive
                ? 'inline-flex min-h-11 items-center justify-center gap-1.5 rounded-2xl border border-monei-lime/45 bg-monei-lime/15 px-4 py-2.5 text-center text-sm font-semibold text-monei-lime transition hover:bg-monei-lime/22 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime'
                : 'monei-btn-secondary gap-1.5 px-4 py-2.5 text-center text-sm'
            }
          >
            {activeFilterCount > 0 ? `Filtros (${activeFilterCount})` : 'Filtros'}
          </button>
          <Link
            to="/cuentas"
            className="monei-btn-secondary px-4 py-2.5 text-center text-sm"
          >
            Ver cuentas
          </Link>
        </div>

        {activeChips.length > 0 ? (
          <section aria-label="Filtros activos" className="mb-4 flex flex-wrap items-center gap-2">
            {activeChips.map((chip) => (
              <span
                key={chip.key}
                className="inline-flex items-center gap-1 rounded-full border border-monei-lime/35 bg-monei-lime/12 py-1 pl-3 pr-1.5 text-xs font-semibold text-monei-lime"
              >
                <span>{chip.label}</span>
                <button
                  type="button"
                  onClick={chip.onRemove}
                  aria-label={`Quitar filtro ${chip.label}`}
                  className="inline-flex h-7 w-7 items-center justify-center rounded-full text-monei-lime transition hover:bg-monei-lime/20 focus-visible:outline-2 focus-visible:outline-monei-lime"
                >
                  ×
                </button>
              </span>
            ))}
            <button
              type="button"
              onClick={clearAllFilters}
              className="min-h-11 rounded-2xl px-3 text-xs font-semibold text-monei-muted underline-offset-2 transition hover:text-monei-lime hover:underline focus-visible:outline-2 focus-visible:outline-monei-lime"
            >
              Limpiar filtros
            </button>
          </section>
        ) : null}

        {hasUrlValidationError ? (
          <section role="alert" className="monei-card space-y-4 border-monei-expense/35 p-5">
            <div className="space-y-1">
              <p className="text-base font-semibold text-monei-text">
                Los filtros ingresados no son válidos
              </p>
              <p className="text-sm text-monei-expense">{urlErrorMessage}</p>
            </div>
            <button
              type="button"
              onClick={clearAllFilters}
              className="monei-btn-primary w-full px-4 py-3 text-base"
            >
              Limpiar filtros
            </button>
          </section>
        ) : transactionsQuery.isLoading ? (
          <section role="status" aria-live="polite" className="monei-card space-y-3 p-5">
            <div className="flex items-center gap-2.5">
              <span
                aria-hidden="true"
                className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
              />
              <p className="text-base font-semibold text-monei-text">Cargando tus movimientos…</p>
            </div>
            <p className="text-sm text-monei-muted">Estamos consultando tu historial reciente.</p>
            <div aria-hidden="true" className="space-y-2 pt-1">
              <div className="h-3 w-3/4 animate-pulse rounded-full bg-monei-elevated" />
              <div className="h-3 w-1/2 animate-pulse rounded-full bg-monei-elevated" />
            </div>
          </section>
        ) : transactionsQuery.isError && !transactionsQuery.data ? (
          <section role="alert" className="monei-card space-y-4 border-monei-expense/35 p-5">
            <div className="space-y-1">
              <p className="text-base font-semibold text-monei-text">
                {backendInitialErrorMessage
                  ? 'Los filtros ingresados no son válidos'
                  : 'No pudimos cargar tus movimientos'}
              </p>
              <p className="text-sm text-monei-muted">
                {backendInitialErrorMessage ?? 'Revisa tu conexión e intenta de nuevo.'}
              </p>
            </div>
            <div className="flex flex-col gap-2 sm:flex-row">
              {filtersActive ? (
                <button
                  type="button"
                  onClick={clearAllFilters}
                  className="monei-btn-secondary flex-1 px-4 py-3 text-base"
                >
                  Limpiar filtros
                </button>
              ) : null}
              <button
                type="button"
                onClick={() => void transactionsQuery.refetch()}
                disabled={transactionsQuery.isFetching}
                className="monei-btn-primary flex-1 px-4 py-3 text-base"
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
                className="monei-card-forest p-5"
              >
                <div className="grid grid-cols-1 gap-2.5 sm:grid-cols-3">
                  <div className="rounded-2xl border border-monei-border bg-monei-surface/75 px-3.5 py-3">
                    <span className="block text-xs font-medium text-monei-muted">Ingresos</span>
                    <MoneyText
                      as="span"
                      amount={totals.income}
                      type="INCOME"
                      className="mt-0.5 block text-lg font-bold tracking-tight"
                    />
                  </div>
                  <div className="rounded-2xl border border-monei-border bg-monei-surface/75 px-3.5 py-3">
                    <span className="block text-xs font-medium text-monei-muted">Gastos</span>
                    <MoneyText
                      as="span"
                      amount={totals.expense}
                      type="EXPENSE"
                      className="mt-0.5 block text-lg font-bold tracking-tight"
                    />
                  </div>
                  <div className="rounded-2xl border border-monei-border bg-monei-surface/75 px-3.5 py-3">
                    <span className="block text-xs font-medium text-monei-muted">Neto</span>
                    <MoneyText
                      as="span"
                      amount={totals.net}
                      type="BALANCE"
                      className="mt-0.5 block text-lg font-bold tracking-tight"
                    />
                  </div>
                </div>
                <p className="mt-3 text-[11px] text-monei-text/70">
                  Totales del conjunto filtrado (sin incluir transferencias).
                </p>
              </section>
            ) : null}

            {transactions.length === 0 ? (
              filtersActive ? (
                <EmptyState
                  icon="search"
                  title="No encontramos movimientos con estos filtros"
                  description="Prueba ajustando el rango de fechas, categorías o cuentas seleccionadas."
                  action={{ label: 'Limpiar filtros', onClick: clearAllFilters }}
                />
              ) : filters.q ? (
                <EmptyState
                  icon="search"
                  title={`No encontramos movimientos para «${filters.q}»`}
                  description="Prueba con otras palabras o revisa la búsqueda."
                  action={{ label: 'Ver todos los movimientos', onClick: handleClearSearch }}
                />
              ) : hasNoActiveAccounts ? (
                <EmptyState
                  icon="accounts"
                  title="Aún no tienes movimientos registrados"
                  description="Primero crea una cuenta con su saldo inicial para empezar a registrar tus gastos e ingresos."
                  action={{ label: 'Crear mi primera cuenta', to: '/cuentas' }}
                />
              ) : (
                <EmptyState
                  icon="transactions"
                  title="Aún no tienes movimientos registrados"
                  description="Cuando registres tu primer gasto, ingreso o transferencia, lo verás aquí ordenado por fecha."
                  action={{ label: 'Registrar mi primer movimiento', to: '/movimientos/nuevo' }}
                />
              )
            ) : (
              <>
                <p className="text-xs font-medium text-monei-muted">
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
                        className="px-1 text-xs font-semibold uppercase tracking-wider text-monei-muted"
                      >
                        <time dateTime={group.date}>{group.heading}</time>
                      </h2>

                      <ul className="space-y-2.5">
                        {group.items.map((tx) => {
                          const title = getTransactionTitle(tx);
                          const typeBadge = TYPE_BADGE_MAP[tx.type];
                          const shortDate = formatShortTransactionDate(tx.occurredOn, dateFormat);

                          return (
                            <li
                              key={tx.id}
                              className="monei-card p-4 transition hover:border-monei-border-strong"
                            >
                              <div className="flex items-start justify-between gap-2.5 sm:gap-3">
                                <div className="flex min-w-0 flex-1 items-start gap-3">
                                  {tx.type === 'TRANSFER' ? (
                                    <span
                                      aria-hidden="true"
                                      className="mt-0.5 inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-full border border-monei-border-strong bg-monei-navy text-monei-text"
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
                                      className="mt-0.5 inline-flex h-11 w-11 shrink-0 items-center justify-center rounded-full text-white ring-2 ring-white/10"
                                      style={{ backgroundColor: tx.categoryColor ?? '#1B3A2B' }}
                                    >
                                      <CategoryIcon
                                        icon={tx.categoryIcon ?? 'ellipsis'}
                                        className="h-5 w-5"
                                      />
                                    </span>
                                  )}

                                  <div className="min-w-0 flex-1 space-y-1">
                                    <div className="flex flex-wrap items-center gap-1.5">
                                      <Link
                                        to={`/movimientos/${tx.id}`}
                                        state={{ returnTo: currentListUrl }}
                                        onClick={() => savedScrollByListUrl.set(currentListUrl, window.scrollY)}
                                        className="inline-flex min-h-11 max-w-full items-center truncate text-base font-semibold text-monei-text transition hover:text-monei-lime focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                                      >
                                        {title}
                                      </Link>
                                      <span
                                        className={`inline-flex items-center rounded-full border px-2 py-0.5 text-[11px] font-semibold ${typeBadge.className}`}
                                      >
                                        {typeBadge.label}
                                      </span>
                                      {tx.source === 'WHATSAPP' ? (
                                        <span className="inline-flex items-center rounded-full border border-monei-lime/35 bg-monei-lime/12 px-2 py-0.5 text-[11px] font-semibold text-monei-lime">
                                          WhatsApp
                                        </span>
                                      ) : null}
                                    </div>

                                    <p className="text-xs text-monei-muted">
                                      {tx.type === 'TRANSFER'
                                        ? `Entre cuentas · ${shortDate}`
                                        : `${tx.accountName ?? 'Cuenta'} · ${shortDate}`}
                                    </p>

                                    {tx.note ? (
                                      <p className="break-words text-sm text-monei-text/85">
                                        {tx.note}
                                      </p>
                                    ) : null}

                                    {tx.tags.length > 0 ? (
                                      <div className="flex flex-wrap gap-1.5 pt-0.5">
                                        {tx.tags.map((tag) => (
                                          <span
                                            key={tag.id}
                                            className="rounded-full border border-monei-border bg-monei-elevated px-2.5 py-0.5 text-xs font-medium text-monei-muted"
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
                                    currency={settings?.mainCurrency ?? tx.currency}
                                    type={tx.type}
                                    className="text-right text-base font-bold sm:text-lg"
                                  />
                                  <div className="flex items-center gap-0.5">
                                    <Link
                                      to={`/movimientos/${tx.id}/editar`}
                                      state={{ returnTo: currentListUrl }}
                                      aria-label={`Editar movimiento ${title}`}
                                      className="inline-flex min-h-11 items-center rounded-xl px-2.5 text-xs font-semibold text-monei-lime transition hover:bg-monei-lime/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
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
                                      className="inline-flex min-h-11 items-center rounded-xl px-2.5 text-xs font-semibold text-monei-expense transition hover:bg-monei-expense/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-expense"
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
                  <div role="alert" className="monei-card space-y-3 border-monei-expense/35 p-4">
                    <p className="text-sm font-medium text-monei-expense">
                      No pudimos cargar más movimientos. Revisa tu conexión e intenta de nuevo.
                    </p>
                    <button
                      type="button"
                      onClick={() => void fetchNextPage()}
                      disabled={isFetchingNextPage}
                      className="monei-btn-primary w-full px-4 py-2.5 text-sm"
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
                      className="monei-btn-secondary w-full px-4 py-2.5 text-sm"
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
            updateFiltersInUrl({ ...nextFilters, q: filters.q });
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
