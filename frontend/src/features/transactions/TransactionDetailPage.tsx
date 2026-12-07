import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { MoneyText } from '../../shared/money/MoneyText';
import {
  ACCOUNTS_ARCHIVED_QUERY_KEY,
  ACCOUNTS_QUERY_KEY,
} from '../accounts/accountsApi';
import { ProfileMenu } from '../auth/ProfileMenu';
import { CATEGORIES_QUERY_KEY } from '../categories/categoriesApi';
import { CategoryIcon } from '../categories/CategoryIcon';
import { useOptionalSettings } from '../settings/useSettings';
import { STATS_QUERY_KEY } from '../stats/statsApi';
import { DeleteTransactionDialog } from './DeleteTransactionDialog';
import {
  formatDayHeading,
  formatShortTransactionDate,
} from './transactionDateFormat';
import {
  deleteTransaction,
  getTransaction,
  type TransactionSource,
  type TransactionType,
  TRANSACTIONS_QUERY_KEY,
} from './transactionsApi';

const TYPE_META: Record<
  TransactionType,
  { label: string; badgeClass: string; heroClass: string }
> = {
  EXPENSE: {
    label: 'Gasto',
    badgeClass: 'border-monei-expense/30 bg-monei-expense/15 text-monei-expense',
    heroClass: 'monei-card',
  },
  INCOME: {
    label: 'Ingreso',
    badgeClass: 'border-monei-income/30 bg-monei-income/15 text-monei-income',
    heroClass: 'monei-card-forest',
  },
  TRANSFER: {
    label: 'Transferencia',
    badgeClass: 'border-monei-border-strong bg-monei-elevated text-monei-text',
    heroClass: 'monei-card-navy',
  },
};

const SOURCE_LABELS: Record<TransactionSource, string> = {
  APP: 'App',
  WHATSAPP: 'WhatsApp',
  RECURRING: 'Recurrente',
  IMPORT: 'Importado',
};

function resolveReturnTo(state: unknown): string {
  const candidate = (state as { returnTo?: unknown } | null)?.returnTo;
  if (
    typeof candidate === 'string' &&
    candidate.startsWith('/movimientos') &&
    !candidate.startsWith('//')
  ) {
    return candidate;
  }
  return '/movimientos';
}

function getDeleteErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return error.apiError?.message ?? 'No pudimos eliminar el movimiento. Intenta de nuevo.';
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

