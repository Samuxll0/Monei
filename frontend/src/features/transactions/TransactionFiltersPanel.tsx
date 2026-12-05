import { useEffect, useId, useState } from 'react';
import { MoneyInput } from '../../shared/money/MoneyInput';
import { type AccountWithBalance } from '../accounts/accountsApi';
import { type CategoryItem } from '../categories/categoriesApi';
import { type TransactionType } from './transactionsApi';
import {
  EMPTY_TRANSACTION_FILTERS,
  hasFilterValidationErrors,
  type TransactionFilterErrors,
  type TransactionFilters,
  validateTransactionFilters,
} from './transactionFilters';

interface TransactionFiltersPanelProps {
  initialFilters: TransactionFilters;
  accounts: AccountWithBalance[];
  expenseCategories: CategoryItem[];
  incomeCategories: CategoryItem[];
  isLoadingCatalogs: boolean;
  onApply: (filters: TransactionFilters) => void;
  onClear: () => void;
  onClose: () => void;
}

const TYPE_OPTIONS: ReadonlyArray<{ value: TransactionType | 'ALL'; label: string }> = [
  { value: 'ALL', label: 'Todos' },
  { value: 'EXPENSE', label: 'Gasto' },
  { value: 'INCOME', label: 'Ingreso' },
  { value: 'TRANSFER', label: 'Transferencia' },
];

function toggleId(ids: number[], targetId: number): number[] {
  return ids.includes(targetId) ? ids.filter((id) => id !== targetId) : [...ids, targetId];
}

