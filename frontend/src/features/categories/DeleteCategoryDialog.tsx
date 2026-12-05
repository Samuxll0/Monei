import { useEffect, useState } from 'react';
import { type CategoryItem } from './categoriesApi';

export interface ReplacementCategoryOption {
  id: number;
  label: string;
}

interface DeleteCategoryDialogProps {
  category: CategoryItem;
  replacementOptions: readonly ReplacementCategoryOption[];
  affectedTransactions: number;
  isSubmitting: boolean;
  error: string | null;
  onCancel: () => void;
  onConfirm: (reassignTo: number | null) => void;
}

export function DeleteCategoryDialog({
  category,
  replacementOptions,
  affectedTransactions,
  isSubmitting,
  error,
  onCancel,
  onConfirm,
}: DeleteCategoryDialogProps) {
  const [selectedTargetId, setSelectedTargetId] = useState<string>(
    replacementOptions[0] ? String(replacementOptions[0].id) : '',
  );

  useEffect(() => {
    setSelectedTargetId(replacementOptions[0] ? String(replacementOptions[0].id) : '');
  }, [category.id, replacementOptions]);

  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !isSubmitting) {
        onCancel();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isSubmitting, onCancel]);

  const requiresReassignment = affectedTransactions > 0;
  const subCount = category.children.length;

  return (
    <div
      className="fixed inset-0 z-30 flex items-center justify-center bg-black/75 px-4 py-6 backdrop-blur-xs"
      role="presentation"
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="delete-category-dialog-title"
        className="monei-card-elevated w-full max-w-md p-6"
      >
        <h2 id="delete-category-dialog-title" className="text-lg font-bold text-monei-text">
          ¿Eliminar «{category.name}»?
        </h2>

        <p className="mt-2 text-sm leading-relaxed text-monei-muted">
          {requiresReassignment
            ? `Esta categoría tiene ${affectedTransactions} ${
                affectedTransactions === 1 ? 'movimiento asociado' : 'movimientos asociados'
              }. Elige a qué categoría pasarlos antes de eliminar${
                subCount > 0
                  ? ` (también se eliminarán sus ${subCount} ${
                      subCount === 1 ? 'subcategoría' : 'subcategorías'
                    })`
                  : ''
              }.`
            : subCount > 0
              ? `Esta categoría no tiene movimientos registrados, pero eliminará también ${
                  subCount === 1 ? 'su subcategoría' : `sus ${subCount} subcategorías`
                } de forma permanente.`
              : 'Esta categoría no tiene movimientos registrados, por lo que se eliminará de forma permanente.'}
        </p>

        {requiresReassignment ? (
          <div className="mt-4 space-y-1.5">
            <label
              htmlFor="delete-category-reassign-select"
              className="block text-sm font-medium text-monei-text"
            >
              Categoría destino
            </label>
            <select
              id="delete-category-reassign-select"
              value={selectedTargetId}
              disabled={isSubmitting || replacementOptions.length === 0}
              onChange={(event) => setSelectedTargetId(event.target.value)}
              className="monei-input px-4 py-2.5 text-base"
            >
              {replacementOptions.map((option) => (
                <option
                  key={option.id}
                  value={option.id}
                  className="bg-monei-elevated text-monei-text"
                >
                  {option.label}
                </option>
              ))}
            </select>
          </div>
        ) : null}

        {error ? (
          <div
            role="alert"
            className="mt-4 rounded-2xl border border-monei-expense/35 bg-monei-expense/10 px-4 py-3 text-sm text-monei-expense"
          >
            {error}
          </div>
        ) : null}

        <div className="mt-5 flex flex-col gap-2.5 sm:flex-row sm:justify-end">
          <button
            type="button"
            onClick={onCancel}
            disabled={isSubmitting}
            className="monei-btn-secondary w-full px-4 py-2.5 text-sm sm:w-auto"
          >
            Cancelar
          </button>
          <button
            type="button"
            onClick={() =>
              onConfirm(
                requiresReassignment && selectedTargetId !== '' ? Number(selectedTargetId) : null,
              )
            }
            disabled={isSubmitting || (requiresReassignment && selectedTargetId === '')}
            className="min-h-11 w-full rounded-2xl bg-monei-expense px-4 py-2.5 text-sm font-semibold text-monei-bg transition hover:bg-red-300 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-expense disabled:opacity-60 sm:w-auto"
          >
            {isSubmitting
              ? 'Eliminando…'
              : requiresReassignment
                ? 'Reasignar y eliminar'
                : 'Eliminar categoría'}
          </button>
        </div>
      </div>
    </div>
  );
}
