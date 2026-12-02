import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useState } from 'react';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { ProfileMenu } from '../auth/ProfileMenu';
import { AccountForm, AccountTypeIcon } from './AccountForm';
import {
  ACCOUNTS_SESSION_QUERY_KEY,
  createAccount,
  formatCurrency,
  getAccountTypeLabel,
  type AccountItem,
  type CreateAccountPayload,
} from './accountsApi';

export function AccountsPage() {
  const queryClient = useQueryClient();
  const [isFormOpen, setIsFormOpen] = useState(false);
  const [serverError, setServerError] = useState<string | null>(null);
  const [createdBanner, setCreatedBanner] = useState<string | null>(null);

  const accountsQuery = useQuery<AccountItem[]>({
    queryKey: ACCOUNTS_SESSION_QUERY_KEY,
    queryFn: async () =>
      queryClient.getQueryData<AccountItem[]>(ACCOUNTS_SESSION_QUERY_KEY) ?? [],
    initialData: [],
    staleTime: Infinity,
    gcTime: Infinity,
  });

  const createMutation = useMutation({
    mutationFn: createAccount,
    onSuccess: (created) => {
      queryClient.setQueryData<AccountItem[]>(ACCOUNTS_SESSION_QUERY_KEY, (prev = []) => [
        ...prev,
        created,
      ]);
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

  const accounts = accountsQuery.data ?? [];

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

        <div className="mb-5 flex items-center justify-between gap-3">
          <p className="text-sm font-medium text-slate-600">
            {accounts.length === 0
              ? 'Sin cuentas creadas en esta sesión'
              : `${accounts.length} ${accounts.length === 1 ? 'cuenta creada' : 'cuentas creadas'}`}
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
            className="mb-5 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm text-emerald-800"
          >
            {createdBanner}
          </div>
        ) : null}

        <div className="space-y-5">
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
                  const isNegative = account.initialBalance < 0;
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
                      <p
                        className={`shrink-0 text-right text-base font-semibold ${
                          isNegative ? 'text-red-700' : 'text-slate-900'
                        }`}
                      >
                        {formatCurrency(account.initialBalance, account.currency)}
                      </p>
                    </li>
                  );
                })}
              </ul>
            </section>
          ) : null}
        </div>
      </div>
    </main>
  );
}
