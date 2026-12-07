import { zodResolver } from '@hookform/resolvers/zod';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { Link } from 'react-router-dom';
import { ApiRequestError } from '../../shared/api/httpClient';
import { forgotPassword } from './authApi';
import {
  forgotPasswordSchema,
  type ForgotPasswordFormValues,
} from './passwordResetSchemas';

export function ForgotPasswordPage() {
  const [serverError, setServerError] = useState<string | null>(null);
  const [submittedMessage, setSubmittedMessage] = useState<string | null>(null);

  const {
    register,
    handleSubmit,
    formState: { errors, isSubmitting },
  } = useForm<ForgotPasswordFormValues>({
    resolver: zodResolver(forgotPasswordSchema),
    defaultValues: {
      email: '',
    },
  });

  const onSubmit = async (values: ForgotPasswordFormValues) => {
    setServerError(null);
    try {
      const response = await forgotPassword(values.email);
      setSubmittedMessage(response.message);
    } catch (error) {
      if (error instanceof ApiRequestError) {
        setServerError(error.message);
      } else {
        setServerError('No pudimos procesar tu solicitud en este momento. Intenta de nuevo.');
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
          <h1 className="text-2xl font-bold tracking-tight text-monei-text">
            Recuperar contraseña
          </h1>
          <p className="text-sm text-monei-muted">
            Ingresa tu correo y te enviaremos un enlace válido por 30 minutos.
          </p>
        </header>

        <section className="monei-card p-6">
          {submittedMessage ? (
            <div role="status" className="space-y-4">
              <div className="rounded-2xl border border-monei-income/30 bg-monei-income/12 px-4 py-3.5 text-sm text-monei-income">
                <p className="font-semibold">Revisa tu bandeja de entrada</p>
                <p className="mt-1">{submittedMessage}</p>
              </div>
              <p className="rounded-2xl border border-monei-border bg-monei-elevated px-4 py-3 text-sm text-monei-muted">
                Si no ves el correo en unos minutos, revisa también la carpeta de{' '}
                <strong className="font-semibold text-monei-text">spam</strong>.
              </p>
              <Link to="/login" className="monei-btn-primary w-full px-4 py-3 text-base">
                Volver a iniciar sesión
              </Link>
            </div>
          ) : (
            <>
              {serverError ? (
                <div
                  role="alert"
                  className="mb-4 rounded-2xl border border-monei-expense/35 bg-monei-expense/15 px-4 py-3 text-sm text-monei-expense"
                >
                  {serverError}
                </div>
              ) : null}

              <form noValidate onSubmit={handleSubmit(onSubmit)} className="space-y-4">
                <div className="space-y-1.5">
                  <label htmlFor="email" className="block text-sm font-medium text-monei-text">
                    Correo electrónico
                  </label>
                  <input
                    id="email"
                    type="email"
                    inputMode="email"
                    autoComplete="email"
                    className="monei-input px-3.5 py-2.5 text-base"
                    placeholder="tu@correo.com"
                    aria-invalid={errors.email ? 'true' : 'false'}
                    {...register('email')}
                  />
                  {errors.email ? (
                    <p role="alert" className="text-sm text-monei-expense">
                      {errors.email.message}
                    </p>
                  ) : null}
                </div>

                <button
                  type="submit"
                  disabled={isSubmitting}
                  className="monei-btn-primary w-full px-4 py-3 text-base"
                >
                  {isSubmitting ? 'Enviando enlace…' : 'Enviar enlace'}
                </button>
              </form>

              <div className="mt-5 border-t border-monei-border pt-4 text-center">
                <Link
                  to="/login"
                  className="inline-flex min-h-11 items-center justify-center rounded-2xl px-4 text-sm font-semibold text-monei-lime transition hover:text-monei-lime-hover hover:underline"
                >
                  Volver a iniciar sesión
                </Link>
              </div>
            </>
          )}
        </section>
      </div>
    </main>
  );
}
