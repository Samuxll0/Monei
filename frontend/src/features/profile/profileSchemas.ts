import { z } from 'zod';

const utf8Encoder = new TextEncoder();

export const updateNameSchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, 'Ingresa tu nombre.')
    .max(100, 'El nombre no puede tener más de 100 caracteres.'),
});

export const changePasswordSchema = z
  .object({
    currentPassword: z.string().min(1, 'Ingresa tu contraseña actual.'),
    newPassword: z
      .string()
      .min(8, 'La contraseña debe tener al menos 8 caracteres.')
      .refine((value) => utf8Encoder.encode(value).length <= 72, {
        message: 'La contraseña no puede superar los 72 bytes.',
      }),
    confirmNewPassword: z.string().min(1, 'Confirma tu nueva contraseña.'),
  })
  .refine((data) => data.newPassword === data.confirmNewPassword, {
    path: ['confirmNewPassword'],
    message: 'Las contraseñas no coinciden.',
  })
  .refine((data) => data.newPassword !== data.currentPassword, {
    path: ['newPassword'],
    message: 'La nueva contraseña debe ser distinta de la actual.',
  });

export type UpdateNameFormValues = z.infer<typeof updateNameSchema>;
export type ChangePasswordFormValues = z.infer<typeof changePasswordSchema>;
