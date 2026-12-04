import { z } from 'zod';
import { MAX_MONEY_EXCLUSIVE_INTEGER_DIGITS } from '../../shared/money/formatMoney';
import { getMaxFutureBogotaDate } from './transactionsApi';

const STRICT_POSITIVE_DECIMAL_PATTERN = /^\d+(?:\.\d+)?$/;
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
    const normalized = normalizeTransactionAmount(values.amount);
    if (!STRICT_POSITIVE_DECIMAL_PATTERN.test(normalized)) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['amount'],
        message: 'Ingresa un monto válido sin letras, negativos ni notación científica.',
      });
    } else {
      const [rawInteger = '0', fractionPart = ''] = normalized.split('.');
      const significantInteger = rawInteger.replace(/^0+(?=\d)/, '');
      if (fractionPart.length > 2) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ['amount'],
          message: 'El monto admite máximo 2 decimales.',
        });
      } else if (Number(normalized) <= 0) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ['amount'],
          message: 'El monto debe ser mayor a 0.',
        });
      } else if (significantInteger.length > MAX_MONEY_EXCLUSIVE_INTEGER_DIGITS) {
        ctx.addIssue({
          code: z.ZodIssueCode.custom,
          path: ['amount'],
          message: 'El monto debe ser menor a 1.000.000.000.000.',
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
