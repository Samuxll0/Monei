import { z } from 'zod';
import { CATEGORY_COLORS, CATEGORY_ICONS } from './categoriesApi';

const ALLOWED_COLOR_VALUES = new Set(CATEGORY_COLORS.map((c) => c.value));
const ALLOWED_ICON_VALUES = new Set(CATEGORY_ICONS.map((i) => i.value));

export const createCategorySchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, 'Escribe un nombre para la categoría.')
    .max(40, 'El nombre no puede superar 40 caracteres.'),
  type: z.enum(['EXPENSE', 'INCOME'], {
    required_error: 'Selecciona el tipo de categoría.',
  }),
  color: z
    .string()
    .refine((value) => ALLOWED_COLOR_VALUES.has(value), 'Selecciona un color de la paleta.'),
  icon: z
    .string()
    .refine((value) => ALLOWED_ICON_VALUES.has(value), 'Selecciona un ícono de la lista.'),
});

export type CreateCategoryFormValues = z.infer<typeof createCategorySchema>;
