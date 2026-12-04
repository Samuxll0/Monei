import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import {
  ACCOUNTS_ARCHIVED_QUERY_KEY,
  ACCOUNTS_QUERY_KEY,
  formatCurrency,
  listAccounts,
} from '../accounts/accountsApi';
import { ProfileMenu } from '../auth/ProfileMenu';
import { CATEGORIES_QUERY_KEY, listCategories } from '../categories/categoriesApi';
import { CategorySelector } from '../categories/CategorySelector';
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

export function NewTransactionPage() {
  const { id: transactionIdParam } = useParams<{ id: string }>();
  const isEditMode = transactionIdParam !== undefined;
  const parsedTransactionId =
    transactionIdParam !== undefined && /^\d+$/.test(transactionIdParam)
      ? Number(transactionIdParam)
      : null;
  const hasInvalidIdParam = isEditMode && (parsedTransactionId === null || parsedTransactionId <= 0);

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
      ]);
      const toastMessage = isEditMode
        ? 'Movimiento actualizado correctamente.'
        : saved.type === 'TRANSFER'
          ? 'Transferencia guardada correctamente.'
          : saved.type === 'INCOME'
            ? 'Ingreso guardado correctamente.'
            : 'Gasto guardado correctamente.';
      navigate('/movimientos', {
        replace: true,
        state: { toastMessage },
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
      ]);
      navigate('/movimientos', {
        replace: true,
        state: { toastMessage: 'Movimiento eliminado correctamente.' },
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
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 py-6 sm:max-w-lg sm:py-10">
        <header className="mb-6 flex items-start justify-between gap-3">
          <div className="space-y-1">
            <Link
              to="/movimientos"
              className="inline-flex min-h-11 items-center text-sm font-semibold text-teal-700 hover:underline"
            >
              ← Movimientos
            </Link>
            <h1 className="text-2xl font-bold text-slate-900">
              {isEditMode
                ? 'Editar movimiento'
                : isTransfer
                  ? 'Registrar transferencia'
                  : isIncome
                    ? 'Registrar ingreso'
                    : 'Registrar gasto'}
            </h1>
            <p className="text-sm text-slate-600">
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
          <section
            role="status"
            aria-live="polite"
            className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            <p className="text-base font-medium text-slate-800">
              {isEditMode ? 'Cargando movimiento…' : 'Cargando cuentas y categorías…'}
            </p>
            <p className="mt-1 text-sm text-slate-500">
              {isEditMode
                ? 'Estamos consultando los datos actuales del movimiento.'
                : 'Preparamos tu formulario de registro rápido.'}
            </p>
          </section>
        ) : isNotFoundError ? (
          <section
            role="alert"
            className="space-y-4 rounded-2xl border border-red-200 bg-white p-6 text-center shadow-sm"
          >
            <h2 className="text-lg font-semibold text-slate-900">
              No encontramos este movimiento
            </h2>
            <p className="text-sm text-slate-600">
              Es posible que haya sido eliminado o que no pertenezca a tu cuenta.
            </p>
            <Link
              to="/movimientos"
              className="inline-flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
            >
              Volver a movimientos
            </Link>
          </section>
        ) : hasLoadError ? (
          <section
            role="alert"
            className="space-y-4 rounded-2xl border border-red-200 bg-white p-5 shadow-sm"
          >
            <div className="space-y-1">
              <p className="text-base font-semibold text-slate-900">
                {isEditMode
                  ? 'No pudimos cargar el movimiento'
                  : 'No pudimos cargar tus cuentas o categorías'}
              </p>
              <p className="text-sm text-slate-600">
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
              className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
            >
              Reintentar
            </button>
          </section>
        ) : originAccountOptions.length === 0 ? (
          <section className="space-y-4 rounded-2xl border border-slate-200 bg-white p-6 text-center shadow-sm">
            <h2 className="text-lg font-semibold text-slate-900">
              Necesitas al menos una cuenta activa
            </h2>
            <p className="text-sm text-slate-600">
              Para registrar un movimiento primero crea una cuenta de efectivo, banco o billetera.
            </p>
            <Link
              to="/cuentas"
              className="inline-flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
            >
              Crear mi primera cuenta
            </Link>
          </section>
        ) : (
          <form
            noValidate
            onSubmit={handleSubmit(onSubmit)}
            className="space-y-5 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"
          >
            {serverError ? (
              <div
                role="alert"
                className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
              >
                {serverError}
              </div>
            ) : null}

            <div
              role="group"
              aria-label="Tipo de movimiento"
              className="grid grid-cols-3 gap-1.5 rounded-xl bg-slate-100 p-1"
            >
              <button
                type="button"
                aria-pressed={selectedType === 'EXPENSE'}
                disabled={createMutation.isPending}
                onClick={() => handleSelectType('EXPENSE')}
                className={`min-h-11 rounded-lg px-2 py-2 text-xs font-semibold transition sm:text-sm ${
                  selectedType === 'EXPENSE'
                    ? 'bg-rose-700 text-white shadow-xs'
                    : 'text-slate-700 hover:bg-white/80'
                }`}
              >
                Gasto
              </button>
              <button
                type="button"
                aria-pressed={isIncome}
                disabled={createMutation.isPending}
                onClick={() => handleSelectType('INCOME')}
                className={`min-h-11 rounded-lg px-2 py-2 text-xs font-semibold transition sm:text-sm ${
                  isIncome
                    ? 'bg-emerald-700 text-white shadow-xs'
                    : 'text-slate-700 hover:bg-white/80'
                }`}
              >
                Ingreso
              </button>
              <button
                type="button"
                aria-pressed={isTransfer}
                disabled={createMutation.isPending}
                onClick={() => handleSelectType('TRANSFER')}
                className={`min-h-11 rounded-lg px-2 py-2 text-xs font-semibold transition sm:text-sm ${
                  isTransfer
                    ? 'bg-slate-800 text-white shadow-xs'
                    : 'text-slate-700 hover:bg-white/80'
                }`}
              >
                Transferencia
              </button>
            </div>

            {isTransfer && activeAccounts.length < 2 ? (
              <div className="space-y-4 py-2 text-center">
                <h2 className="text-lg font-semibold text-slate-900">
                  Necesitas al menos dos cuentas activas para hacer una transferencia.
                </h2>
                <p className="text-sm text-slate-600">
                  Crea una segunda cuenta para poder mover dinero entre ellas.
                </p>
                <Link
                  to="/cuentas"
                  className="inline-flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
                >
                  Crear otra cuenta
                </Link>
              </div>
            ) : (
              <>
            <div className="space-y-1.5">
              <label htmlFor="expense-amount" className="block text-sm font-medium text-slate-800">
                {isTransfer
                  ? 'Monto a transferir'
                  : isIncome
                    ? 'Monto del ingreso'
                    : 'Monto del gasto'}
              </label>
              <div className="flex min-h-14 items-center gap-2 rounded-xl border border-slate-300 bg-white px-3.5 focus-within:border-teal-700 focus-within:ring-2 focus-within:ring-teal-700/20">
                <span className="rounded-md bg-slate-100 px-2 py-1 text-xs font-semibold text-slate-700">
                  {selectedAccount?.currency ?? 'COP'}
                </span>
                <input
                  id="expense-amount"
                  type="text"
                  inputMode="decimal"
                  autoFocus
                  placeholder="0.00"
                  disabled={createMutation.isPending}
                  aria-invalid={Boolean(errors.amount)}
                  aria-describedby={errors.amount ? 'expense-amount-error' : undefined}
                  {...register('amount')}
                  className="min-h-12 w-full bg-transparent text-right text-2xl font-bold tracking-tight text-slate-900 placeholder:text-slate-400 focus:outline-none disabled:opacity-60"
                />
              </div>
              {errors.amount ? (
                <p id="expense-amount-error" className="text-xs font-medium text-red-700">
                  {errors.amount.message}
                </p>
              ) : null}
            </div>

            <div className="space-y-1.5">
              <label htmlFor="expense-account" className="block text-sm font-medium text-slate-800">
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
                    className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 focus:border-teal-700 focus:outline-none focus:ring-2 focus:ring-teal-700/20 disabled:opacity-60"
                  >
                    <option value="">Selecciona una cuenta</option>
                    {originAccountOptions.map((account) => (
                      <option key={account.id} value={account.id}>
                        {account.name} · {formatCurrency(account.balance, account.currency)}
                        {account.isDefault ? ' (Principal)' : ''}
                        {account.archived ? ' (Archivada)' : ''}
                      </option>
                    ))}
                  </select>
                )}
              />
              {errors.accountId ? (
                <p id="expense-account-error" className="text-xs font-medium text-red-700">
                  {errors.accountId.message}
                </p>
              ) : null}
            </div>

            {isTransfer ? (
              <div className="space-y-1.5">
                <label
                  htmlFor="transfer-to-account"
                  className="block text-sm font-medium text-slate-800"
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
                      aria-describedby={errors.toAccountId ? 'transfer-to-account-error' : undefined}
                      onChange={(event) => {
                        const raw = event.target.value;
                        field.onChange(raw === '' ? null : Number(raw));
                      }}
                      className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 focus:border-teal-700 focus:outline-none focus:ring-2 focus:ring-teal-700/20 disabled:opacity-60"
                    >
                      <option value="">Selecciona cuenta destino</option>
                      {destinationAccountOptions.map((account) => (
                        <option key={account.id} value={account.id}>
                          {account.name} · {formatCurrency(account.balance, account.currency)} ({account.currency})
                          {account.archived ? ' (Archivada)' : ''}
                        </option>
                      ))}
                    </select>
                  )}
                />
                {errors.toAccountId ? (
                  <p id="transfer-to-account-error" className="text-xs font-medium text-red-700">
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
                  <p className="text-xs text-slate-600">
                    No tienes categorías de {isIncome ? 'ingreso' : 'gasto'}.{' '}
                    <Link to="/categorias" className="font-semibold text-teal-700 hover:underline">
                      Crear categoría
                    </Link>
                  </p>
                ) : null}
              </>
            )}

            <div className="space-y-1.5">
              <label htmlFor="expense-date" className="block text-sm font-medium text-slate-800">
                Fecha
              </label>
              <input
                id="expense-date"
                type="date"
                disabled={createMutation.isPending}
                aria-invalid={Boolean(errors.occurredOn)}
                aria-describedby={errors.occurredOn ? 'expense-date-error' : undefined}
                {...register('occurredOn')}
                className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 focus:border-teal-700 focus:outline-none focus:ring-2 focus:ring-teal-700/20 disabled:opacity-60"
              />
              {errors.occurredOn ? (
                <p id="expense-date-error" className="text-xs font-medium text-red-700">
                  {errors.occurredOn.message}
                </p>
              ) : null}
            </div>

            <div className="space-y-1.5">
              <div className="flex items-center justify-between gap-2">
                <label htmlFor="expense-note" className="block text-sm font-medium text-slate-800">
                  Nota (opcional)
                </label>
                <span className="text-xs text-slate-500">{noteValue.length}/255</span>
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
                className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none focus:ring-2 focus:ring-teal-700/20 disabled:opacity-60"
              />
              {errors.note ? (
                <p id="expense-note-error" className="text-xs font-medium text-red-700">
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
              className={`min-h-11 w-full rounded-xl px-4 py-3 text-base font-semibold text-white transition focus-visible:outline-2 focus-visible:outline-offset-2 disabled:opacity-60 ${
                isTransfer
                  ? 'bg-slate-800 hover:bg-slate-900 focus-visible:outline-slate-800'
                  : isIncome
                    ? 'bg-emerald-700 hover:bg-emerald-800 focus-visible:outline-emerald-700'
                    : 'bg-rose-700 hover:bg-rose-800 focus-visible:outline-rose-700'
              }`}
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
                className="min-h-11 w-full rounded-xl border border-red-300 bg-white px-4 py-3 text-base font-semibold text-red-700 transition hover:bg-red-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-red-700 disabled:opacity-60"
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
