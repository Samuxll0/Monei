import { z } from 'zod';

const utf8Encoder = new TextEncoder();

export const registerSchema = z
  .object({
    name: z
      .string()
      .trim()
      .min(1, 'Ingresa tu nombre.')
      .max(100, 'El nombre no puede tener más de 100 caracteres.'),
    email: z
      .string()
      .trim()
      .min(1, 'Ingresa tu correo.')
      .email('Ingresa un correo electrónico válido.'),
    password: z
      .string()
      .min(8, 'La contraseña debe tener al menos 8 caracteres.')
      .refine((value) => utf8Encoder.encode(value).length <= 72, {
        message: 'La contraseña no puede superar los 72 bytes.',
      }),
    confirmPassword: z.string().min(1, 'Confirma tu contraseña.'),
  })
  .refine((data) => data.password === data.confirmPassword, {
    path: ['confirmPassword'],
    message: 'Las contraseñas no coinciden.',
  });

export type RegisterFormValues = z.infer<typeof registerSchema>;
