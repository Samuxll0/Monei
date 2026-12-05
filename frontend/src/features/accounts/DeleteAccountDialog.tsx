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
      className="fixed inset-0 z-30 flex items-center justify-center bg-black/75 px-4 py-6 backdrop-blur-xs"
      role="presentation"
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="delete-account-dialog-title"
        className="monei-card-elevated w-full max-w-md p-6"
      >
        <h2
          id="delete-account-dialog-title"
          className="text-lg font-bold text-monei-text"
        >
          {willArchive
            ? `¿Archivar «${account.name}»?`
            : `¿Eliminar «${account.name}»?`}
        </h2>

        <p className="mt-2 text-sm leading-relaxed text-monei-muted">
          {willArchive
            ? 'Esta cuenta se archivará porque tiene movimientos registrados. Tu historial se conservará intacto, pero dejará de sumar en el saldo total y no aparecerá al registrar movimientos nuevos.'
            : 'Esta cuenta no tiene movimientos registrados, por lo que se eliminará de forma permanente.'}
        </p>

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
            onClick={onConfirm}
            disabled={isSubmitting}
            className={`min-h-11 w-full rounded-2xl px-4 py-2.5 text-sm font-semibold text-monei-bg transition disabled:opacity-60 sm:w-auto ${
              willArchive
                ? 'bg-amber-400/90 hover:bg-amber-300 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-lime'
                : 'bg-monei-expense hover:bg-red-300 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-expense'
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
