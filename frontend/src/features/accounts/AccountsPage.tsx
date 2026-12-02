import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { ProfileMenu } from '../auth/ProfileMenu';
import { AccountForm, AccountTypeIcon } from './AccountForm';
import {
  ACCOUNTS_QUERY_KEY,
  createAccount,
  formatCurrency,
  getAccountTypeLabel,
  listAccounts,
  type CreateAccountPayload,
} from './accountsApi';

export function AccountsPage() {
  const queryClient = useQueryClient();
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const [createdBanner, setCreatedBanner] = useState<string | null>(null);

  const accountsQuery = useQuery({
    queryKey: ACCOUNTS_QUERY_KEY,
    queryFn: () => listAccounts(false),
  });

  const createMutation = useMutation({
    mutationFn: createAccount,
    onSuccess: async (created) => {
      await queryClient.invalidateQueries({ queryKey: ACCOUNTS_QUERY_KEY });
      setServerError(null);
      setCreatedBanner(`Cuenta «${created.name}» creada correctamente.`);
      setIsFormOpen(false);
    },
    onError: (error) => {
      if (error instanceof ApiRequestError) {
        setServerError(error.message);
      } else {
        setServerError('No pudimos crear la cuenta. Revisa tu conexión e intenta de nuevo.');
      }
    },
  });

  const handleOpenForm = () => {
    setServerError(null);
    setCreatedBanner(null);
    setIsFormOpen(true);
  };

  const handleSubmitAccount = async (payload: CreateAccountPayload) => {
    setServerError(null);
    setCreatedBanner(null);
    await createMutation.mutateAsync(payload);
  };

  const accounts = accountsQuery.data?.accounts ?? [];
  const summary = accountsQuery.data?.summary;
  const isTotalNegative = (summary?.totalBalance ?? 0) < 0;

  return (
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 py-6 sm:max-w-lg sm:py-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="space-y-1">
            <Link
              to="/"
              className="inline-flex min-h-11 items-center text-sm font-semibold text-teal-700 hover:underline"
            >
              ← Volver al inicio
            </Link>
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
                  <p
                    className={`text-3xl font-bold tracking-tight ${
                      isTotalNegative ? 'text-red-700' : 'text-slate-900'
                    }`}
                  >
                    {formatCurrency(summary.totalBalance, summary.currency)}
                  </p>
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
                  onClick={handleOpenForm}
                  className="inline-flex min-h-11 items-center justify-center rounded-xl bg-teal-700 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                >
                  Nueva cuenta
                </button>
              ) : null}
            </div>

            {createdBanner ? (
              <div
                role="status"
                className="rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800"
              >
                {createdBanner}
              </div>
            ) : null}

            {isFormOpen ? (
              <AccountForm
                onSubmitAccount={handleSubmitAccount}
                onCancel={() => {
                  setServerError(null);
                  setIsFormOpen(false);
                }}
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
                  onClick={handleOpenForm}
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
                        className="flex items-center justify-between gap-3 rounded-2xl border border-slate-200 bg-white p-4 shadow-xs"
                      >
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
                          <p
                            className={`text-base font-semibold ${
                              isNegative ? 'text-red-700' : 'text-slate-900'
                            }`}
                          >
                            {formatCurrency(account.balance, account.currency)}
                          </p>
                          {isNegative ? (
                            <span className="inline-flex items-center rounded-full bg-red-100 px-2 py-0.5 text-[11px] font-semibold text-red-800">
                              Saldo negativo
                            </span>
                          ) : null}
                        </div>
                      </li>
                    );
                  })}
                </ul>
              </section>
            ) : null}
          </div>
        )}
      </div>
    </main>
  );
}
