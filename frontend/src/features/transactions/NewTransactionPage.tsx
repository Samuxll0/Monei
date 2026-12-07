import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useLocation, useNavigate, useParams } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { formatMoney } from '../../shared/money/formatMoney';
import { MoneyInput } from '../../shared/money/MoneyInput';
import {
  ACCOUNTS_ARCHIVED_QUERY_KEY,
  ACCOUNTS_QUERY_KEY,
  listAccounts,
} from '../accounts/accountsApi';
import { ProfileMenu } from '../auth/ProfileMenu';
import { CATEGORIES_QUERY_KEY, listCategories } from '../categories/categoriesApi';
import { CategorySelector } from '../categories/CategorySelector';
import { useOptionalSettings } from '../settings/useSettings';
import { STATS_QUERY_KEY } from '../stats/statsApi';
import { TagInput } from '../tags/TagInput';
import { TAGS_QUERY_KEY } from '../tags/tagsApi';
import {
  createTransaction,
  deleteTransaction,
  getTodayBogotaDate,
  getTransaction,
  TRANSACTIONS_QUERY_KEY,
  updateTransaction,
} from './transactionsApi';
import { DeleteTransactionDialog } from './DeleteTransactionDialog';
import {
  type CreateTransactionFormValues,
  createTransactionSchema,
  normalizeTransactionAmount,
} from './transactionSchema';