export function TransactionFiltersPanel({
  initialFilters,
  accounts,
  expenseCategories,
  incomeCategories,
  isLoadingCatalogs,
  onApply,
  onClear,
  onClose,
}: TransactionFiltersPanelProps) {
  const titleId = useId();
  const [draft, setDraft] = useState<TransactionFilters>(() => ({
    ...initialFilters,
    categoryIds: [...initialFilters.categoryIds],
    accountIds: [...initialFilters.accountIds],
  }));
  const [errors, setErrors] = useState<TransactionFilterErrors>({});

  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        onClose();
      }
    };
    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [onClose]);

  const handleApply = () => {
    const validationErrors = validateTransactionFilters(draft);
    if (hasFilterValidationErrors(validationErrors)) {
      setErrors(validationErrors);
      return;
    }
    setErrors({});
    onApply(draft);
  };

  const handleClear = () => {
    setDraft(EMPTY_TRANSACTION_FILTERS);
    setErrors({});
    onClear();
  };

  const visibleCategoryGroups: Array<{ title: string; items: CategoryItem[] }> = [];
  if (!draft.type || draft.type === 'EXPENSE') {
    visibleCategoryGroups.push({ title: 'Categorías de gasto', items: expenseCategories });
  }
  if (!draft.type || draft.type === 'INCOME') {
    visibleCategoryGroups.push({ title: 'Categorías de ingreso', items: incomeCategories });
  }

  return (
    <div className="fixed inset-0 z-50 flex items-end justify-center sm:items-stretch sm:justify-end">
      <div
        aria-hidden="true"
        onClick={onClose}
        className="fixed inset-0 bg-slate-900/50 transition-opacity"
      />

      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        className="relative z-10 flex max-h-[85dvh] w-full flex-col rounded-t-3xl bg-white shadow-xl sm:h-dvh sm:max-h-dvh sm:max-w-md sm:rounded-t-none sm:rounded-l-2xl"
      >
        <header className="flex items-center justify-between border-b border-slate-200 px-5 py-4">
          <div>
            <h2 id={titleId} className="text-lg font-bold text-slate-900">
              Filtrar movimientos
            </h2>
            <p className="text-xs text-slate-600">
              Combina fecha, tipo, categorías, cuentas o monto.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Cerrar panel de filtros"
            className="min-h-11 rounded-xl px-3 text-sm font-semibold text-slate-700 hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
          >
            Cerrar
          </button>
        </header>

        <div className="flex-1 space-y-6 overflow-y-auto px-5 py-4">
          <fieldset className="space-y-2.5">
            <legend className="text-sm font-semibold text-slate-900">Rango de fechas</legend>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
              <div className="space-y-1">
                <label htmlFor="filter-from" className="block text-xs font-medium text-slate-700">
                  Desde
                </label>
                <input
                  id="filter-from"
                  type="date"
                  value={draft.from ?? ''}
                  onChange={(event) => {
                    const value = event.target.value || undefined;
                    setDraft((prev) => ({ ...prev, from: value }));
                    setErrors((prev) => ({ ...prev, dateRange: undefined }));
                  }}
                  className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3 text-sm text-slate-900 focus:border-teal-700 focus:outline-none focus:ring-2 focus:ring-teal-700/20"
                />
              </div>
              <div className="space-y-1">
                <label htmlFor="filter-to" className="block text-xs font-medium text-slate-700">
                  Hasta
                </label>
                <input
                  id="filter-to"
                  type="date"
                  value={draft.to ?? ''}
                  onChange={(event) => {
                    const value = event.target.value || undefined;
                    setDraft((prev) => ({ ...prev, to: value }));
                    setErrors((prev) => ({ ...prev, dateRange: undefined }));
                  }}
                  className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3 text-sm text-slate-900 focus:border-teal-700 focus:outline-none focus:ring-2 focus:ring-teal-700/20"
                />
              </div>
            </div>
            {errors.dateRange ? (
              <p role="alert" className="text-xs font-medium text-red-700">
                {errors.dateRange}
              </p>
            ) : null}
          </fieldset>

          <fieldset className="space-y-2.5">
            <legend className="text-sm font-semibold text-slate-900">Tipo de movimiento</legend>
            <div className="grid grid-cols-2 gap-2">
              {TYPE_OPTIONS.map((option) => {
                const selected =
                  option.value === 'ALL' ? !draft.type : draft.type === option.value;
                return (
                  <button
                    key={option.value}
                    type="button"
                    aria-pressed={selected}
                    onClick={() =>
                      setDraft((prev) => ({
                        ...prev,
                        type: option.value === 'ALL' ? undefined : option.value,
                      }))
                    }
                    className={`min-h-11 rounded-xl border px-3 py-2 text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 ${
                      selected
                        ? 'border-teal-700 bg-teal-50 text-teal-800'
                        : 'border-slate-300 bg-white text-slate-700 hover:bg-slate-50'
                    }`}
                  >
                    {option.label}
                  </button>
                );
              })}
            </div>
          </fieldset>

          <fieldset className="space-y-2.5">
            <legend className="text-sm font-semibold text-slate-900">Categorías</legend>
            {draft.type === 'TRANSFER' ? (
              <p className="rounded-xl bg-slate-100 px-3 py-2.5 text-xs text-slate-700">
                Las transferencias no llevan categoría; filtrar por categoría las excluye del resultado.
              </p>
            ) : (
              <>
                <p className="text-xs text-slate-600">
                  Elegir una categoría padre incluye automáticamente sus subcategorías.
                </p>
                {isLoadingCatalogs ? (
                  <p className="text-xs text-slate-500">Cargando categorías…</p>
                ) : (
                  <div className="space-y-3">
                    {visibleCategoryGroups.map((group) =>
                      group.items.length > 0 ? (
                        <div key={group.title} className="space-y-1">
                          <p className="text-xs font-semibold uppercase tracking-wide text-slate-500">
                            {group.title}
                          </p>
                          <div className="space-y-1">
                            {group.items.map((parent) => (
                              <div key={parent.id} className="space-y-1">
                                <label className="flex min-h-11 cursor-pointer items-center gap-2.5 rounded-xl px-2 py-1.5 text-sm text-slate-800 hover:bg-slate-50">
                                  <input
                                    type="checkbox"
                                    checked={draft.categoryIds.includes(parent.id)}
                                    onChange={() =>
                                      setDraft((prev) => ({
                                        ...prev,
                                        categoryIds: toggleId(prev.categoryIds, parent.id),
                                      }))
                                    }
                                    className="h-4 w-4 rounded border-slate-300 text-teal-700 focus:ring-teal-700"
                                  />
                                  <span
                                    aria-hidden="true"
                                    className="h-2.5 w-2.5 shrink-0 rounded-full"
                                    style={{ backgroundColor: parent.color }}
                                  />
                                  <span className="font-medium">{parent.name}</span>
                                </label>
                                {parent.children.length > 0 ? (
                                  <div className="ml-6 space-y-1 border-l border-slate-200 pl-2">
                                    {parent.children.map((child) => (
                                      <label
                                        key={child.id}
                                        className="flex min-h-11 cursor-pointer items-center gap-2.5 rounded-xl px-2 py-1.5 text-sm text-slate-700 hover:bg-slate-50"
                                      >
                                        <input
                                          type="checkbox"
                                          checked={draft.categoryIds.includes(child.id)}
                                          onChange={() =>
                                            setDraft((prev) => ({
                                              ...prev,
                                              categoryIds: toggleId(prev.categoryIds, child.id),
                                            }))
                                          }
                                          className="h-4 w-4 rounded border-slate-300 text-teal-700 focus:ring-teal-700"
                                        />
                                        <span
                                          aria-hidden="true"
                                          className="h-2 w-2 shrink-0 rounded-full"
                                          style={{ backgroundColor: child.color }}
                                        />
                                        <span>{child.name}</span>
                                      </label>
                                    ))}
                                  </div>
                                ) : null}
                              </div>
                            ))}
                          </div>
                        </div>
                      ) : null,
                    )}
                  </div>
                )}
              </>
            )}
          </fieldset>

          <fieldset className="space-y-2.5">
            <legend className="text-sm font-semibold text-slate-900">Cuentas</legend>
            {isLoadingCatalogs ? (
              <p className="text-xs text-slate-500">Cargando cuentas…</p>
            ) : accounts.length === 0 ? (
              <p className="text-xs text-slate-500">No tienes cuentas registradas aún.</p>
            ) : (
              <div className="space-y-1">
                {accounts.map((account) => (
                  <label
                    key={account.id}
                    className="flex min-h-11 cursor-pointer items-center gap-2.5 rounded-xl px-2 py-1.5 text-sm text-slate-800 hover:bg-slate-50"
                  >
                    <input
                      type="checkbox"
                      checked={draft.accountIds.includes(account.id)}
                      onChange={() =>
                        setDraft((prev) => ({
                          ...prev,
                          accountIds: toggleId(prev.accountIds, account.id),
                        }))
                      }
                      className="h-4 w-4 rounded border-slate-300 text-teal-700 focus:ring-teal-700"
                    />
                    <span>
                      {account.name}
                      {account.archived ? ' (Archivada)' : ''}
                    </span>
                  </label>
                ))}
              </div>
            )}
          </fieldset>

          <fieldset className="space-y-3">
            <legend className="text-sm font-semibold text-slate-900">Rango de monto</legend>
            <MoneyInput
              id="filter-min-amount"
              label="Monto mínimo"
              value={draft.minAmount ?? ''}
              error={errors.minAmount}
              onChange={(normalized) => {
                setDraft((prev) => ({
                  ...prev,
                  minAmount: normalized.trim() ? normalized.trim() : undefined,
                }));
                setErrors((prev) => ({
                  ...prev,
                  minAmount: undefined,
                  amountRange: undefined,
                }));
              }}
            />
            <MoneyInput
              id="filter-max-amount"
              label="Monto máximo"
              value={draft.maxAmount ?? ''}
              error={errors.maxAmount}
              onChange={(normalized) => {
                setDraft((prev) => ({
                  ...prev,
                  maxAmount: normalized.trim() ? normalized.trim() : undefined,
                }));
                setErrors((prev) => ({
                  ...prev,
                  maxAmount: undefined,
                  amountRange: undefined,
                }));
              }}
            />
            {errors.amountRange ? (
              <p role="alert" className="text-xs font-medium text-red-700">
                {errors.amountRange}
              </p>
            ) : null}
          </fieldset>
        </div>

        <footer className="flex items-center gap-3 border-t border-slate-200 px-5 py-4">
          <button
            type="button"
            onClick={handleClear}
            className="min-h-11 flex-1 rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
          >
            Limpiar filtros
          </button>
          <button
            type="button"
            onClick={handleApply}
            className="min-h-11 flex-1 rounded-xl bg-teal-700 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
          >
            Aplicar filtros
          </button>
        </footer>
      </section>
    </div>
  );
}
