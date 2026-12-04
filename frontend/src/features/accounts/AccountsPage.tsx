import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { MoneyText } from '../../shared/money/MoneyText';
import { ProfileMenu } from '../auth/ProfileMenu';
import { AccountForm, AccountTypeIcon } from './AccountForm';
import { DeleteAccountDialog } from './DeleteAccountDialog';
import {
  ACCOUNTS_ARCHIVED_QUERY_KEY,
  ACCOUNTS_QUERY_KEY,
  createAccount,
  deleteAccount,
  getAccountTypeLabel,
  listAccounts,
  unarchiveAccount,
  updateAccount,
  type AccountWithBalance,
  type CreateAccountPayload,
  type UpdateAccountPayload,
} from './accountsApi';

export function AccountsPage() {
  const queryClient = useQueryClient();
  const [isCreateOpen, setIsCreateOpen] = useState(false);
  const [editingAccount, setEditingAccount] = useState<AccountWithBalance | null>(null);
  const [deletingAccount, setDeletingAccount] = useState<AccountWithBalance | null>(null);
  const [isArchivedOpen, setIsArchivedOpen] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const [archivedError, setArchivedError] = useState<string | null>(null);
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
    setFeedbackBanner(null);
    unarchiveMutation.mutate(account.id);
  };

  const accounts = accountsQuery.data?.accounts ?? [];
  const archivedAccounts = (archivedAccountsQuery.data?.accounts ?? []).filter(
    (account) => account.archived,
  );
  const summary = accountsQuery.data?.summary;
  const isTotalNegative = (summary?.totalBalance ?? 0) < 0;
  const isFormOpen = isCreateOpen || editingAccount !== null;

  return (
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 py-6 sm:max-w-lg sm:py-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="space-y-1">
            <div className="flex items-center gap-4">
              <Link
                to="/"
                className="inline-flex min-h-11 items-center text-sm font-semibold text-teal-700 hover:underline"
              >
                ← Volver al inicio
              </Link>
              <Link
                to="/movimientos"
                className="inline-flex min-h-11 items-center text-sm font-semibold text-teal-700 hover:underline"
              >
                Movimientos →
              </Link>
            </div>
            <h1 className="text-2xl font-bold text-slate-900">Mis cuentas</h1>
            <p className="text-sm text-slate-600">
              Organiza tu efectivo, bancos, billeteras digitales y tarjetas.
            </p>
          </div>
          <ProfileMenu />
        </header>

        {accountsQuery.isLoading ? (
          <section
            role="status"
            aria-live="polite"
            className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            <p className="text-base font-medium text-slate-800">Cargando tus cuentas…</p>
            <p className="mt-1 text-sm text-slate-500">
              Estamos consultando tus saldos actualizados.
            </p>
          </section>
        ) : accountsQuery.isError ? (
          <section
            role="alert"
            className="space-y-4 rounded-2xl border border-red-200 bg-white p-5 shadow-sm"
          >
            <div className="space-y-1">
              <p className="text-base font-semibold text-slate-900">
                No pudimos cargar tus cuentas
              </p>
              <p className="text-sm text-slate-600">
                Revisa tu conexión e intenta de nuevo.
              </p>
            </div>
            <button
              type="button"
              onClick={() => void accountsQuery.refetch()}
              disabled={accountsQuery.isFetching}
              className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
            >
              {accountsQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
            </button>
          </section>
        ) : (
          <div className="space-y-5">
            {summary ? (
              <section
                aria-label="Saldo total"
                className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
              >
                <div className="flex items-center justify-between gap-2">
                  <p className="text-sm font-medium text-slate-600">Saldo total</p>
                  <span className="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs font-semibold text-slate-700">
                    {summary.currency}
                  </span>
                </div>
                <div className="mt-2 flex flex-wrap items-baseline gap-2">
                  <MoneyText
                    as="p"
                    amount={summary.totalBalance}
                    currency={summary.currency}
                    type="BALANCE"
                    className="text-3xl font-bold tracking-tight"
                  />
                  {isTotalNegative ? (
                    <span className="inline-flex items-center rounded-full bg-red-100 px-2.5 py-0.5 text-xs font-semibold text-red-800">
                      Saldo negativo
                    </span>
                  ) : null}
                </div>
                <p className="mt-1 text-xs text-slate-500">
                  Suma de tus cuentas activas en {summary.currency}.
                </p>
                {summary.hasMultipleCurrencies && summary.warning ? (
                  <p
                    role="note"
                    className="mt-3 rounded-xl border border-amber-200 bg-amber-50 px-3 py-2 text-xs text-amber-900"
                  >
                    {summary.warning}
                  </p>
                ) : null}
              </section>
            ) : null}

            <div className="flex items-center justify-between gap-3">
              <p className="text-sm font-medium text-slate-600">
                {accounts.length === 0
                  ? 'Aún no tienes cuentas activas'
                  : `${accounts.length} ${accounts.length === 1 ? 'cuenta activa' : 'cuentas activas'}`}
              </p>
              {!isFormOpen ? (
                <button
                  type="button"
                  onClick={handleOpenCreateForm}
                  className="inline-flex min-h-11 items-center justify-center rounded-xl bg-teal-700 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                >
                  Nueva cuenta
                </button>
              ) : null}
            </div>

            {feedbackBanner ? (
              <div
                role="status"
                className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800"
              >
                {feedbackBanner}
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
              <section className="rounded-2xl border border-dashed border-slate-300 bg-white p-6 text-center shadow-xs">
                <p className="text-base font-semibold text-slate-900">
                  Crea tu primera cuenta para empezar
                </p>
                <p className="mt-1 text-sm text-slate-600">
                  La primera cuenta que registres quedará marcada como predeterminada.
                </p>
                <button
                  type="button"
                  onClick={handleOpenCreateForm}
                  className="mt-4 inline-flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                >
                  Crear primera cuenta
                </button>
              </section>
            ) : null}

            {accounts.length > 0 ? (
              <section aria-label="Listado de cuentas" className="space-y-3">
                <ul className="space-y-3">
                  {accounts.map((account) => {
                    const isNegative = account.balance < 0;
                    return (
                      <li
                        key={account.id}
                        className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs"
                      >
                        <div className="flex items-center justify-between gap-3">
                          <div className="flex min-w-0 items-center gap-3">
                            <div className="flex h-11 w-11 shrink-0 items-center justify-center rounded-xl bg-teal-50 text-teal-700">
                              <AccountTypeIcon type={account.type} className="h-6 w-6" />
                            </div>
                            <div className="min-w-0">
                              <div className="flex flex-wrap items-center gap-2">
                                <p className="truncate text-base font-semibold text-slate-900">
                                  {account.name}
                                </p>
                                {account.isDefault ? (
                                  <span className="inline-flex items-center rounded-full bg-teal-100 px-2.5 py-0.5 text-xs font-semibold text-teal-800">
                                    Predeterminada
                                  </span>
                                ) : null}
                              </div>
                              <p className="text-xs text-slate-500">
                                {getAccountTypeLabel(account.type)} · {account.currency}
                              </p>
                            </div>
                          </div>
                          <div className="shrink-0 text-right">
                            <MoneyText
                              as="p"
                              amount={account.balance}
                              currency={account.currency}
                              type="BALANCE"
                              className="text-base font-semibold"
                            />
                            {isNegative ? (
                              <span className="inline-flex items-center rounded-full bg-red-100 px-2 py-0.5 text-[11px] font-semibold text-red-800">
                                Saldo negativo
                              </span>
                            ) : null}
                          </div>
                        </div>
                        <div className="mt-3 flex flex-wrap justify-end gap-2 border-t border-slate-100 pt-2.5">
                          <button
                            type="button"
                            aria-label={`Editar cuenta ${account.name}`}
                            onClick={() => handleOpenEditForm(account)}
                            className="inline-flex min-h-11 items-center justify-center rounded-xl border border-slate-200 px-3.5 py-2 text-sm font-semibold text-slate-700 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                          >
                            Editar
                          </button>
                          <button
                            type="button"
                            aria-label={`Eliminar cuenta ${account.name}`}
                            onClick={() => handleOpenDeleteDialog(account)}
                            className="inline-flex min-h-11 items-center justify-center rounded-xl border border-red-200 bg-red-50 px-3.5 py-2 text-sm font-semibold text-red-700 transition hover:bg-red-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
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

            <section
              aria-label="Cuentas archivadas"
              className="rounded-2xl border border-slate-200 bg-white p-4 shadow-xs"
            >
              <button
                type="button"
                aria-expanded={isArchivedOpen}
                onClick={handleToggleArchived}
                className="flex min-h-11 w-full items-center justify-between gap-3 rounded-xl px-1 text-left text-sm font-semibold text-slate-800 transition hover:text-teal-700 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
              >
                <span>Archivadas</span>
                <span aria-hidden="true" className="text-xs text-slate-500">
                  {isArchivedOpen ? '▲' : '▼'}
                </span>
              </button>

              {isArchivedOpen ? (
                <div className="mt-3 space-y-3 border-t border-slate-100 pt-3">
                  {archivedError ? (
                    <div
                      role="alert"
                      className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
                    >
                      {archivedError}
                    </div>
                  ) : null}

                  {archivedAccountsQuery.isLoading ? (
                    <p role="status" className="text-sm text-slate-600">
                      Cargando cuentas archivadas…
                    </p>
                  ) : archivedAccountsQuery.isError ? (
                    <div role="alert" className="space-y-3">
                      <p className="text-sm text-red-700">
                        No pudimos cargar tus cuentas archivadas.
                      </p>
                      <button
                        type="button"
                        onClick={() => void archivedAccountsQuery.refetch()}
                        className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-800 transition hover:bg-slate-100"
                      >
                        Reintentar
                      </button>
                    </div>
                  ) : archivedAccounts.length === 0 ? (
                    <p className="text-sm text-slate-500">No tienes cuentas archivadas.</p>
                  ) : (
                    <ul className="space-y-2.5">
                      {archivedAccounts.map((account) => (
                        <li
                          key={account.id}
                          className="flex items-center justify-between gap-3 rounded-xl border border-slate-200 bg-slate-50 p-3"
                        >
                          <div className="min-w-0">
                            <p className="truncate text-sm font-semibold text-slate-900">
                              {account.name}
                            </p>
                            <p className="text-xs text-slate-500">
                              {getAccountTypeLabel(account.type)} ·{' '}
                              <MoneyText
                                amount={account.balance}
                                currency={account.currency}
                                type="NEUTRAL"
                              />
                            </p>
                          </div>
                          <button
                            type="button"
                            aria-label={`Restaurar cuenta ${account.name}`}
                            disabled={unarchiveMutation.isPending}
                            onClick={() => handleUnarchive(account)}
                            className="inline-flex min-h-11 shrink-0 items-center justify-center rounded-xl border border-teal-700 bg-white px-3.5 py-2 text-sm font-semibold text-teal-700 transition hover:bg-teal-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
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
