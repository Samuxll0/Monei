import { useInfiniteQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useLocation } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { MoneyText } from '../../shared/money/MoneyText';
import {
  ACCOUNTS_ARCHIVED_QUERY_KEY,
  ACCOUNTS_QUERY_KEY,
} from '../accounts/accountsApi';
import { ProfileMenu } from '../auth/ProfileMenu';
import { CATEGORIES_QUERY_KEY } from '../categories/categoriesApi';
import { CategoryIcon } from '../categories/CategoryIcon';
import { DeleteTransactionDialog } from './DeleteTransactionDialog';
import {
  deduplicateTransactionsById,
  formatShortTransactionDate,
  groupTransactionsByDate,
} from './transactionDateFormat';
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

export function TransactionsPage() {
  const location = useLocation();
  const queryClient = useQueryClient();
  const [dismissedToast, setDismissedToast] = useState(false);
  const [localToast, setLocalToast] = useState<string | null>(null);
  const [deletingTransaction, setDeletingTransaction] = useState<TransactionItem | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const loadMoreSentinelRef = useRef<HTMLDivElement | null>(null);

  const locationState = (location.state as LocationState | null) ?? null;
  const toastMessage = localToast ?? (!dismissedToast ? locationState?.toastMessage : undefined);

  const transactionsQuery = useInfiniteQuery({
    queryKey: [...TRANSACTIONS_QUERY_KEY, 'infinite', PAGE_SIZE],
    initialPageParam: 0,
    queryFn: ({ pageParam }) => listTransactions(pageParam, PAGE_SIZE),
    getNextPageParam: (lastPage) => (lastPage.hasNext ? lastPage.page + 1 : undefined),
  });

  const transactions = useMemo(() => {
    const flattened = transactionsQuery.data?.pages.flatMap((page) => page.content) ?? [];
    return deduplicateTransactionsById(flattened);
  }, [transactionsQuery.data]);

  const dayGroups = useMemo(() => groupTransactionsByDate(transactions), [transactions]);
  const totalElements = transactionsQuery.data?.pages[0]?.totalElements ?? 0;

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
    if (!hasNextPage || isFetchingNextPage || isFetchNextPageError) {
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
  }, [hasNextPage, isFetchingNextPage, isFetchNextPageError, fetchNextPage]);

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

  const handleCloseToast = () => {
    setLocalToast(null);
    setDismissedToast(true);
  };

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

        <div className="mb-5 grid grid-cols-2 gap-2">
          <Link
            to="/movimientos/nuevo"
            className="inline-flex min-h-11 items-center justify-center rounded-xl bg-teal-700 px-4 py-2.5 text-center text-sm font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
          >
            + Nuevo movimiento
          </Link>
          <Link
            to="/cuentas"
            className="inline-flex min-h-11 items-center justify-center rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-center text-sm font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
          >
            Ver cuentas
          </Link>
        </div>

        {transactionsQuery.isLoading ? (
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
                No pudimos cargar tus movimientos
              </p>
              <p className="text-sm text-slate-600">
                Revisa tu conexión e intenta de nuevo.
              </p>
            </div>
            <button
              type="button"
              onClick={() => void transactionsQuery.refetch()}
              disabled={transactionsQuery.isFetching}
              className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
            >
              {transactionsQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
            </button>
          </section>
        ) : transactions.length === 0 ? (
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
        ) : (
          <div className="space-y-5">
            <p className="text-xs font-medium text-slate-500">
              {totalElements === 1
                ? '1 movimiento registrado'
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
          </div>
        )}
      </div>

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
