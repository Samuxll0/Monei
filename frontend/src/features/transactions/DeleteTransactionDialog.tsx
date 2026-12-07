import { useEffect } from 'react';
import { MoneyText } from '../../shared/money/MoneyText';
import { useOptionalSettings } from '../settings/useSettings';
import { formatShortTransactionDate } from './transactionDateFormat';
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

export function DeleteTransactionDialog({
  transaction,
  isSubmitting,
  error,
  onCancel,
  onConfirm,
}: DeleteTransactionDialogProps) {
  const settings = useOptionalSettings();
  const formattedDate = formatShortTransactionDate(
    transaction.occurredOn,
    settings?.dateFormat ?? 'DD/MM/YYYY',
  );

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
      className="fixed inset-0 z-30 flex items-center justify-center bg-black/75 px-4 py-6 backdrop-blur-xs"
      role="presentation"
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="delete-transaction-dialog-title"
        className="monei-card-elevated w-full max-w-md p-6"
      >
        <h2
          id="delete-transaction-dialog-title"
          className="text-lg font-bold text-monei-text"
        >
          ¿Eliminar este movimiento?
        </h2>

        <div className="mt-3 space-y-1 rounded-2xl border border-monei-border bg-monei-surface px-4 py-3.5 text-sm">
          <div className="flex items-center justify-between gap-2">
            <span className="font-semibold text-monei-text">
              {getTransactionTitle(transaction)}
            </span>
            <MoneyText
              amount={transaction.amount}
              currency={transaction.currency}
              type={transaction.type}
              className="font-bold"
            />
          </div>
          <p className="text-xs text-monei-muted">
            {transaction.type === 'TRANSFER'
              ? `Transferencia · ${formattedDate}`
              : `${transaction.accountName ?? 'Cuenta'} · ${formattedDate}`}
          </p>
          {transaction.note ? (
            <p className="pt-1 text-monei-text/90">Nota: {transaction.note}</p>
          ) : null}
        </div>

        <p className="mt-3 text-sm leading-relaxed text-monei-muted">
          Esta acción eliminará el movimiento de forma permanente y recalculará el saldo de tus cuentas como si nunca hubiera existido.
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
            className="min-h-11 w-full rounded-2xl bg-monei-expense px-4 py-2.5 text-sm font-semibold text-monei-bg transition hover:bg-red-300 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-monei-expense disabled:opacity-60 sm:w-auto"
          >
            {isSubmitting ? 'Eliminando…' : 'Eliminar'}
          </button>
        </div>
      </div>
    </div>
  );
}
