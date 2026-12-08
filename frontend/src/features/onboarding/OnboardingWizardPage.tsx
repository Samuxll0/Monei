import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useMemo, useState } from 'react';
import { Link, Navigate } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { formatMoney } from '../../shared/money/formatMoney';
import { MoneyText } from '../../shared/money/MoneyText';
import { AccountForm } from '../accounts/AccountForm';
import {
  ACCOUNTS_ARCHIVED_QUERY_KEY,
  ACCOUNTS_QUERY_KEY,
  createAccount,
  getAccountTypeLabel,
  listAccounts,
  type CreateAccountPayload,
  type CurrencyCode,
} from '../accounts/accountsApi';
import {
  buildReplacementOptions,
  CATEGORIES_QUERY_KEY,
  createCategory,
  deleteCategory,
  listCategories,
  updateCategory,
  type CategoryItem,
  type CategoryType,
  type CreateCategoryPayload,
  type UpdateCategoryPayload,
} from '../categories/categoriesApi';
import { CategoryForm } from '../categories/CategoryForm';
import { CategoryIcon } from '../categories/CategoryIcon';
import { DeleteCategoryDialog } from '../categories/DeleteCategoryDialog';
import { CURRENCY_OPTIONS } from '../settings/settingsApi';
import { useSettings } from '../settings/useSettings';

type WizardStep = 1 | 2 | 3 | 4;

const STEP_TITLES: Record<WizardStep, string> = {
  1: 'Elige tu moneda principal',
  2: 'Crea tu primera cuenta',
  3: 'Revisa tus categorías',
  4: '¡Todo listo para empezar!',
};

const CATEGORY_TABS: ReadonlyArray<{ type: CategoryType; label: string }> = [
  { type: 'EXPENSE', label: 'Gastos' },
  { type: 'INCOME', label: 'Ingresos' },
];

function getWizardErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof ApiRequestError) {
    return error.apiError?.message ?? fallback;
  }
  return 'No pudimos conectarnos con el servidor. Revisa tu conexión e intenta de nuevo.';
}

