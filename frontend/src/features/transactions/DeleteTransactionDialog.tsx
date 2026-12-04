import { useEffect } from 'react';
import { formatCurrency } from '../accounts/accountsApi';
import { type TransactionItem } from './transactionsApi';

interface DeleteTransactionDialogProps {
  transaction: TransactionItem;
  isSubmitting: boolean;
  error: string | null;
  onCancel: () => void;
  onConfirm: () => void;
}

function getTransactionTitle(transaction: TransactionItem): string {
  if (transaction.type === 'TRANSFER') {
    return `${transaction.accountName ?? 'Cuenta'} → ${transaction.toAccountName ?? 'Cuenta'}`;
  }
  return transaction.categoryName ?? (transaction.type === 'INCOME' ? 'Ingreso' : 'Gasto');
}

function getFormattedSignedAmount(transaction: TransactionItem): string {
  const formatted = formatCurrency(transaction.amount, transaction.currency);
  if (transaction.type === 'INCOME') {
    return `+${formatted}`;
  }
  if (transaction.type === 'EXPENSE') {
    return `-${formatted}`;
  }
  return formatted;
}

export function DeleteTransactionDialog({
  transaction,
  isSubmitting,
  error,
  onCancel,
  onConfirm,
}: DeleteTransactionDialogProps) {
  useEffect(() => {
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape' && !isSubmitting) {
        onCancel();
      }
    };
    document.addEventListener('keydown', handleKeyDown);
    return () => document.removeEventListener('keydown', handleKeyDown);
  }, [isSubmitting, onCancel]);

  return (
    <div
      className="fixed inset-0 z-30 flex items-center justify-center bg-slate-900/50 px-4 py-6"
      role="presentation"
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="delete-transaction-dialog-title"
        className="w-full max-w-md rounded-2xl border border-slate-200 bg-white p-5 shadow-xl"
      >
        <h2
          id="delete-transaction-dialog-title"
          className="text-lg font-bold text-slate-900"
        >
          ¿Eliminar este movimiento?
        </h2>

        <div className="mt-3 space-y-1 rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-3 text-sm">
          <div className="flex items-center justify-between gap-2">
            <span className="font-semibold text-slate-900">
              {getTransactionTitle(transaction)}
            </span>
            <span
              className={`font-bold ${
                transaction.type === 'TRANSFER'
                  ? 'text-slate-700'
                  : transaction.type === 'INCOME'
                    ? 'text-emerald-700'
                    : 'text-red-700'
              }`}
            >
              {getFormattedSignedAmount(transaction)}
            </span>
          </div>
          <p className="text-xs text-slate-500">
            {transaction.type === 'TRANSFER'
              ? `Transferencia · ${transaction.occurredOn}`
              : `${transaction.accountName ?? 'Cuenta'} · ${transaction.occurredOn}`}
          </p>
          {transaction.note ? (
            <p className="pt-1 text-slate-700">Nota: {transaction.note}</p>
          ) : null}
        </div>

        <p className="mt-3 text-sm leading-relaxed text-slate-600">
          Esta acción eliminará el movimiento de forma permanente y recalculará el saldo de tus cuentas como si nunca hubiera existido.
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
            className="min-h-11 w-full rounded-xl bg-red-700 px-4 py-2.5 text-sm font-semibold text-white transition hover:bg-red-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-red-700 disabled:opacity-60 sm:w-auto"
          >
            {isSubmitting ? 'Eliminando…' : 'Eliminar'}
          </button>
        </div>
      </div>
    </div>
  );
}
