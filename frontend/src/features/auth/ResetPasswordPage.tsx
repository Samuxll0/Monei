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
    <main className="min-h-dvh bg-monei-bg bg-[radial-gradient(ellipse_at_top,_rgba(27,58,43,0.35),_transparent_60%)] text-monei-text">
      <div className="mx-auto flex min-h-dvh w-full max-w-md flex-col justify-center px-4 py-6 sm:py-10">
        <header className="mb-6 space-y-2">
          <div className="flex items-center gap-2.5">
            <span
              aria-hidden="true"
              className="flex h-10 w-10 items-center justify-center rounded-2xl bg-monei-lime text-base font-extrabold text-monei-on-lime shadow-[var(--monei-shadow-lime)]"
            >
              M
            </span>
            <p className="text-xs font-semibold uppercase tracking-[0.18em] text-monei-lime">
              Monei
            </p>
          </div>
          <h1 className="text-2xl font-bold tracking-tight text-monei-text">Nueva contraseña</h1>
          <p className="text-sm text-monei-muted">
            Elige una contraseña nueva de al menos 8 caracteres para tu cuenta.
          </p>
        </header>

        <section className="monei-card p-6">
          {!token ? (
            <div role="alert" className="space-y-4">
              <span className="inline-flex items-center rounded-full border border-monei-expense/30 bg-monei-expense/15 px-3 py-1 text-xs font-semibold text-monei-expense">
                Enlace incompleto
              </span>
              <p className="text-sm text-monei-muted">
                El enlace de recuperación está incompleto o no es válido.
              </p>
              <Link to="/recuperar" className="monei-btn-primary w-full px-4 py-3 text-base">
                Pedir otro enlace
              </Link>
            </div>
          ) : successMessage ? (
            <div role="status" className="space-y-4">
              <span className="inline-flex items-center gap-1.5 rounded-full border border-monei-income/30 bg-monei-income/15 px-3 py-1 text-xs font-semibold text-monei-income">
                <span aria-hidden="true">✓</span>
                Contraseña actualizada
              </span>
              <p className="text-base font-semibold text-monei-text">{successMessage}</p>
              <Link to="/login" className="monei-btn-primary w-full px-4 py-3 text-base">
                Iniciar sesión
              </Link>
            </div>
          ) : (
            <>
              {serverError ? (
                <div
                  role="alert"
                  className="mb-4 space-y-3 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                >
                  <p>{serverError}</p>
                  {isTokenError ? (
                    <Link to="/recuperar" className="monei-btn-danger w-full px-4 py-2.5 text-sm">
                      Pedir otro enlace
                    </Link>
                  ) : null}
                </div>
              ) : null}

              <form noValidate onSubmit={handleSubmit(onSubmit)} className="space-y-4">
                <div className="space-y-1.5">
                  <label
                    htmlFor="newPassword"
                    className="block text-sm font-medium text-monei-text"
                  >
                    Nueva contraseña
                  </label>
                  <input
                    id="newPassword"
                    type="password"
                    autoComplete="new-password"
                    className="monei-input px-3.5 py-2.5 text-base"
                    placeholder="Mínimo 8 caracteres"
                    aria-invalid={errors.newPassword ? 'true' : 'false'}
                    {...register('newPassword')}
                  />
                  {errors.newPassword ? (
                    <p role="alert" className="text-sm text-monei-expense">
                      {errors.newPassword.message}
                    </p>
                  ) : null}
                </div>

                <div className="space-y-1.5">
                  <label
                    htmlFor="confirmPassword"
                    className="block text-sm font-medium text-monei-text"
                  >
                    Confirmar nueva contraseña
                  </label>
                  <input
                    id="confirmPassword"
                    type="password"
                    autoComplete="new-password"
                    className="monei-input px-3.5 py-2.5 text-base"
                    placeholder="Repite tu nueva contraseña"
                    aria-invalid={errors.confirmPassword ? 'true' : 'false'}
                    {...register('confirmPassword')}
                  />
                  {errors.confirmPassword ? (
                    <p role="alert" className="text-sm text-monei-expense">
                      {errors.confirmPassword.message}
                    </p>
                  ) : null}
                </div>

                <button
                  type="submit"
                  disabled={isSubmitting}
                  className="monei-btn-primary w-full px-4 py-3 text-base"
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