export function OnboardingWizardPage() {
  const queryClient = useQueryClient();
  const {
    settings,
    mainCurrency,
    isLoading,
    isError,
    isFetching,
    error,
    refetch,
    updateSettings,
    isUpdating,
  } = useSettings();

  const [step, setStep] = useState<WizardStep>(1);
  const [hasResolvedInitialStep, setHasResolvedInitialStep] = useState(false);
  const [completedInSession, setCompletedInSession] = useState(false);

  const [selectedCurrency, setSelectedCurrency] = useState<CurrencyCode>(mainCurrency);
  const [currencyError, setCurrencyError] = useState<string | null>(null);

  const [showAdditionalAccountForm, setShowAdditionalAccountForm] = useState(false);
  const [accountFormError, setAccountFormError] = useState<string | null>(null);
  const [accountFeedback, setAccountFeedback] = useState<string | null>(null);

  const [activeCategoryType, setActiveCategoryType] = useState<CategoryType>('EXPENSE');
  const [showCreateCategoryForm, setShowCreateCategoryForm] = useState(false);
  const [editingCategory, setEditingCategory] = useState<CategoryItem | null>(null);
  const [deletingCategory, setDeletingCategory] = useState<CategoryItem | null>(null);
  const [forcedAffectedCount, setForcedAffectedCount] = useState<number | null>(null);
  const [categoryFormError, setCategoryFormError] = useState<string | null>(null);
  const [categoryDeleteError, setCategoryDeleteError] = useState<string | null>(null);
  const [categoryFeedback, setCategoryFeedback] = useState<string | null>(null);
  const [finishError, setFinishError] = useState<string | null>(null);

  const accountsQuery = useQuery({
    queryKey: ACCOUNTS_QUERY_KEY,
    queryFn: () => listAccounts(false),
    enabled: Boolean(settings),
  });

  const categoriesQuery = useQuery({
    queryKey: [...CATEGORIES_QUERY_KEY, activeCategoryType],
    queryFn: () => listCategories(activeCategoryType),
    enabled: Boolean(settings) && step === 3,
  });

  useEffect(() => {
    if (hasResolvedInitialStep || !settings || !accountsQuery.data) {
      return;
    }
    setSelectedCurrency(settings.mainCurrency);
    if (accountsQuery.data.accounts.length > 0) {
      setStep(3);
    } else if (settings.mainCurrency !== 'COP') {
      setStep(2);
    } else {
      setStep(1);
    }
    setHasResolvedInitialStep(true);
  }, [accountsQuery.data, hasResolvedInitialStep, settings]);

  const createAccountMutation = useMutation({
    mutationFn: (payload: CreateAccountPayload) => createAccount(payload),
    onSuccess: async (created) => {
      setAccountFormError(null);
      setShowAdditionalAccountForm(false);
      setAccountFeedback(`Cuenta «${created.name}» creada con éxito.`);
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ACCOUNTS_QUERY_KEY }),
        queryClient.invalidateQueries({ queryKey: ACCOUNTS_ARCHIVED_QUERY_KEY }),
      ]);
    },
    onError: (err) => {
      setAccountFormError(
        getWizardErrorMessage(err, 'No pudimos crear la cuenta. Revisa los datos e intenta de nuevo.'),
      );
    },
  });

  const createCategoryMutation = useMutation({
    mutationFn: (payload: CreateCategoryPayload) => createCategory(payload),
    onSuccess: async (created) => {
      setCategoryFormError(null);
      setShowCreateCategoryForm(false);
      setActiveCategoryType(created.type);
      setCategoryFeedback(`Categoría «${created.name}» creada correctamente.`);
      await queryClient.invalidateQueries({ queryKey: CATEGORIES_QUERY_KEY });
    },
    onError: (err) => {
      setCategoryFormError(
        getWizardErrorMessage(err, 'No pudimos guardar la categoría. Intenta de nuevo.'),
      );
    },
  });

  const updateCategoryMutation = useMutation({
    mutationFn: ({ id, payload }: { id: number; payload: UpdateCategoryPayload }) =>
      updateCategory(id, payload),
    onSuccess: async (updated) => {
      setCategoryFormError(null);
      setEditingCategory(null);
      setCategoryFeedback(`«${updated.name}» actualizada correctamente.`);
      await queryClient.invalidateQueries({ queryKey: CATEGORIES_QUERY_KEY });
    },
    onError: (err) => {
      setCategoryFormError(
        getWizardErrorMessage(err, 'No pudimos actualizar la categoría. Intenta de nuevo.'),
      );
    },
  });

  const deleteCategoryMutation = useMutation({
    mutationFn: ({ id, reassignTo }: { id: number; reassignTo?: number | null }) =>
      deleteCategory(id, reassignTo),
    onSuccess: async () => {
      const targetName = deletingCategory?.name ?? 'la categoría';
      setCategoryDeleteError(null);
      setForcedAffectedCount(null);
      setDeletingCategory(null);
      setCategoryFeedback(`«${targetName}» eliminada correctamente.`);
      await queryClient.invalidateQueries({ queryKey: CATEGORIES_QUERY_KEY });
    },
    onError: (err) => {
      if (err instanceof ApiRequestError && err.apiError?.code === 'CATEGORY_HAS_TRANSACTIONS') {
        const detail = err.apiError.details.find((item) => item.startsWith('transactionCount:'));
        const parsedCount = detail ? Number(detail.split(':')[1]?.trim()) : NaN;
        if (Number.isFinite(parsedCount) && parsedCount > 0) {
          setForcedAffectedCount(parsedCount);
        }
      }
      setCategoryDeleteError(
        getWizardErrorMessage(err, 'No pudimos eliminar la categoría. Intenta de nuevo.'),
      );
    },
  });

  const activeAccounts = useMemo(
    () => accountsQuery.data?.accounts ?? [],
    [accountsQuery.data?.accounts],
  );
  const categories = useMemo(() => categoriesQuery.data ?? [], [categoriesQuery.data]);
  const replacementOptions = useMemo(
    () => buildReplacementOptions(categories, deletingCategory),
    [categories, deletingCategory],
  );

  const isInitialError = (isError && !settings) || (accountsQuery.isError && !accountsQuery.data);
  if (isInitialError) {
    const initialError = isError ? error : accountsQuery.error;
    return (
      <main className="min-h-dvh bg-monei-bg text-monei-text">
        <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6">
          <section role="alert" className="monei-card space-y-4 border-monei-expense/35 p-6">
            <div className="space-y-1">
              <h1 className="text-lg font-bold text-monei-text">
                No pudimos preparar tu asistente inicial
              </h1>
              <p className="text-sm text-monei-muted">
                {getWizardErrorMessage(initialError, 'No pudimos cargar tu información inicial.')}
              </p>
            </div>
            <button
              type="button"
              onClick={() => {
                void refetch();
                void accountsQuery.refetch();
              }}
              disabled={isFetching || accountsQuery.isFetching}
              className="monei-btn-primary min-h-11 w-full px-4 py-3 text-base"
            >
              {isFetching || accountsQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
            </button>
          </section>
        </div>
      </main>
    );
  }

  const isInitialLoading =
    (isLoading && !settings) ||
    (Boolean(settings) && accountsQuery.isLoading && !accountsQuery.data) ||
    (!hasResolvedInitialStep && !(settings?.onboardingCompleted && !completedInSession));

  if (settings?.onboardingCompleted === true && !completedInSession) {
    return <Navigate to="/" replace />;
  }

  if (isInitialLoading || !settings) {
    return (
      <main className="min-h-dvh bg-monei-bg text-monei-text">
        <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6">
          <section role="status" aria-live="polite" className="monei-card space-y-3 p-6">
            <p className="text-xs font-semibold uppercase tracking-[0.14em] text-monei-lime">
              Monei
            </p>
            <p className="text-base font-semibold text-monei-text">
              Preparando tu configuración inicial…
            </p>
            <div
              aria-hidden="true"
              className="h-2 w-2/3 animate-pulse rounded-full bg-monei-elevated"
            />
          </section>
        </div>
      </main>
    );
  }

  const hasAccounts = activeAccounts.length > 0;
  const shouldShowAccountForm = !hasAccounts || showAdditionalAccountForm;
  const isCategoryFormOpen = showCreateCategoryForm || editingCategory !== null;

  const handleContinueFromCurrency = async () => {
    setCurrencyError(null);
    if (selectedCurrency !== settings.mainCurrency) {
      try {
        await updateSettings({ mainCurrency: selectedCurrency });
      } catch (err) {
        setCurrencyError(
          getWizardErrorMessage(err, 'No pudimos guardar tu moneda principal. Intenta de nuevo.'),
        );
        return;
      }
    }
    setStep(2);
  };

  const handleFinishOnboarding = async () => {
    setFinishError(null);
    if (!hasAccounts) {
      setFinishError('Necesitas al menos una cuenta activa para terminar el asistente.');
      return;
    }
    try {
      await updateSettings({ onboardingCompleted: true });
      setCompletedInSession(true);
      setStep(4);
    } catch (err) {
      setFinishError(
        getWizardErrorMessage(err, 'No pudimos finalizar tu configuración inicial. Intenta de nuevo.'),
      );
    }
  };

  return (
    <main className="min-h-dvh bg-monei-bg text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-between gap-6 px-4 py-6 sm:max-w-lg sm:py-10">
        <div className="space-y-5">
          <header className="space-y-3">
            <div className="flex items-center justify-between gap-3">
              <span className="text-xs font-semibold uppercase tracking-[0.14em] text-monei-lime">
                Paso {step} de 4
              </span>
              <span className="rounded-full border border-monei-border bg-monei-elevated px-3 py-1 text-xs font-medium text-monei-muted">
                Configuración inicial
              </span>
            </div>

            <div
              role="progressbar"
              aria-label="Progreso de configuración inicial"
              aria-valuemin={1}
              aria-valuemax={4}
              aria-valuenow={step}
              className="grid grid-cols-4 gap-2"
            >
              {[1, 2, 3, 4].map((index) => (
                <span
                  key={index}
                  className={`h-2 rounded-full transition-colors ${
                    index <= step ? 'bg-monei-lime' : 'bg-monei-elevated'
                  }`}
                />
              ))}
            </div>

            <h1 className="text-2xl font-bold tracking-tight text-monei-text">
              {STEP_TITLES[step]}
            </h1>
          </header>

          {step === 1 ? (
            <section className="monei-card space-y-4 p-5">
              <p className="text-sm leading-relaxed text-monei-muted">
                Será la moneda predeterminada para tus cuentas nuevas, tu resumen del mes y tus
                estadísticas.
              </p>

              {currencyError ? (
                <div
                  role="alert"
                  className="rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                >
                  {currencyError}
                </div>
              ) : null}

              <div role="radiogroup" aria-label="Moneda principal" className="space-y-2.5">
                {CURRENCY_OPTIONS.map((option) => {
                  const isSelected = selectedCurrency === option.code;
                  return (
                    <button
                      key={option.code}
                      type="button"
                      role="radio"
                      aria-checked={isSelected}
                      disabled={isUpdating}
                      onClick={() => {
                        setSelectedCurrency(option.code);
                        setCurrencyError(null);
                      }}
                      className={`flex min-h-14 w-full items-center justify-between gap-3 rounded-2xl border px-4 py-3 text-left transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                        isSelected
                          ? 'border-monei-lime bg-monei-lime/12 text-monei-text ring-1 ring-monei-lime/35'
                          : 'border-monei-border bg-monei-surface text-monei-text hover:border-monei-border-strong hover:bg-monei-elevated'
                      }`}
                    >
                      <div className="min-w-0 space-y-0.5">
                        <p className="text-sm font-semibold text-monei-text">{option.label}</p>
                        <p className="text-xs text-monei-muted">{option.description}</p>
                      </div>
                      <span className="shrink-0 rounded-xl border border-white/10 bg-monei-elevated px-2.5 py-1 text-xs font-bold tabular-nums text-monei-lime">
                        {formatMoney(1250000.5, option.code)}
                      </span>
                    </button>
                  );
                })}
              </div>

              <button
                type="button"
                onClick={() => void handleContinueFromCurrency()}
                disabled={isUpdating}
                className="monei-btn-primary min-h-11 w-full px-4 py-3 text-base"
              >
                {isUpdating ? 'Guardando moneda…' : 'Continuar'}
              </button>
            </section>
          ) : null}

          {step === 2 ? (
            <section className="space-y-4">
              <p className="text-sm leading-relaxed text-monei-muted">
                {hasAccounts
                  ? 'Ya tienes cuentas listas en Monei. Puedes continuar con las que tienes o agregar una más ahora.'
                  : 'Crea al menos una cuenta (por ejemplo Efectivo o Banco) con su saldo inicial para empezar a registrar movimientos.'}
              </p>

              {accountFeedback ? (
                <div
                  role="status"
                  aria-live="polite"
                  className="rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm font-medium text-monei-income"
                >
                  {accountFeedback}
                </div>
              ) : null}

              {hasAccounts ? (
                <div className="monei-card space-y-3 p-5">
                  <div className="flex items-center justify-between gap-3">
                    <h2 className="text-base font-semibold text-monei-text">
                      Cuentas listas ({activeAccounts.length})
                    </h2>
                    {!showAdditionalAccountForm ? (
                      <button
                        type="button"
                        onClick={() => {
                          setAccountFormError(null);
                          setShowAdditionalAccountForm(true);
                        }}
                        className="inline-flex min-h-11 items-center rounded-xl px-3 text-sm font-semibold text-monei-lime transition hover:bg-monei-lime/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                      >
                        + Agregar otra cuenta
                      </button>
                    ) : null}
                  </div>
                  <ul className="space-y-2.5">
                    {activeAccounts.map((account) => (
                      <li
                        key={account.id}
                        className="flex items-center justify-between gap-3 rounded-2xl border border-monei-border bg-monei-elevated/60 px-4 py-3"
                      >
                        <div className="min-w-0">
                          <p className="truncate text-sm font-semibold text-monei-text">
                            {account.name}
                          </p>
                          <p className="text-xs text-monei-muted">
                            {getAccountTypeLabel(account.type)}
                          </p>
                        </div>
                        <MoneyText
                          amount={account.balance}
                          currency={account.currency}
                          type="BALANCE"
                          className="shrink-0 text-sm font-bold"
                        />
                      </li>
                    ))}
                  </ul>
                </div>
              ) : null}

              {shouldShowAccountForm ? (
                <AccountForm
                  mode="create"
                  onSubmitAccount={async (payload) => {
                    await createAccountMutation.mutateAsync(payload);
                  }}
                  onCancel={
                    hasAccounts
                      ? () => {
                          setAccountFormError(null);
                          setShowAdditionalAccountForm(false);
                        }
                      : undefined
                  }
                  serverError={accountFormError}
                  isSubmitting={createAccountMutation.isPending}
                />
              ) : null}

              {!hasAccounts ? (
                <p role="note" className="text-xs font-medium text-monei-muted">
                  Crea al menos una cuenta para continuar al siguiente paso.
                </p>
              ) : null}

              <div className="grid grid-cols-2 gap-3 pt-1">
                <button
                  type="button"
                  onClick={() => setStep(1)}
                  disabled={createAccountMutation.isPending}
                  className="monei-btn-secondary min-h-11 px-4 py-3 text-base"
                >
                  Atrás
                </button>
                <button
                  type="button"
                  onClick={() => setStep(3)}
                  disabled={!hasAccounts || createAccountMutation.isPending}
                  className="monei-btn-primary min-h-11 px-4 py-3 text-base"
                >
                  Continuar
                </button>
              </div>
            </section>
          ) : null}

          {step === 3 ? (
            <section className="space-y-4">
              <p className="text-sm leading-relaxed text-monei-muted">
                Ya tienes tus categorías predeterminadas listas. Si quieres, renómbralas, crea una
                nueva o elimina las personalizadas que no uses.
              </p>

              <div className="flex items-center justify-end">
                <button
                  type="button"
                  onClick={() => {
                    setCategoryFormError(null);
                    setCategoryFeedback(null);
                    setEditingCategory(null);
                    setShowCreateCategoryForm((current) => !current);
                  }}
                  className={
                    showCreateCategoryForm
                      ? 'monei-btn-secondary min-h-11 px-4 py-2.5 text-sm'
                      : 'monei-btn-primary min-h-11 px-4 py-2.5 text-sm'
                  }
                >
                  {showCreateCategoryForm ? 'Cerrar formulario' : '+ Nueva categoría'}
                </button>
              </div>

              {categoryFeedback ? (
                <div
                  role="status"
                  aria-live="polite"
                  className="rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3 text-sm font-medium text-monei-income"
                >
                  {categoryFeedback}
                </div>
              ) : null}

              {isCategoryFormOpen ? (
                <CategoryForm
                  defaultType={activeCategoryType}
                  editingCategory={editingCategory}
                  onSubmitCategory={async (payload) => {
                    if (editingCategory) {
                      await updateCategoryMutation.mutateAsync({
                        id: editingCategory.id,
                        payload: {
                          name: payload.name,
                          color: payload.color,
                          icon: payload.icon,
                        },
                      });
                    } else {
                      await createCategoryMutation.mutateAsync(payload);
                    }
                  }}
                  onCancel={() => {
                    setCategoryFormError(null);
                    setShowCreateCategoryForm(false);
                    setEditingCategory(null);
                  }}
                  serverError={categoryFormError}
                  isSubmitting={createCategoryMutation.isPending || updateCategoryMutation.isPending}
                />
              ) : null}

              <div
                role="tablist"
                aria-label="Tipo de categoría"
                className="grid grid-cols-2 gap-1.5 rounded-2xl border border-monei-border bg-monei-elevated p-1.5"
              >
                {CATEGORY_TABS.map((tab) => {
                  const isSelected = activeCategoryType === tab.type;
                  return (
                    <button
                      key={tab.type}
                      type="button"
                      role="tab"
                      aria-selected={isSelected}
                      onClick={() => setActiveCategoryType(tab.type)}
                      className={`min-h-11 rounded-xl px-4 py-2 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime ${
                        isSelected
                          ? 'bg-monei-lime text-monei-on-lime shadow-[var(--monei-shadow-lime)]'
                          : 'text-monei-muted hover:bg-monei-border hover:text-monei-text'
                      }`}
                    >
                      {tab.label}
                    </button>
                  );
                })}
              </div>

              {categoriesQuery.isLoading ? (
                <div role="status" aria-live="polite" className="monei-card space-y-2 p-5">
                  <p className="text-base font-semibold text-monei-text">
                    Cargando tus categorías…
                  </p>
                  <div
                    aria-hidden="true"
                    className="h-2.5 w-2/3 animate-pulse rounded-full bg-monei-elevated"
                  />
                </div>
              ) : categoriesQuery.isError ? (
                <div role="alert" className="monei-card space-y-3 border-monei-expense/35 p-5">
                  <p className="text-base font-semibold text-monei-text">
                    No pudimos cargar tus categorías
                  </p>
                  <button
                    type="button"
                    onClick={() => void categoriesQuery.refetch()}
                    disabled={categoriesQuery.isFetching}
                    className="monei-btn-primary min-h-11 w-full px-4 py-3 text-base"
                  >
                    {categoriesQuery.isFetching ? 'Reintentando…' : 'Reintentar'}
                  </button>
                </div>
              ) : categories.length === 0 ? (
                <div className="rounded-[24px] border-2 border-dashed border-monei-border-strong bg-monei-surface/60 p-5 text-center">
                  <p className="text-base font-semibold text-monei-text">
                    Aún no tienes categorías en esta pestaña
                  </p>
                  <p className="mt-1 text-sm text-monei-muted">
                    Crea una nueva categoría con el botón de arriba cuando quieras.
                  </p>
                </div>
              ) : (
                <ul className="space-y-2.5">
                  {categories.map((category) => (
                    <li key={category.id} className="monei-card p-3.5">
                      <div className="flex items-center justify-between gap-3">
                        <div className="flex min-w-0 items-center gap-3">
                          <span
                            style={{ backgroundColor: category.color }}
                            className="flex h-10 w-10 shrink-0 items-center justify-center rounded-full text-white"
                          >
                            <CategoryIcon icon={category.icon} className="h-5 w-5" />
                          </span>
                          <div className="min-w-0">
                            <p className="truncate text-sm font-semibold text-monei-text">
                              {category.name}
                            </p>
                            {category.isDefault ? (
                              <span className="text-xs text-monei-muted">Predeterminada</span>
                            ) : null}
                          </div>
                        </div>

                        <div className="flex shrink-0 items-center gap-1">
                          <button
                            type="button"
                            aria-label={`Editar ${category.name}`}
                            onClick={() => {
                              setCategoryFormError(null);
                              setCategoryFeedback(null);
                              setShowCreateCategoryForm(false);
                              setEditingCategory(category);
                            }}
                            className="inline-flex min-h-11 items-center justify-center rounded-xl px-3 text-sm font-semibold text-monei-lime transition hover:bg-monei-lime/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime"
                          >
                            Editar
                          </button>
                          {!category.isDefault ? (
                            <button
                              type="button"
                              aria-label={`Eliminar ${category.name}`}
                              onClick={() => {
                                setCategoryDeleteError(null);
                                setForcedAffectedCount(null);
                                setDeletingCategory(category);
                              }}
                              className="inline-flex min-h-11 items-center justify-center rounded-xl px-3 text-sm font-semibold text-monei-expense transition hover:bg-monei-expense/12 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-expense"
                            >
                              Eliminar
                            </button>
                          ) : null}
                        </div>
                      </div>
                    </li>
                  ))}
                </ul>
              )}

              {finishError ? (
                <div
                  role="alert"
                  className="rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                >
                  {finishError}
                </div>
              ) : null}

              <div className="grid grid-cols-2 gap-3 pt-1">
                <button
                  type="button"
                  onClick={() => {
                    setFinishError(null);
                    setStep(2);
                  }}
                  disabled={isUpdating}
                  className="monei-btn-secondary min-h-11 px-4 py-3 text-base"
                >
                  Atrás
                </button>
                <button
                  type="button"
                  onClick={() => void handleFinishOnboarding()}
                  disabled={isUpdating || !hasAccounts}
                  className="monei-btn-primary min-h-11 px-4 py-3 text-base"
                >
                  {isUpdating ? 'Guardando…' : 'Finalizar'}
                </button>
              </div>
            </section>
          ) : null}

          {step === 4 ? (
            <section className="monei-card-forest space-y-5 p-6">
              <div className="space-y-2">
                <span className="inline-flex rounded-full border border-monei-border bg-monei-surface/85 px-3 py-1 text-xs font-semibold text-monei-lime">
                  Configuración completa
                </span>
                <h2 className="text-xl font-bold text-monei-text">
                  Tu espacio financiero está listo
                </h2>
                <p className="text-sm leading-relaxed text-monei-muted">
                  Definiste tu moneda principal en{' '}
                  <strong className="text-monei-text">{settings.mainCurrency}</strong> y ya tienes{' '}
                  <strong className="text-monei-text">
                    {activeAccounts.length}{' '}
                    {activeAccounts.length === 1 ? 'cuenta activa' : 'cuentas activas'}
                  </strong>{' '}
                  para empezar.
                </p>
              </div>

              <div className="space-y-3">
                <Link
                  to="/movimientos/nuevo"
                  className="monei-btn-primary min-h-11 w-full px-4 py-3 text-base"
                >
                  Registrar mi primer gasto
                </Link>
                <Link
                  to="/"
                  className="monei-btn-secondary min-h-11 w-full px-4 py-3 text-base"
                >
                  Ir al inicio
                </Link>
              </div>
            </section>
          ) : null}
        </div>

        {deletingCategory ? (
          <DeleteCategoryDialog
            category={deletingCategory}
            replacementOptions={replacementOptions}
            affectedTransactions={forcedAffectedCount ?? deletingCategory.transactionCount}
            isSubmitting={deleteCategoryMutation.isPending}
            error={categoryDeleteError}
            onCancel={() => {
              setCategoryDeleteError(null);
              setForcedAffectedCount(null);
              setDeletingCategory(null);
            }}
            onConfirm={(reassignTo) => {
              deleteCategoryMutation.mutate({
                id: deletingCategory.id,
                reassignTo,
              });
            }}
          />
        ) : null}
      </div>
    </main>
  );
}