function getErrorMessage(error: unknown): string {
  if (error instanceof ApiRequestError) {
    return error.apiError?.message ?? 'No pudimos guardar el movimiento. Intenta de nuevo.';
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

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

export function NewTransactionPage() {
  const settings = useOptionalSettings();
  const { id: transactionIdParam } = useParams<{ id: string }>();
  const isEditMode = transactionIdParam !== undefined;
  const parsedTransactionId =
    transactionIdParam !== undefined && /^\d+$/.test(transactionIdParam)
      ? Number(transactionIdParam)
      : null;
  const hasInvalidIdParam = isEditMode && (parsedTransactionId === null || parsedTransactionId <= 0);

  const location = useLocation();
  const returnTo = resolveReturnTo(location.state);
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [serverError, setServerError] = useState<string | null>(null);
  const [isDeleteDialogOpen, setIsDeleteDialogOpen] = useState(false);
  const [deleteError, setDeleteError] = useState<string | null>(null);
  const hydratedIdRef = useRef<number | null>(null);

  const accountsQuery = useQuery({
    queryKey: isEditMode ? ACCOUNTS_ARCHIVED_QUERY_KEY : ACCOUNTS_QUERY_KEY,
    queryFn: () => listAccounts(isEditMode),
  });

  const existingTransactionQuery = useQuery({
    queryKey: [...TRANSACTIONS_QUERY_KEY, 'detail', parsedTransactionId],
    queryFn: () => getTransaction(parsedTransactionId!),
    enabled: isEditMode && !hasInvalidIdParam && parsedTransactionId !== null,
    retry: false,
  });

  const allAccounts = useMemo(
    () => accountsQuery.data?.accounts ?? [],
    [accountsQuery.data?.accounts],
  );
  const activeAccounts = useMemo(
    () => allAccounts.filter((account) => !account.archived),
    [allAccounts],
  );

  const existingTransaction = existingTransactionQuery.data;

  const originAccountOptions = useMemo(() => {
    if (!existingTransaction) {
      return activeAccounts;
    }
    const originalOrigin = allAccounts.find(
      (account) => account.id === existingTransaction.accountId && account.archived,
    );
    return originalOrigin ? [originalOrigin, ...activeAccounts] : activeAccounts;
  }, [activeAccounts, allAccounts, existingTransaction]);

  const destinationAccountOptions = useMemo(() => {
    if (!existingTransaction || existingTransaction.toAccountId === null) {
      return activeAccounts;
    }
    const originalDest = allAccounts.find(
      (account) => account.id === existingTransaction.toAccountId && account.archived,
    );
    return originalDest ? [originalDest, ...activeAccounts] : activeAccounts;
  }, [activeAccounts, allAccounts, existingTransaction]);

  const {
    register,
    control,
    handleSubmit,
    reset,
    setValue,
    watch,
    formState: { errors },
  } = useForm<CreateTransactionFormValues>({
    resolver: zodResolver(createTransactionSchema),
    defaultValues: {
      type: 'EXPENSE',
      amount: '',
      accountId: null,
      toAccountId: null,
      categoryId: null,
      occurredOn: getTodayBogotaDate(),
      note: '',
      tags: [],
    },
  });

  useEffect(() => {
    hydratedIdRef.current = null;
  }, [parsedTransactionId]);

  useEffect(() => {
    if (!isEditMode || !existingTransaction || hydratedIdRef.current === existingTransaction.id) {
      return;
    }
    hydratedIdRef.current = existingTransaction.id;
    reset({
      type: existingTransaction.type,
      amount: String(existingTransaction.amount),
      accountId: existingTransaction.accountId,
      toAccountId: existingTransaction.toAccountId,
      categoryId: existingTransaction.categoryId,
      occurredOn: existingTransaction.occurredOn,
      note: existingTransaction.note ?? '',
      tags: existingTransaction.tags.map((tag) => tag.name),
    });
  }, [existingTransaction, isEditMode, reset]);

  const selectedType = watch('type');
  const selectedAccountId = watch('accountId');
  const noteValue = watch('note');

  const isIncome = selectedType === 'INCOME';
  const isTransfer = selectedType === 'TRANSFER';

  const categoriesQuery = useQuery({
    queryKey: [...CATEGORIES_QUERY_KEY, selectedType],
    queryFn: () => listCategories(selectedType === 'INCOME' ? 'INCOME' : 'EXPENSE'),
    enabled: !isTransfer,
  });

  const availableCategories = categoriesQuery.data ?? [];

  useEffect(() => {
    if (isEditMode || selectedAccountId !== null || activeAccounts.length === 0) {
      return;
    }
    const defaultAccount = activeAccounts.find((account) => account.isDefault) ?? activeAccounts[0];
    if (defaultAccount) {
      setValue('accountId', defaultAccount.id, { shouldValidate: false });
    }
  }, [activeAccounts, isEditMode, selectedAccountId, setValue]);

  const selectedAccount = allAccounts.find((account) => account.id === selectedAccountId) ?? null;

  const handleSelectType = (nextType: 'EXPENSE' | 'INCOME' | 'TRANSFER') => {
    if (nextType === selectedType) {
      return;
    }
    setServerError(null);
    setValue('type', nextType, { shouldValidate: false });
    setValue('categoryId', null, { shouldValidate: false });

    if (nextType === 'TRANSFER') {
      const originId = selectedAccountId ?? activeAccounts[0]?.id ?? null;
      const defaultDest =
        activeAccounts.find(
          (account) => account.id !== originId && (!selectedAccount || account.currency === selectedAccount.currency),
        ) ?? activeAccounts.find((account) => account.id !== originId);
      setValue('toAccountId', defaultDest ? defaultDest.id : null, { shouldValidate: false });
    } else {
      setValue('toAccountId', null, { shouldValidate: false });
    }
  };

  const createMutation = useMutation({
    mutationFn: (payload: Parameters<typeof createTransaction>[0]) =>
      isEditMode && parsedTransactionId !== null
        ? updateTransaction(parsedTransactionId, payload)
        : createTransaction(payload),
    onSuccess: async (saved) => {
      setServerError(null);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: TRANSACTIONS_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: ACCOUNTS_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: ACCOUNTS_ARCHIVED_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: TAGS_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: CATEGORIES_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: STATS_QUERY_KEY }),
      ]);
      const toastMessage = isEditMode
        ? 'Movimiento actualizado correctamente.'
        : saved.type === 'TRANSFER'
          ? 'Transferencia guardada correctamente.'
          : saved.type === 'INCOME'
            ? 'Ingreso guardado correctamente.'
            : 'Gasto guardado correctamente.';
      navigate(returnTo, {
        replace: true,
        state: { toastMessage, restoreScroll: true },
      });
    },
    onError: (error) => {
      setServerError(getErrorMessage(error));
    },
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
        state: { toastMessage: 'Movimiento eliminado correctamente.', restoreScroll: true },
      });
    },
    onError: (error) => {
      setDeleteError(getErrorMessage(error));
    },
  });

  const onSubmit = (values: CreateTransactionFormValues) => {
    if (values.accountId === null) {
      return;
    }
    if (values.type === 'TRANSFER') {
      if (values.toAccountId === null) {
        return;
      }
    } else if (values.categoryId === null) {
      return;
    }
    setServerError(null);
    const trimmedNote = values.note.trim();
    createMutation.mutate({
      type: values.type,
      amount: normalizeTransactionAmount(values.amount),
      accountId: values.accountId,
      toAccountId: values.type === 'TRANSFER' ? (values.toAccountId ?? undefined) : undefined,
      categoryId: values.type === 'TRANSFER' ? undefined : (values.categoryId ?? undefined),
      occurredOn: values.occurredOn,
      note: trimmedNote === '' ? undefined : trimmedNote,
      tags: isEditMode ? values.tags : values.tags.length > 0 ? values.tags : undefined,
    });
  };

  const isLoadingResources =
    accountsQuery.isLoading ||
    (isEditMode && existingTransactionQuery.isLoading) ||
    (!isTransfer && categoriesQuery.isLoading);
  const isNotFoundError =
    hasInvalidIdParam ||
    (isEditMode &&
      existingTransactionQuery.isError &&
      existingTransactionQuery.error instanceof ApiRequestError &&
      existingTransactionQuery.error.status === 404);
  const hasLoadError =
    !isNotFoundError &&
    (accountsQuery.isError ||
      (isEditMode && existingTransactionQuery.isError) ||
      (!isTransfer && categoriesQuery.isError));

  return (
    <main className="min-h-dvh bg-monei-bg text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 py-6 sm:max-w-lg sm:py-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="space-y-1">
            <Link
              to={returnTo}
              state={{ restoreScroll: true }}
              className="inline-flex min-h-11 items-center text-xs font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
            >
              ← Movimientos
            </Link>
            <h1 className="text-2xl font-bold tracking-tight text-monei-text">
              {isEditMode
                ? 'Editar movimiento'
                : isTransfer
                  ? 'Registrar transferencia'
                  : isIncome
                    ? 'Registrar ingreso'
                    : 'Registrar gasto'}
            </h1>
            <p className="text-sm text-monei-muted">
              {isEditMode
                ? 'Actualiza los datos del movimiento y recalcularemos tus saldos automáticamente.'
                : isTransfer
                  ? 'Mueve dinero entre tus cuentas sin alterar tus gastos ni ingresos.'
                  : isIncome
                    ? 'Registra lo que recibes y actualiza el saldo de tu cuenta.'
                    : 'Anota tu gasto rápido y mantén el saldo de tu cuenta al día.'}
            </p>
          </div>
          <ProfileMenu />
        </header>

        {isLoadingResources ? (
          <section role="status" aria-live="polite" className="monei-card space-y-3 p-5">
            <div className="flex items-center gap-2.5">
              <span
                aria-hidden="true"
                className="h-2.5 w-2.5 animate-pulse rounded-full bg-monei-lime"
              />
              <p className="text-base font-semibold text-monei-text">
                {isEditMode ? 'Cargando movimiento…' : 'Cargando cuentas y categorías…'}
              </p>
            </div>
            <p className="text-sm text-monei-muted">
              {isEditMode
                ? 'Estamos consultando los datos actuales del movimiento.'
                : 'Preparamos tu formulario de registro rápido.'}
            </p>
            <div aria-hidden="true" className="space-y-2 pt-1">
              <div className="h-3 w-3/4 animate-pulse rounded-full bg-monei-elevated" />
              <div className="h-3 w-1/2 animate-pulse rounded-full bg-monei-elevated" />
            </div>
          </section>
        ) : isNotFoundError ? (
          <section
            role="alert"
            className="monei-card space-y-4 border-monei-expense/35 p-6 text-center"
          >
            <h2 className="text-lg font-semibold text-monei-text">
              No encontramos este movimiento
            </h2>
            <p className="text-sm text-monei-muted">
              Es posible que haya sido eliminado o que no pertenezca a tu cuenta.
            </p>
            <Link to="/movimientos" className="monei-btn-primary w-full px-4 py-3 text-base">
              Volver a movimientos
            </Link>
          </section>
        ) : hasLoadError ? (
          <section role="alert" className="monei-card space-y-4 border-monei-expense/35 p-5">
            <div className="space-y-1">
              <p className="text-base font-semibold text-monei-text">
                {isEditMode
                  ? 'No pudimos cargar el movimiento'
                  : 'No pudimos cargar tus cuentas o categorías'}
              </p>
              <p className="text-sm text-monei-muted">
                Revisa tu conexión e intenta nuevamente.
              </p>
            </div>
            <button
              type="button"
              onClick={() => {
                void accountsQuery.refetch();
                if (isEditMode) {
                  void existingTransactionQuery.refetch();
                }
                void categoriesQuery.refetch();
              }}
              className="monei-btn-primary w-full px-4 py-3 text-base"
            >
              Reintentar
            </button>
          </section>
        ) : originAccountOptions.length === 0 ? (
          <section className="monei-card space-y-4 p-6 text-center">
            <h2 className="text-lg font-semibold text-monei-text">
              Necesitas al menos una cuenta activa
            </h2>
            <p className="text-sm text-monei-muted">
              Para registrar un movimiento primero crea una cuenta de efectivo, banco o billetera.
            </p>
            <Link to="/cuentas" className="monei-btn-primary w-full px-4 py-3 text-base">
              Crear mi primera cuenta
            </Link>
          </section>
        ) : (
          <form noValidate onSubmit={handleSubmit(onSubmit)} className="monei-card space-y-5 p-5">
            {serverError ? (
              <div
                role="alert"
                className="rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
              >
                {serverError}
              </div>
            ) : null}

            <div
              role="group"
              aria-label="Tipo de movimiento"
              className="grid grid-cols-3 gap-1.5 rounded-2xl border border-monei-border bg-monei-elevated p-1.5"
            >
              <button
                type="button"
                aria-pressed={selectedType === 'EXPENSE'}
                disabled={createMutation.isPending}
                onClick={() => handleSelectType('EXPENSE')}
                className={`min-h-11 rounded-xl border px-2 py-2 text-xs font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime sm:text-sm ${
                  selectedType === 'EXPENSE'
                    ? 'border-monei-expense/35 bg-monei-expense/18 text-monei-expense'
                    : 'border-transparent text-monei-muted hover:bg-white/5 hover:text-monei-text'
                }`}
              >
                Gasto
              </button>
              <button
                type="button"
                aria-pressed={isIncome}
                disabled={createMutation.isPending}
                onClick={() => handleSelectType('INCOME')}
                className={`min-h-11 rounded-xl border px-2 py-2 text-xs font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime sm:text-sm ${
                  isIncome
                    ? 'border-monei-income/35 bg-monei-income/18 text-monei-income'
                    : 'border-transparent text-monei-muted hover:bg-white/5 hover:text-monei-text'
                }`}
              >
                Ingreso
              </button>
              <button
                type="button"
                aria-pressed={isTransfer}
                disabled={createMutation.isPending}
                onClick={() => handleSelectType('TRANSFER')}
                className={`min-h-11 rounded-xl border px-2 py-2 text-xs font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime sm:text-sm ${
                  isTransfer
                    ? 'border-white/15 bg-monei-navy text-monei-text'
                    : 'border-transparent text-monei-muted hover:bg-white/5 hover:text-monei-text'
                }`}
              >
                Transferencia
              </button>
            </div>

            {isTransfer && activeAccounts.length < 2 ? (
              <div className="space-y-4 py-2 text-center">
                <h2 className="text-lg font-semibold text-monei-text">
                  Necesitas al menos dos cuentas activas para hacer una transferencia.
                </h2>
                <p className="text-sm text-monei-muted">
                  Crea una segunda cuenta para poder mover dinero entre ellas.
                </p>
                <Link to="/cuentas" className="monei-btn-primary w-full px-4 py-3 text-base">
                  Crear otra cuenta
                </Link>
              </div>
            ) : (
              <>
                <Controller
                  name="amount"
                  control={control}
                  render={({ field }) => (
                    <MoneyInput
                      id="expense-amount"
                      label={
                        isTransfer
                          ? 'Monto a transferir'
                          : isIncome
                            ? 'Monto del ingreso'
                            : 'Monto del gasto'
                      }
                      currency={settings?.mainCurrency ?? selectedAccount?.currency ?? 'COP'}
                      value={field.value}
                      onChange={field.onChange}
                      onBlur={field.onBlur}
                      error={errors.amount?.message}
                      disabled={createMutation.isPending}
                      autoFocus
                    />
                  )}
                />

                <div className="space-y-1.5">
                  <label htmlFor="expense-account" className="block text-sm font-medium text-monei-text">
                    {isTransfer ? 'Desde' : 'Cuenta'}
                  </label>
                  <Controller
                    name="accountId"
                    control={control}
                    render={({ field }) => (
                      <select
                        id="expense-account"
                        value={field.value ?? ''}
                        disabled={createMutation.isPending}
                        aria-invalid={Boolean(errors.accountId)}
                        aria-describedby={errors.accountId ? 'expense-account-error' : undefined}
                        onChange={(event) => {
                          const raw = event.target.value;
                          field.onChange(raw === '' ? null : Number(raw));
                        }}
                        className="monei-input px-3.5 py-2.5 text-base"
                      >
                        <option value="">Selecciona una cuenta</option>
                        {originAccountOptions.map((account) => (
                          <option key={account.id} value={account.id}>
                            {account.name} · {formatMoney(account.balance, account.currency)}
                            {account.isDefault ? ' (Principal)' : ''}
                            {account.archived ? ' (Archivada)' : ''}
                          </option>
                        ))}
                      </select>
                    )}
                  />
                  {errors.accountId ? (
                    <p id="expense-account-error" className="text-xs font-medium text-monei-expense">
                      {errors.accountId.message}
                    </p>
                  ) : null}
                </div>

                {isTransfer ? (
                  <div className="space-y-1.5">
                    <label
                      htmlFor="transfer-to-account"
                      className="block text-sm font-medium text-monei-text"
                    >
                      Hacia
                    </label>
                    <Controller
                      name="toAccountId"
                      control={control}
                      render={({ field }) => (
                        <select
                          id="transfer-to-account"
                          value={field.value ?? ''}
                          disabled={createMutation.isPending}
                          aria-invalid={Boolean(errors.toAccountId)}
                          aria-describedby={
                            errors.toAccountId ? 'transfer-to-account-error' : undefined
                          }
                          onChange={(event) => {
                            const raw = event.target.value;
                            field.onChange(raw === '' ? null : Number(raw));
                          }}
                          className="monei-input px-3.5 py-2.5 text-base"
                        >
                          <option value="">Selecciona cuenta destino</option>
                          {destinationAccountOptions.map((account) => (
                            <option key={account.id} value={account.id}>
                              {account.name} · {formatMoney(account.balance, account.currency)} (
                              {account.currency}){account.archived ? ' (Archivada)' : ''}
                            </option>
                          ))}
                        </select>
                      )}
                    />
                    {errors.toAccountId ? (
                      <p
                        id="transfer-to-account-error"
                        className="text-xs font-medium text-monei-expense"
                      >
                        {errors.toAccountId.message}
                      </p>
                    ) : null}
                  </div>
                ) : (
                  <>
                    <Controller
                      name="categoryId"
                      control={control}
                      render={({ field }) => (
                        <CategorySelector
                          categories={availableCategories}
                          selectedCategoryId={field.value}
                          onChange={field.onChange}
                          label={isIncome ? 'Categoría de ingreso' : 'Categoría de gasto'}
                          error={errors.categoryId?.message}
                          disabled={createMutation.isPending}
                        />
                      )}
                    />
                    {!categoriesQuery.isLoading && availableCategories.length === 0 ? (
                      <p className="text-xs text-monei-muted">
                        No tienes categorías de {isIncome ? 'ingreso' : 'gasto'}.{' '}
                        <Link
                          to="/categorias"
                          className="font-semibold text-monei-lime hover:underline"
                        >
                          Crear categoría
                        </Link>
                      </p>
                    ) : null}
                  </>
                )}

                <div className="space-y-1.5">
                  <label htmlFor="expense-date" className="block text-sm font-medium text-monei-text">
                    Fecha
                  </label>
                  <input
                    id="expense-date"
                    type="date"
                    disabled={createMutation.isPending}
                    aria-invalid={Boolean(errors.occurredOn)}
                    aria-describedby={errors.occurredOn ? 'expense-date-error' : undefined}
                    {...register('occurredOn')}
                    className="monei-input px-3.5 py-2.5 text-base"
                  />
                  {errors.occurredOn ? (
                    <p id="expense-date-error" className="text-xs font-medium text-monei-expense">
                      {errors.occurredOn.message}
                    </p>
                  ) : null}
                </div>

                <div className="space-y-1.5">
                  <div className="flex items-center justify-between gap-2">
                    <label
                      htmlFor="expense-note"
                      className="block text-sm font-medium text-monei-text"
                    >
                      Nota (opcional)
                    </label>
                    <span className="text-xs text-monei-muted">{noteValue.length}/255</span>
                  </div>
                  <input
                    id="expense-note"
                    type="text"
                    maxLength={255}
                    placeholder={
                      isTransfer
                        ? 'Ej: Pago tarjeta o retiro de cajero'
                        : isIncome
                          ? 'Ej: Pago de salario'
                          : 'Ej: Almuerzo con el equipo'
                    }
                    disabled={createMutation.isPending}
                    aria-invalid={Boolean(errors.note)}
                    aria-describedby={errors.note ? 'expense-note-error' : undefined}
                    {...register('note')}
                    className="monei-input px-3.5 py-2.5 text-base"
                  />
                  {errors.note ? (
                    <p id="expense-note-error" className="text-xs font-medium text-monei-expense">
                      {errors.note.message}
                    </p>
                  ) : null}
                </div>

                <Controller
                  name="tags"
                  control={control}
                  render={({ field }) => (
                    <TagInput
                      value={field.value}
                      onChange={field.onChange}
                      label="Etiquetas (opcional)"
                      error={errors.tags?.message}
                      disabled={createMutation.isPending}
                    />
                  )}
                />

                <button
                  type="submit"
                  disabled={createMutation.isPending}
                  className={
                    isTransfer
                      ? 'min-h-11 w-full rounded-2xl px-4 py-3 text-base font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime disabled:opacity-60 bg-slate-800 monei-submit-transfer'
                      : isIncome
                        ? 'min-h-11 w-full rounded-2xl px-4 py-3 text-base font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime disabled:opacity-60 bg-emerald-700 monei-submit-income'
                        : 'monei-btn-primary w-full px-4 py-3 text-base'
                  }
                >
                  {isEditMode
                    ? createMutation.isPending
                      ? 'Guardando cambios…'
                      : 'Guardar cambios'
                    : createMutation.isPending
                      ? isTransfer
                        ? 'Guardando transferencia…'
                        : isIncome
                          ? 'Guardando ingreso…'
                          : 'Guardando gasto…'
                      : isTransfer
                        ? 'Guardar transferencia'
                        : isIncome
                          ? 'Guardar ingreso'
                          : 'Guardar gasto'}
                </button>
                {isEditMode && existingTransaction ? (
                  <button
                    type="button"
                    disabled={createMutation.isPending || deleteMutation.isPending}
                    onClick={() => {
                      setDeleteError(null);
                      setIsDeleteDialogOpen(true);
                    }}
                    className="monei-btn-danger w-full px-4 py-3 text-base"
                  >
                    Eliminar movimiento
                  </button>
                ) : null}
              </>
            )}
          </form>
        )}
      </div>

      {isEditMode && existingTransaction && isDeleteDialogOpen ? (
        <DeleteTransactionDialog
          transaction={existingTransaction}
          isSubmitting={deleteMutation.isPending}
          error={deleteError}
          onCancel={() => {
            setDeleteError(null);
            setIsDeleteDialogOpen(false);
          }}
          onConfirm={() => deleteMutation.mutate(existingTransaction.id)}
        />
      ) : null}
    </main>
  );
}
