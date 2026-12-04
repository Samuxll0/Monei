import { z } from 'zod';
import { getMaxFutureBogotaDate } from './transactionsApi';

const POSITIVE_AMOUNT_PATTERN = /^\d+([.,]\d{1,2})?$/;
const DATE_PATTERN = /^\d{4}-\d{2}-\d{2}$/;
const MIN_DATE = '2000-01-01';

export function normalizeTransactionAmount(raw: string): string {
  return raw.trim().replace(',', '.');
}

export const createTransactionSchema = z
  .object({
    type: z.enum(['EXPENSE', 'INCOME', 'TRANSFER']),
    amount: z.string().trim().min(1, 'Ingresa el monto del movimiento.'),
    accountId: z.number().nullable(),
    toAccountId: z.number().nullable(),
    categoryId: z.number().nullable(),
    occurredOn: z.string().trim().regex(DATE_PATTERN, 'Selecciona una fecha válida.'),
    note: z.string().max(255, 'La nota no puede superar los 255 caracteres.'),
    tags: z.array(z.string()).max(10, 'Máximo 10 etiquetas por movimiento.'),
  })
  .superRefine((values, ctx) => {
    if (!POSITIVE_AMOUNT_PATTERN.test(values.amount)) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['amount'],
        message: 'Ingresa un monto válido mayor a 0 con máximo dos decimales.',
      });
    } else {
      const normalized = normalizeTransactionAmount(values.amount);
      const integerPart = normalized.split('.')[0] ?? '';
      if (Number(normalized) <= 0) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ['amount'],
          message: 'El monto debe ser mayor a 0.',
        });
      } else if (integerPart.length > 17) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ['amount'],
          message: 'El monto excede el máximo permitido.',
        });
      }
    }

    if (values.accountId === null || values.accountId <= 0) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['accountId'],
        message: values.type === 'TRANSFER' ? 'Elige la cuenta de origen.' : 'Elige una cuenta.',
      });
    }

    if (values.type === 'TRANSFER') {
      if (values.toAccountId === null || values.toAccountId <= 0) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ['toAccountId'],
          message: 'Elige la cuenta de destino.',
        });
      } else if (values.accountId !== null && values.accountId === values.toAccountId) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ['toAccountId'],
          message: 'La cuenta de origen y destino deben ser diferentes.',
        });
      }
    } else if (values.categoryId === null || values.categoryId <= 0) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['categoryId'],
        message: 'Elige una categoría.',
      });
    }

    if (DATE_PATTERN.test(values.occurredOn)) {
      const maxDate = getMaxFutureBogotaDate();
      if (values.occurredOn < MIN_DATE || values.occurredOn > maxDate) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ['occurredOn'],
          message: 'La fecha debe estar entre 2000-01-01 y un año a partir de hoy.',
        });
      }
    }
  });

export type CreateTransactionFormValues = z.infer<typeof createTransactionSchema>;
