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
      className="fixed inset-0 z-30 flex items-center justify-center bg-slate-900/50 px-4 py-6"
      role="presentation"
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="delete-category-dialog-title"
        className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-5 shadow-xl"
      >
        <h2 id="delete-category-dialog-title" className="text-lg font-bold text-slate-900">
          ¿Eliminar «{category.name}»?
        </h2>

        <p className="mt-2 text-sm leading-relaxed text-slate-600">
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
              className="block text-sm font-medium text-slate-800"
            >
              Categoría destino
            </label>
            <select
              id="delete-category-reassign-select"
              value={selectedTargetId}
              disabled={isSubmitting || replacementOptions.length === 0}
              onChange={(event) => setSelectedTargetId(event.target.value)}
              className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 focus:border-teal-700 focus:outline-none disabled:bg-slate-100"
            >
              {replacementOptions.map((option) => (
                <option key={option.id} value={option.id}>
                  {option.label}
                </option>
              ))}
            </select>
          </div>
        ) : null}

        {error ? (
          <div
            role="alert"
            className="mt-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
          >
            {error}
          </div>
        ) : null}

        <div className="mt-5 flex flex-col gap-2.5 sm:flex-row sm:justify-end">
          <button
            type="button"
            onClick={onCancel}
            disabled={isSubmitting}
            className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-4 py-2.5 text-sm font-semibold text-slate-800 transition hover:bg-slate-100 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60 sm:w-auto"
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
            className="min-h-11 w-full rounded-xl bg-red-700 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-red-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60 sm:w-auto"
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
