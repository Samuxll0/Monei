import { z } from 'zod';

const DECIMAL_BALANCE_PATTERN = /^-?\d+([.,]\d{1,2})?$/;

export function normalizeInitialBalance(raw: string): string {
  const trimmed = raw.trim();
  if (trimmed === '') {
    return '0';
  }
  return trimmed.replace(',', '.');
}

const accountBaseSchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, 'Ingresa un nombre para la cuenta.')
    .max(50, 'El nombre no puede superar los 50 caracteres.'),
  type: z.enum(['CASH', 'BANK', 'DIGITAL_WALLET', 'CARD'], {
    required_error: 'Elige un tipo de cuenta.',
  }),
});

export const updateAccountSchema = accountBaseSchema.extend({
  initialBalance: z.string(),
});

export const createAccountSchema = accountBaseSchema
  .extend({
    initialBalance: z.string(),
  })
  .superRefine((values, ctx) => {
    const trimmed = values.initialBalance.trim();
    if (trimmed === '') {
      return;
    }

    if (!DECIMAL_BALANCE_PATTERN.test(trimmed)) {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['initialBalance'],
        message:
          'Ingresa un monto válido con máximo dos decimales (sin letras ni notación científica).',
      });
      return;
    }

    const normalized = normalizeInitialBalance(trimmed);
    if (normalized.startsWith('-') && values.type !== 'CARD') {
      ctx.addIssue({
        code: z.ZodIssueCode.custom,
        path: ['initialBalance'],
        message: 'Solo las cuentas de tipo tarjeta permiten saldo inicial negativo.',
      });
    }
  });

export type CreateAccountFormValues = z.infer<typeof createAccountSchema>;
export type UpdateAccountFormValues = z.infer<typeof accountBaseSchema>;
