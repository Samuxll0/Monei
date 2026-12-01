import { zodResolver } from '@hookform/resolvers/zod';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link, useSearchParams } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { resetPassword } from './authApi';
import {
  resetPasswordSchema,
  type ResetPasswordFormValues,
} from './passwordResetSchemas';

export function ResetPasswordPage() {
  const [searchParams] = useSearchParams();
  const token = searchParams.get('token')?.trim() ?? '';

  const [serverError, setServerError] = useState<string | null>(null);
  const [isTokenError, setIsTokenError] = useState(false);
  const [successMessage, setSuccessMessage] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<ResetPasswordFormValues>({
    resolver: zodResolver(resetPasswordSchema),
    defaultValues: {
      newPassword: '',
      confirmPassword: '',
    },
  });

  const onSubmit = async (values: ResetPasswordFormValues) => {
    setServerError(null);
    setIsTokenError(false);
    try {
      const response = await resetPassword({
        token,
        newPassword: values.newPassword,
      });
      setSuccessMessage(response.message);
    } catch (error) {
      if (error instanceof ApiRequestError) {
        setServerError(error.message);
        setIsTokenError(error.apiError?.code === 'RESET_TOKEN_INVALID');
      } else {
        setServerError('No pudimos guardar tu nueva contraseña. Intenta de nuevo.');
      }
    }
  };

  return (
    <main className="min-h-dvh bg-slate-50 text-slate-900">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6 sm:py-10">
        <header className="mb-6 space-y-1">
          <p className="text-sm font-semibold uppercase tracking-wide text-teal-700">Monei</p>
          <h1 className="text-2xl font-bold text-slate-900">Nueva contraseña</h1>
          <p className="text-sm text-slate-600">
            Elige una contraseña nueva de al menos 8 caracteres para tu cuenta.
          </p>
        </header>

        <section className="rounded-2xl border border-slate-200 bg-white p-5 shadow-sm">
          {!token ? (
            <div role="alert" className="space-y-4">
              <span className="inline-flex items-center rounded-full bg-red-100 px-3 py-1 text-xs font-semibold text-red-800">
                Enlace incompleto
              </span>
              <p className="text-sm text-slate-700">
                El enlace de recuperación está incompleto o no es válido.
              </p>
              <Link
                to="/recuperar"
                className="flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
              >
                Pedir otro enlace
              </Link>
            </div>
          ) : successMessage ? (
            <div role="status" className="space-y-4">
              <span className="inline-flex items-center gap-1.5 rounded-full bg-emerald-100 px-3 py-1 text-xs font-semibold text-emerald-800">
                <span aria-hidden="true">✓</span>
                Contraseña actualizada
              </span>
              <p className="text-base font-semibold text-slate-900">{successMessage}</p>
              <Link
                to="/login"
                className="flex min-h-11 w-full items-center justify-center rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700"
              >
                Iniciar sesión
              </Link>
            </div>
          ) : (
            <>
              {serverError ? (
                <div
                  role="alert"
                  className="mb-4 space-y-3 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-800"
                >
                  <p>{serverError}</p>
                  {isTokenError ? (
                    <Link
                      to="/recuperar"
                      className="flex min-h-11 w-full items-center justify-center rounded-xl border border-red-300 bg-white px-4 py-2.5 text-sm font-semibold text-red-800 transition hover:bg-red-100"
                    >
                      Pedir otro enlace
                    </Link>
                  ) : null}
                </div>
              ) : null}

              <form noValidate onSubmit={handleSubmit(onSubmit)} className="space-y-4">
                <div className="space-y-1.5">
                  <label htmlFor="newPassword" className="block text-sm font-medium text-slate-800">
                    Nueva contraseña
                  </label>
                  <input
                    id="newPassword"
                    type="password"
                    autoComplete="new-password"
                    className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none"
                    placeholder="Mínimo 8 caracteres"
                    aria-invalid={errors.newPassword ? 'true' : 'false'}
                    {...register('newPassword')}
                  />
                  {errors.newPassword ? (
                    <p role="alert" className="text-sm text-red-700">
                      {errors.newPassword.message}
                    </p>
                  ) : null}
                </div>

                <div className="space-y-1.5">
                  <label
                    htmlFor="confirmPassword"
                    className="block text-sm font-medium text-slate-800"
                  >
                    Confirmar nueva contraseña
                  </label>
                  <input
                    id="confirmPassword"
                    type="password"
                    autoComplete="new-password"
                    className="min-h-11 w-full rounded-xl border border-slate-300 bg-white px-3.5 py-2.5 text-base text-slate-900 placeholder:text-slate-400 focus:border-teal-700 focus:outline-none"
                    placeholder="Repite tu nueva contraseña"
                    aria-invalid={errors.confirmPassword ? 'true' : 'false'}
                    {...register('confirmPassword')}
                  />
                  {errors.confirmPassword ? (
                    <p role="alert" className="text-sm text-red-700">
                      {errors.confirmPassword.message}
                    </p>
                  ) : null}
                </div>

                <button
                  type="submit"
                  disabled={isSubmitting}
                  className="min-h-11 w-full rounded-xl bg-teal-700 px-4 py-3 text-base font-semibold text-white transition hover:bg-teal-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-teal-700 disabled:opacity-60"
                >
                  {isSubmitting ? 'Guardando contraseña…' : 'Guardar nueva contraseña'}
                </button>
              </form>
            </>
          )}
        </section>
      </div>
    </main>
  );
}