export function TransactionDetailPage() {
  const settings = useOptionalSettings();
  const dateFormat = settings?.dateFormat ?? 'DD/MM/YYYY';
  const { id: idParam } = useParams<{ id: string }>();
  const location = useLocation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();

  const [isDeleteDialogOpen, setIsDeleteDialogOpen] = useState(false);
  const [deleteError, setDeleteError] = useState<string | null>(null);

  const parsedId = idParam && /^\d+$/.test(idParam) ? Number(idParam) : null;
  const hasInvalidId = parsedId === null || parsedId <= 0;
  const returnTo = resolveReturnTo(location.state);

  const detailQuery = useQuery({
    queryKey: [...TRANSACTIONS_QUERY_KEY, 'detail', parsedId],
    queryFn: () => getTransaction(parsedId!),
    enabled: !hasInvalidId,
    retry: false,
  });

  const deleteMutation = useMutation({
    mutationFn: deleteTransaction,
    onSuccess: async () => {
      setDeleteError(null);
      setIsDeleteDialogOpen(false);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: TRANSACTIONS_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: ACCOUNTS_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: ACCOUNTS_ARCHIVED_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: CATEGORIES_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: STATS_QUERY_KEY }),
      ]);
      navigate(returnTo, {
        replace: true,
        state: {
          toastMessage: 'Movimiento eliminado correctamente.',
          restoreScroll: true,
        },
      });
    },
    onError: (error) => {
      setDeleteError(getDeleteErrorMessage(error));
    },
  });

  const isNotFound =
    hasInvalidId ||
    (detailQuery.isError &&
      detailQuery.error instanceof ApiRequestError &&
      detailQuery.error.status === 404);

  const tx = detailQuery.data;

  return (
    <main className="min-h-dvh bg-monei-bg pb-28 text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 pt-6 sm:max-w-lg sm:pt-10 md:max-w-2xl">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="min-w-0 space-y-1">
            <Link
              to={returnTo}
              state={{ restoreScroll: true }}
              className="inline-flex min-h-11 items-center text-xs font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
            >
              ← Volver a movimientos
            </Link>
            <h1 className="text-2xl font-bold tracking-tight text-monei-text">
              Detalle del movimiento
            </h1>
          </div>
          <ProfileMenu />
        </header>

        {detailQuery.isLoading ? (
          <section role="status" aria-live="polite" className="monei-card space-y-3 p-5">
            <div className="flex items-center gap-2.5">
              <span
                aria-hidden="true"
                className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
              />
              <p className="text-base font-semibold text-monei-text">Cargando movimiento…</p>
            </div>
            <p className="text-sm text-monei-muted">
              Estamos consultando la información completa del movimiento.
            </p>
            <div aria-hidden="true" className="space-y-2 pt-1">
              <div className="h-3 w-3/4 animate-pulse rounded-full bg-monei-elevated" />
              <div className="h-3 w-1/2 animate-pulse rounded-full bg-monei-elevated" />
            </div>
          </section>
        ) : isNotFound || !tx ? (
          detailQuery.isError && !isNotFound ? (
            <section role="alert" className="monei-card space-y-4 border-monei-expense/35 p-5">
              <div className="space-y-1">
                <p className="text-base font-semibold text-monei-text">
                  No pudimos cargar el movimiento
                </p>
                <p className="text-sm text-monei-muted">
                  Revisa tu conexión e intenta nuevamente.
                </p>
              </div>
              <button
                type="button"
                onClick={() => void detailQuery.refetch()}
                disabled={detailQuery.isFetching}
                className="monei-btn-primary w-full px-4 py-3 text-base"
              >
                {detailQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
              </button>
            </section>
          ) : (
            <section
              role="alert"
              className="monei-card space-y-4 border-monei-expense/35 p-6 text-center"
            >
              <h2 className="text-lg font-semibold text-monei-text">Movimiento no encontrado</h2>
              <p className="text-sm text-monei-muted">
                Es posible que haya sido eliminado o que no pertenezca a tu cuenta.
              </p>
              <Link
                to={returnTo}
                state={{ restoreScroll: true }}
                className="monei-btn-primary w-full px-4 py-3 text-base"
              >
                Volver a movimientos
              </Link>
            </section>
          )
        ) : (
          <div className="space-y-5">
            {(() => {
              const typeMeta = TYPE_META[tx.type];
              const isTransfer = tx.type === 'TRANSFER';
              const displayCurrency = settings?.mainCurrency ?? tx.currency;
              const categoryDisplay = tx.categoryParentName
                ? `${tx.categoryParentName} › ${tx.categoryName ?? ''}`
                : (tx.categoryName ?? 'Sin categoría');

              return (
                <>
                  <section aria-label="Resumen del movimiento" className={`${typeMeta.heroClass} p-6`}>
                    <div className="flex items-start justify-between gap-3">
                      <div className="flex items-center gap-3.5">
                        {isTransfer ? (
                          <span
                            aria-hidden="true"
                            className="inline-flex h-14 w-14 shrink-0 items-center justify-center rounded-full border border-monei-border-strong bg-monei-surface/60 text-monei-text"
                          >
                            <svg
                              viewBox="0 0 24 24"
                              fill="none"
                              stroke="currentColor"
                              strokeWidth={2}
                              strokeLinecap="round"
                              strokeLinejoin="round"
                              className="h-6 w-6"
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
                            className="inline-flex h-14 w-14 shrink-0 items-center justify-center rounded-full text-white ring-2 ring-white/15"
                            style={{ backgroundColor: tx.categoryColor ?? '#1B3A2B' }}
                          >
                            <CategoryIcon icon={tx.categoryIcon ?? 'ellipsis'} className="h-6 w-6" />
                          </span>
                        )}
                        <div className="space-y-1">
                          <span
                            className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-semibold ${typeMeta.badgeClass}`}
                          >
                            {typeMeta.label}
                          </span>
                          <p className="text-xs text-monei-text/75">
                            {formatShortTransactionDate(tx.occurredOn, dateFormat)} · {displayCurrency}
                          </p>
                        </div>
                      </div>
                    </div>

                    <div className="mt-5">
                      <MoneyText
                        as="p"
                        amount={tx.amount}
                        currency={displayCurrency}
                        type={tx.type}
                        className="text-4xl font-bold tracking-tight"
                      />
                    </div>
                  </section>

                  <section aria-label="Información detallada" className="monei-card p-5">
                    <dl className="divide-y divide-monei-border text-sm">
                      <div className="flex items-start justify-between gap-4 py-3 first:pt-0">
                        <dt className="text-monei-muted">Fecha</dt>
                        <dd className="text-right font-medium text-monei-text">
                          {formatDayHeading(tx.occurredOn)} ({formatShortTransactionDate(tx.occurredOn, dateFormat)})
                        </dd>
                      </div>

                      {isTransfer ? (
                        <>
                          <div className="flex items-start justify-between gap-4 py-3">
                            <dt className="text-monei-muted">Cuenta origen</dt>
                            <dd className="flex flex-wrap items-center justify-end gap-2 text-right font-medium text-monei-text">
                              <span>{tx.accountName ?? 'Cuenta'}</span>
                              {tx.accountArchived ? (
                                <span className="rounded-full border border-monei-border-strong bg-monei-elevated px-2 py-0.5 text-[11px] font-semibold text-monei-muted">
                                  Archivada
                                </span>
                              ) : null}
                            </dd>
                          </div>
                          <div className="flex items-start justify-between gap-4 py-3">
                            <dt className="text-monei-muted">Cuenta destino</dt>
                            <dd className="flex flex-wrap items-center justify-end gap-2 text-right font-medium text-monei-text">
                              <span>{tx.toAccountName ?? 'Cuenta'}</span>
                              {tx.toAccountArchived ? (
                                <span className="rounded-full border border-monei-border-strong bg-monei-elevated px-2 py-0.5 text-[11px] font-semibold text-monei-muted">
                                  Archivada
                                </span>
                              ) : null}
                            </dd>
                          </div>
                        </>
                      ) : (
                        <>
                          <div className="flex items-start justify-between gap-4 py-3">
                            <dt className="text-monei-muted">Cuenta</dt>
                            <dd className="flex flex-wrap items-center justify-end gap-2 text-right font-medium text-monei-text">
                              <span>{tx.accountName ?? 'Cuenta'}</span>
                              {tx.accountArchived ? (
                                <span className="rounded-full border border-monei-border-strong bg-monei-elevated px-2 py-0.5 text-[11px] font-semibold text-monei-muted">
                                  Archivada
                                </span>
                              ) : null}
                            </dd>
                          </div>
                          <div className="flex items-start justify-between gap-4 py-3">
                            <dt className="text-monei-muted">Categoría</dt>
                            <dd className="text-right font-medium text-monei-text">
                              {categoryDisplay}
                            </dd>
                          </div>
                        </>
                      )}

                      <div className="flex items-start justify-between gap-4 py-3">
                        <dt className="text-monei-muted">Origen</dt>
                        <dd className="text-right font-medium text-monei-text">
                          {SOURCE_LABELS[tx.source]}
                        </dd>
                      </div>

                      <div className="space-y-1.5 py-3">
                        <dt className="text-monei-muted">Nota</dt>
                        <dd className="break-words font-medium text-monei-text">
                          {tx.note ? tx.note : <span className="text-monei-muted">Sin nota</span>}
                        </dd>
                      </div>

                      <div className="space-y-2 py-3 last:pb-0">
                        <dt className="text-monei-muted">Etiquetas</dt>
                        <dd>
                          {tx.tags.length > 0 ? (
                            <div className="flex flex-wrap gap-1.5">
                              {tx.tags.map((tag) => (
                                <span
                                  key={tag.id}
                                  className="rounded-full border border-monei-border bg-monei-elevated px-2.5 py-1 text-xs font-medium text-monei-text"
                                >
                                  #{tag.name}
                                </span>
                              ))}
                            </div>
                          ) : (
                            <span className="text-monei-muted">Sin etiquetas</span>
                          )}
                        </dd>
                      </div>
                    </dl>
                  </section>

                  <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
                    <Link
                      to={`/movimientos/${tx.id}/editar`}
                      state={{ returnTo }}
                      className="monei-btn-primary w-full px-4 py-3 text-base"
                    >
                      Editar
                    </Link>
                    <button
                      type="button"
                      disabled={deleteMutation.isPending}
                      onClick={() => {
                        setDeleteError(null);
                        setIsDeleteDialogOpen(true);
                      }}
                      className="monei-btn-danger w-full px-4 py-3 text-base"
                    >
                      Eliminar
                    </button>
                  </div>
                </>
              );
            })()}
          </div>
        )}
      </div>

      {tx && isDeleteDialogOpen ? (
        <DeleteTransactionDialog
          transaction={tx}
          isSubmitting={deleteMutation.isPending}
          error={deleteError}
          onCancel={() => {
            setDeleteError(null);
            setIsDeleteDialogOpen(false);
          }}
          onConfirm={() => deleteMutation.mutate(tx.id)}
        />
      ) : null}
    </main>
  );
}
