import { useEffect } from 'react';
import { type AccountWithBalance } from './accountsApi';

interface DeleteAccountDialogProps {
  account: AccountWithBalance;
  isSubmitting: boolean;
  error: string | null;
  onCancel: () => void;
  onConfirm: () => void;
}

export function DeleteAccountDialog({
  account,
  isSubmitting,
  error,
  onCancel,
  onConfirm,
}: DeleteAccountDialogProps) {
  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !isSubmitting) {
        onCancel();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isSubmitting, onCancel]);

  const willArchive = account.hasTransactions;

  return (
    <div
      className="fixed inset-0 z-30 flex items-center justify-center bg-slate-900/50 px-4 py-6"
      role="presentation"
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="delete-account-dialog-title"
        className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-5 shadow-xl"
      >
        <h2
          id="delete-account-dialog-title"
          className="text-lg font-bold text-slate-900"
        >
          {willArchive
            ? `¿Archivar «${account.name}»?`
            : `¿Eliminar «${account.name}»?`}
        </h2>

        <p className="mt-2 text-sm leading-relaxed text-slate-600">
          {willArchive
            ? 'Esta cuenta se archivará porque tiene movimientos registrados. Tu historial se conservará intacto, pero dejará de sumar en el saldo total y no aparecerá al registrar movimientos nuevos.'
            : 'Esta cuenta no tiene movimientos registrados, por lo que se eliminará de forma permanente.'}
        </p>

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
            onClick={onConfirm}
            disabled={isSubmitting}
            className={`min-h-11 w-full rounded-xl px-4 py-2.5 text-sm font-semibold text-white transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60 sm:w-auto ${
              willArchive
                ? 'bg-amber-700 hover:bg-amber-800'
                : 'bg-red-700 hover:bg-red-800'
            }`}
          >
            {isSubmitting
              ? willArchive
                ? 'Archivando…'
                : 'Eliminando…'
              : willArchive
                ? 'Archivar cuenta'
                : 'Eliminar cuenta'}
          </button>
        </div>
      </div>
    </div>
  );
}
