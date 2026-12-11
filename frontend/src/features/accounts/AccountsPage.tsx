import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { MoneyText } from '../../shared/money/MoneyText';
import { EmptyState } from '../../shared/ui/EmptyState';
import { ProfileMenu } from '../auth/ProfileMenu';
import { useOptionalSettings } from '../settings/useSettings';
import { AccountForm, AccountTypeIcon } from './AccountForm';
import { DeleteAccountDialog } from './DeleteAccountDialog';
import {
  ACCOUNTS_ARCHIVED_QUERY_KEY,
  ACCOUNTS_QUERY_KEY,
  createAccount,
  deleteAccount,
  getAccountTypeLabel,
  listAccounts,
  setDefaultAccount,
  unarchiveAccount,
  updateAccount,
  type AccountWithBalance,
  type CreateAccountPayload,
  type UpdateAccountPayload,
} from './accountsApi';

const ACCOUNT_CARD_VARIANTS = [
  { cardClass: 'monei-card-lime', isLime: true },
  { cardClass: 'monei-card-forest', isLime: false },
  { cardClass: 'monei-card-navy', isLime: false },
] as const;

export function AccountsPage() {
  const queryClient = useQueryClient();
  const settings = useOptionalSettings();
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [editingAccount, setEditingAccount] = useState<AccountWithBalance | null>(null);
  const [deletingAccount, setDeletingAccount] = useState<AccountWithBalance | null>(null);
  const [isArchivedOpen, setIsArchivedOpen] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const [archivedError, setArchivedError] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);
  const [feedbackBanner, setFeedbackBanner] = useState<string | null>(null);

  const accountsQuery = useQuery({
    queryKey: ACCOUNTS_QUERY_KEY,
    queryFn: () => listAccounts(false),
  });

  const archivedAccountsQuery = useQuery({
    queryKey: ACCOUNTS_ARCHIVED_QUERY_KEY,
    queryFn: () => listAccounts(true),
    enabled: isArchivedOpen,
  });

  const createMutation = useMutation({
    mutationFn: createAccount,
    onSuccess: async (created) => {
      await queryClient.invalidateQueries({ queryKey: ACCOUNTS_QUERY_KEY });
      setServerError(null);
      setFeedbackBanner(`Cuenta «${created.name}» creada correctamente.`);
      setIsCreateOpen(false);
    },
    onError: (error) => {
      if (error instanceof ApiRequestError) {
        setServerError(error.message);
      } else {
        setServerError('No pudimos crear la cuenta. Revisa tu conexión e intenta de nuevo.');
      }
    },
  });

  const updateMutation = useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: UpdateAccountPayload }) =>
      updateAccount(id, payload),
    onSuccess: async (updated) => {
      await queryClient.invalidateQueries({ queryKey: ACCOUNTS_QUERY_KEY });
      setServerError(null);
      setFeedbackBanner(`Cuenta «${updated.name}» actualizada correctamente.`);
      setEditingAccount(null);
    },
    onError: (error) => {
      if (error instanceof ApiRequestError) {
        setServerError(error.message);
      } else {
        setServerError('No pudimos actualizar la cuenta. Revisa tu conexión e intenta de nuevo.');
      }
    },
  });

  const deleteMutation = useMutation({
    mutationFn: deleteAccount,
    onSuccess: async (result, deletedId) => {
      const targetName = deletingAccount?.name ?? 'la cuenta';
      await queryClient.invalidateQueries({ queryKey: ACCOUNTS_QUERY_KEY });
      if (editingAccount?.id === deletedId) {
        setEditingAccount(null);
      }
      setDeleteError(null);
      setDeletingAccount(null);
      setFeedbackBanner(
        result.archived
          ? `Cuenta «${targetName}» archivada. Su historial se conserva.`
          : `Cuenta «${targetName}» eliminada.`,
      );
    },
    onError: (error) => {
      if (error instanceof ApiRequestError) {
        setDeleteError(error.message);
      } else {
        setDeleteError('No pudimos completar la acción. Revisa tu conexión e intenta de nuevo.');
      }
    },
  });

  const unarchiveMutation = useMutation({
    mutationFn: unarchiveAccount,
    onSuccess: async (restored) => {
      await queryClient.invalidateQueries({ queryKey: ACCOUNTS_QUERY_KEY });
      setArchivedError(null);
      setActionError(null);
      setFeedbackBanner(`Cuenta «${restored.name}» restaurada correctamente.`);
    },
    onError: (error) => {
      if (error instanceof ApiRequestError) {
        setArchivedError(error.message);
      } else {
        setArchivedError('No pudimos restaurar la cuenta. Revisa tu conexión e intenta de nuevo.');
      }
    },
  });

  const setDefaultMutation = useMutation({
    mutationFn: setDefaultAccount,
    onSuccess: async (updated) => {
      await queryClient.invalidateQueries({ queryKey: ACCOUNTS_QUERY_KEY });
      setActionError(null);
      setFeedbackBanner(`Cuenta «${updated.name}» marcada como predeterminada.`);
    },
    onError: (error) => {
      if (error instanceof ApiRequestError) {
        setActionError(error.message);
      } else {
        setActionError(
          'No pudimos cambiar la cuenta predeterminada. Revisa tu conexión e intenta de nuevo.',
        );
      }
    },
  });

  const handleOpenCreateForm = () => {
    setServerError(null);
    setFeedbackBanner(null);
    setEditingAccount(null);
    setIsCreateOpen(true);
  };

  const handleOpenEditForm = (account: AccountWithBalance) => {
    setServerError(null);
    setFeedbackBanner(null);
    setIsCreateOpen(false);
    setEditingAccount(account);
  };

  const handleCloseForm = () => {
    setServerError(null);
    setIsCreateOpen(false);
    setEditingAccount(null);
  };

  const handleCreateAccount = async (payload: CreateAccountPayload) => {
    setServerError(null);
    setFeedbackBanner(null);
    await createMutation.mutateAsync(payload);
  };

  const handleUpdateAccount = async (payload: UpdateAccountPayload) => {
    if (!editingAccount) {
      return;
    }
    setServerError(null);
    setFeedbackBanner(null);
    await updateMutation.mutateAsync({ id: editingAccount.id, payload });
  };

  const handleOpenDeleteDialog = (account: AccountWithBalance) => {
    setDeleteError(null);
    setFeedbackBanner(null);
    setDeletingAccount(account);
  };

  const handleConfirmDelete = () => {
    if (!deletingAccount) {
      return;
    }
    setDeleteError(null);
    deleteMutation.mutate(deletingAccount.id);
  };

  const handleToggleArchived = () => {
    setArchivedError(null);
    setIsArchivedOpen((prev) => !prev);
  };

  const handleUnarchive = (account: AccountWithBalance) => {
    setArchivedError(null);
    setActionError(null);
    setFeedbackBanner(null);
    unarchiveMutation.mutate(account.id);
  };

  const handleSetDefault = (account: AccountWithBalance) => {
    setActionError(null);
    setFeedbackBanner(null);
    setDefaultMutation.mutate(account.id);
  };

  const accounts = accountsQuery.data?.accounts ?? [];
  const archivedAccounts = (archivedAccountsQuery.data?.accounts ?? []).filter(
    (account) => account.archived,
  );
  const summary = accountsQuery.data?.summary;
  const displaySummaryCurrency = settings?.mainCurrency ?? summary?.currency ?? 'COP';
  const isTotalNegative = (summary?.totalBalance ?? 0) < 0;
  const isFormOpen = isCreateOpen || editingAccount !== null;

  return (
    <main className="min-h-dvh bg-monei-bg text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 pt-6 pb-28 sm:max-w-lg sm:pt-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="space-y-1">
            <div className="flex items-center gap-4">
              <Link
                to="/"
                className="inline-flex min-h-11 items-center text-xs font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
              >
                ← Volver al inicio
              </Link>
              <Link
                to="/movimientos"
                className="inline-flex min-h-11 items-center text-xs font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
              >
                Movimientos →
              </Link>
            </div>
            <h1 className="text-2xl font-bold tracking-tight text-monei-text">Mis cuentas</h1>
            <p className="text-sm text-monei-muted">
              Organiza tu efectivo, bancos, billeteras digitales y tarjetas.
            </p>
          </div>
          <ProfileMenu />
        </header>

        {accountsQuery.isLoading ? (
          <section role="status" aria-live="polite" className="monei-card space-y-3 p-5">
            <div className="flex items-center gap-2.5">
              <span
                aria-hidden="true"
                className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
              />
              <p className="text-base font-semibold text-monei-text">Cargando tus cuentas…</p>
            </div>
            <p className="text-sm text-monei-muted">
              Estamos consultando tus saldos actualizados.
            </p>
            <div aria-hidden="true" className="space-y-2 pt-1">
              <div className="h-3 w-3/4 animate-pulse rounded-full bg-monei-elevated" />
              <div className="h-3 w-1/2 animate-pulse rounded-full bg-monei-elevated" />
            </div>
          </section>
        ) : accountsQuery.isError ? (
          <section role="alert" className="monei-card space-y-4 border-monei-expense/35 p-5">
            <div className="space-y-1">
              <p className="text-base font-semibold text-monei-text">
                No pudimos cargar tus cuentas
              </p>
              <p className="text-sm text-monei-muted">Revisa tu conexión e intenta de nuevo.</p>
            </div>
            <button
              type="button"
              onClick={() => void accountsQuery.refetch()}
              disabled={accountsQuery.isFetching}
              className="monei-btn-primary w-full px-4 py-3 text-base"
            >
              {accountsQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
            </button>
          </section>
        ) : (
          <div className="space-y-5">
            {summary ? (
              <section
                aria-label="Saldo total"
                className="monei-card relative overflow-hidden bg-gradient-to-br from-monei-forest/45 via-monei-surface to-monei-surface p-6"
              >
                <div className="flex items-center justify-between gap-2">
                  <p className="text-sm font-medium text-monei-muted">Saldo total</p>
                  <span className="rounded-full border border-monei-border-strong bg-monei-elevated px-3 py-1 text-xs font-semibold text-monei-lime">
                    {displaySummaryCurrency}
                  </span>
                </div>
                <div className="mt-2.5 flex flex-wrap items-baseline gap-2.5">
                  <MoneyText
                    as="p"
                    amount={summary.totalBalance}
                    currency={displaySummaryCurrency}
                    type="BALANCE"
                    className="text-4xl font-bold tracking-tight"
                  />
                  {isTotalNegative ? (
                    <span className="inline-flex items-center rounded-full border border-monei-expense/35 bg-monei-expense/15 px-2.5 py-0.5 text-xs font-semibold text-monei-expense">
                      Saldo negativo
                    </span>
                  ) : null}
                </div>
                <p className="mt-1.5 text-xs text-monei-muted">
                  Suma de tus cuentas activas en {summary.currency}.
                </p>
                {summary.hasMultipleCurrencies && summary.warning ? (
                  <p
                    role="note"
                    className="mt-3 rounded-2xl border border-amber-600/35 bg-amber-500/12 px-3.5 py-2.5 text-xs text-amber-950 dark:border-amber-400/30 dark:bg-amber-400/12 dark:text-amber-200"
                  >
                    {summary.warning}
                  </p>
                ) : null}
              </section>
            ) : null}

            <div className="flex items-center justify-between gap-3">
              <p className="text-sm font-medium text-monei-muted">
                {accounts.length === 0
                  ? 'Aún no tienes cuentas activas'
                  : `${accounts.length} ${accounts.length === 1 ? 'cuenta activa' : 'cuentas activas'}`}
              </p>
              {!isFormOpen ? (
                <button
                  type="button"
                  onClick={handleOpenCreateForm}
                  className="monei-btn-primary px-4 py-2.5 text-sm"
                >
                  Nueva cuenta
                </button>
              ) : null}
            </div>

            {feedbackBanner ? (
              <div
                role="status"
                className="rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm text-monei-income"
              >
                {feedbackBanner}
              </div>
            ) : null}

            {actionError ? (
              <div
                role="alert"
                className="rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
              >
                {actionError}
              </div>
            ) : null}

            {editingAccount ? (
              <AccountForm
                key={`edit-${editingAccount.id}`}
                mode="edit"
                initialValues={{
                  name: editingAccount.name,
                  type: editingAccount.type,
                }}
                onSubmitAccount={handleUpdateAccount}
                onCancel={handleCloseForm}
                serverError={serverError}
                isSubmitting={updateMutation.isPending}
              />
            ) : isCreateOpen ? (
              <AccountForm
                key="create"
                mode="create"
                onSubmitAccount={handleCreateAccount}
                onCancel={handleCloseForm}
                serverError={serverError}
                isSubmitting={createMutation.isPending}
              />
            ) : null}

            {accounts.length === 0 && !isFormOpen ? (
              <EmptyState
                icon="accounts"
                title="Crea tu primera cuenta para empezar"
                description="Aquí verás el saldo de tu efectivo, bancos, billeteras digitales y tarjetas. La primera cuenta que registres quedará marcada como predeterminada."
                action={{ label: 'Crear mi primera cuenta', onClick: handleOpenCreateForm }}
              />
            ) : null}

            {accounts.length > 0 ? (
              <section aria-label="Listado de cuentas" className="space-y-3">
                <ul className="space-y-3">
                  {accounts.map((account, index) => {
                    const isNegative = account.balance < 0;
                    const variant =
                      ACCOUNT_CARD_VARIANTS[index % ACCOUNT_CARD_VARIANTS.length] ??
                      ACCOUNT_CARD_VARIANTS[0];
                    const isLime = variant.isLime;
                    return (
                      <li key={account.id} className={`${variant.cardClass} p-5`}>
                        <div className="flex items-start justify-between gap-3">
                          <div className="flex min-w-0 items-center gap-3">
                            <div
                              className={`flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl ${
                                isLime
                                  ? 'bg-[#0B0D0C]/12 text-[#0B0D0C]'
                                  : 'bg-monei-elevated/80 text-monei-lime'
                              }`}
                            >
                              <AccountTypeIcon type={account.type} className="h-6 w-6" />
                            </div>
                            <div className="min-w-0">
                              <div className="flex flex-wrap items-center gap-2">
                                <p
                                  className={`truncate text-lg font-bold leading-snug ${
                                    isLime ? 'text-[#0B0D0C]' : 'text-monei-text'
                                  }`}
                                >
                                  {account.name}
                                </p>
                                {account.isDefault ? (
                                  <span
                                    className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-xs font-semibold ${
                                      isLime
                                        ? 'bg-[#0B0D0C]/14 text-[#0B0D0C]'
                                        : 'border border-monei-lime/35 bg-monei-lime/18 text-monei-lime'
                                    }`}
                                  >
                                    Predeterminada
                                  </span>
                                ) : null}
                              </div>
                              <p
                                className={`text-xs ${
                                  isLime ? 'text-[#0B0D0C]/75' : 'text-monei-text/75'
                                }`}
                              >
                                {getAccountTypeLabel(account.type)} · {account.currency}
                              </p>
                            </div>
                          </div>
                        </div>

                        <div className="mt-4 flex flex-wrap items-end justify-between gap-2">
                          <div>
                            <p
                              className={`text-[11px] font-medium uppercase tracking-wider ${
                                isLime ? 'text-[#0B0D0C]/65' : 'text-monei-text/65'
                              }`}
                            >
                              Saldo disponible
                            </p>
                            <MoneyText
                              as="p"
                              amount={account.balance}
                              currency={settings?.mainCurrency ?? account.currency}
                              type="BALANCE"
                              className="mt-0.5 text-2xl font-bold tracking-tight"
                            />
                          </div>
                          {isNegative ? (
                            <span
                              className={`inline-flex items-center rounded-full px-2.5 py-0.5 text-[11px] font-semibold ${
                                isLime
                                  ? 'bg-[#991B1B]/15 text-[#7F1D1D]'
                                  : 'border border-monei-expense/35 bg-monei-expense/20 text-monei-expense'
                              }`}
                            >
                              Saldo negativo
                            </span>
                          ) : null}
                        </div>

                        <div
                          className={`mt-4 flex flex-wrap justify-end gap-2 border-t pt-3 ${
                            isLime ? 'border-[#0B0D0C]/12' : 'border-white/10'
                          }`}
                        >
                          {!account.isDefault ? (
                            <button
                              type="button"
                              aria-label={`Marcar ${account.name} como predeterminada`}
                              disabled={setDefaultMutation.isPending}
                              onClick={() => handleSetDefault(account)}
                              className={`inline-flex min-h-11 items-center justify-center rounded-2xl px-3.5 py-2 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime disabled:opacity-60 ${
                                isLime
                                  ? 'bg-[#0B0D0C]/12 text-[#0B0D0C] hover:bg-[#0B0D0C]/20'
                                  : 'border border-monei-lime/35 bg-monei-lime/15 text-monei-lime hover:bg-monei-lime/25'
                              }`}
                            >
                              {setDefaultMutation.isPending &&
                              setDefaultMutation.variables === account.id
                                ? 'Marcando…'
                                : 'Hacer predeterminada'}
                            </button>
                          ) : null}
                          <button
                            type="button"
                            aria-label={`Editar cuenta ${account.name}`}
                            onClick={() => handleOpenEditForm(account)}
                            className={`inline-flex min-h-11 items-center justify-center rounded-2xl px-3.5 py-2 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                              isLime
                                ? 'bg-[#0B0D0C]/12 text-[#0B0D0C] hover:bg-[#0B0D0C]/20'
                                : 'border border-white/15 bg-white/10 text-monei-text hover:bg-white/16'
                            }`}
                          >
                            Editar
                          </button>
                          <button
                            type="button"
                            aria-label={`Eliminar cuenta ${account.name}`}
                            onClick={() => handleOpenDeleteDialog(account)}
                            className={`inline-flex min-h-11 items-center justify-center rounded-2xl px-3.5 py-2 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                              isLime
                                ? 'border border-[#991B1B]/25 bg-[#991B1B]/12 text-[#7F1D1D] hover:bg-[#991B1B]/20'
                                : 'border border-monei-expense/35 bg-monei-expense/15 text-monei-expense hover:bg-monei-expense/25'
                            }`}
                          >
                            Eliminar
                          </button>
                        </div>
                      </li>
                    );
                  })}
                </ul>
              </section>
            ) : null}

            <section aria-label="Cuentas archivadas" className="monei-card p-4">
              <button
                type="button"
                aria-expanded={isArchivedOpen}
                onClick={handleToggleArchived}
                className="flex min-h-11 w-full items-center justify-between gap-3 rounded-2xl px-1 text-left text-sm font-semibold text-monei-text transition hover:text-monei-lime focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
              >
                <span>Archivadas</span>
                <span aria-hidden="true" className="text-xs text-monei-muted">
                  {isArchivedOpen ? '▲' : '▼'}
                </span>
              </button>

              {isArchivedOpen ? (
                <div className="mt-3 space-y-3 border-t border-monei-border pt-3">
                  {archivedError ? (
                    <div
                      role="alert"
                      className="rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                    >
                      {archivedError}
                    </div>
                  ) : null}

                  {archivedAccountsQuery.isLoading ? (
                    <p role="status" className="text-sm text-monei-muted">
                      Cargando cuentas archivadas…
                    </p>
                  ) : archivedAccountsQuery.isError ? (
                    <div role="alert" className="space-y-3">
                      <p className="text-sm text-monei-expense">
                        No pudimos cargar tus cuentas archivadas.
                      </p>
                      <button
                        type="button"
                        onClick={() => void archivedAccountsQuery.refetch()}
                        className="monei-btn-secondary w-full px-4 py-2.5 text-sm"
                      >
                        Reintentar
                      </button>
                    </div>
                  ) : archivedAccounts.length === 0 ? (
                    <p className="text-sm text-monei-muted">No tienes cuentas archivadas.</p>
                  ) : (
                    <ul className="space-y-2.5">
                      {archivedAccounts.map((account) => (
                        <li
                          key={account.id}
                          className="flex items-center justify-between gap-3 rounded-2xl border border-monei-border bg-monei-elevated/70 p-3.5"
                        >
                          <div className="min-w-0">
                            <p className="truncate text-sm font-semibold text-monei-text">
                              {account.name}
                            </p>
                            <p className="text-xs text-monei-muted">
                              {getAccountTypeLabel(account.type)} ·{' '}
                              <MoneyText
                                amount={account.balance}
                                currency={settings?.mainCurrency ?? account.currency}
                                type="NEUTRAL"
                              />
                            </p>
                          </div>
                          <button
                            type="button"
                            aria-label={`Restaurar cuenta ${account.name}`}
                            disabled={unarchiveMutation.isPending}
                            onClick={() => handleUnarchive(account)}
                            className="inline-flex min-h-11 shrink-0 items-center justify-center rounded-2xl border border-monei-lime/40 bg-monei-lime/10 px-3.5 py-2 text-sm font-semibold text-monei-lime transition hover:bg-monei-lime/20 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime disabled:opacity-60"
                          >
                            Restaurar
                          </button>
                        </li>
                      ))}
                    </ul>
                  )}
                </div>
              ) : null}
            </section>
          </div>
        )}
      </div>

      {deletingAccount ? (
        <DeleteAccountDialog
          account={deletingAccount}
          isSubmitting={deleteMutation.isPending}
          error={deleteError}
          onCancel={() => {
            setDeleteError(null);
            setDeletingAccount(null);
          }}
          onConfirm={handleConfirmDelete}
        />
      ) : null}
    </main>
  );
}
